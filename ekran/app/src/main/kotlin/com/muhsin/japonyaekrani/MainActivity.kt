package com.muhsin.japonyaekrani

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Masa üstü dijital çerçeve: Japonya'dan bir yerin fotoğrafları, kısa bilgisi, saat ve İstanbul hava durumu.
 * Yer belirli aralıklarla (varsayılan 5 dk) değişir; yer ekrandayken arkada o yerin fotoğrafları sırayla döner.
 * Yatay ve dikey ekranda çalışır.
 * Dokun: düğmeler. Sağa/sola kaydır: önceki/sonraki. Çift dokun: yalnız fotoğraf. Uzun bas: ayarlar.
 */
class MainActivity : Activity() {

    private val tr = Locale("tr", "TR")
    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var prefs: SharedPreferences

    private var places: List<Place> = emptyList()
    private var order: List<Int> = emptyList()
    private var pos = 0
    private var startedAt = 0L
    private var photoIdx = 0
    /** Bilgi metni seçilen yazı boyutunda sığmazsa sayfalara bölünür; sayfa fotoğrafla birlikte değişir. */
    private var bodyPages: List<String> = listOf("")

    private var weatherNow: Now? = null
    private var weatherDays: Map<String, DayRange> = emptyMap()
    private var nowFetchedAt = 0L
    private var daysFetchedAt = 0L

    private var night = false
    /** Deneme için: "gece" adlı false değerli bir intent ekstrası gece karartmasını bu açılışta kapatır. */
    private var nightAllowed = true
    private var photoOnly = false
    /** AMOLED saat ekranı: otomatik döngü sonu veya kullanıcı isteğiyle açılır. */
    private var amoledMode = false
    private var pendingAmoledMode = false
    private var safeLeft = 0
    private var safeTop = 0
    private var safeRight = 0
    private var safeBottom = 0

    // Görünümler
    private lateinit var root: FrameLayout
    private lateinit var photoFront: ImageView
    private lateinit var photoBlur: ImageView
    private lateinit var photoBack: ImageView
    private lateinit var shadeTop: View
    private lateinit var shadeBottom: View
    private lateinit var pad: FrameLayout
    private lateinit var clock: TextView
    private lateinit var dateLine: TextView
    private lateinit var tokyoLine: TextView
    private lateinit var wxBox: LinearLayout
    private lateinit var wxTemp: TextView
    private lateinit var wxLine: TextView
    private lateinit var wxDays: TextView
    private lateinit var card: LinearLayout
    private lateinit var kicker: TextView
    private lateinit var title: TextView
    private lateinit var meta: TextView
    private lateinit var body: TextView
    private lateinit var credit: TextView
    private lateinit var controls: LinearLayout
    private lateinit var counter: TextView

    // AMOLED bekleme ekranı
    private lateinit var amoledLayer: FrameLayout
    private lateinit var amoledStack: LinearLayout
    private lateinit var amoledTimeRow: LinearLayout
    private lateinit var amoledHour: TextView
    private lateinit var amoledMinute: TextView
    private lateinit var amoledDate: TextView
    private lateinit var amoledTokyo: TextView
    private lateinit var amoledWeatherBlock: LinearLayout
    private lateinit var amoledTemp: TextView
    private lateinit var amoledDetails: TextView
    private lateinit var amoledForecast: TextView

    private val tick = object : Runnable {
        override fun run() {
            onTick()
            val now = System.currentTimeMillis()
            ui.postDelayed(this, 60_000L - (now % 60_000L) + 50L)
        }
    }
    private val shift = object : Runnable {
        override fun run() {
            // Piksel kaydırma: aynı pikseller saatlerce yanmasın (AMOLED ekran izi).
            val r = dp(6f)
            pad.translationX = Random.nextInt(-r, r + 1).toFloat()
            pad.translationY = Random.nextInt(-r, r + 1).toFloat()
            // AMOLED içerikleri de birkaç dakikada bir az miktarda kaydırılır.
            if (::amoledStack.isInitialized && amoledMode) {
                val shift = max(1, r / 2)
                amoledStack.translationX = Random.nextInt(-shift, shift + 1).toFloat()
                amoledStack.translationY = Random.nextInt(-shift, shift + 1).toFloat()
            }
            ui.postDelayed(this, 4 * 60_000L)
        }
    }
    /** Fotoğraf dönüşü ve yer değişimi: bir sonraki sınırda uyanır. */
    private val photoTick = object : Runnable {
        override fun run() {
            onPhotoTick()
            if (amoledMode) return
            val now = System.currentTimeMillis()
            val n = current()?.photos?.size ?: 1
            val next = Schedule.nextPhotoAt(startedAt, now, intervalMs(), n)
            ui.postDelayed(this, (next - now).coerceIn(1_000L, intervalMs()) + 80L)
        }
    }
    private var zoom: android.animation.ObjectAnimator? = null
    private val hideControls = Runnable { controls.animate().alpha(0f).withEndAction { controls.visibility = View.GONE }.setDuration(300).start() }

    // ---------------------------------------------------------------- yaşam döngüsü

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("ekran", Context.MODE_PRIVATE)
        if (prefs.getInt("ayarSurumu", 1) < 2) {
            // 2. sürüm: varsayılan aralık 10 dakikadan 5 dakikaya indi; eski varsayılanı taşıma.
            prefs.edit().remove("intervalMin").putInt("ayarSurumu", 2).apply()
        }
        nightAllowed = intent?.getBooleanExtra("gece", true) ?: true
        amoledMode = prefs.getBoolean("amoledMode", false)
        // Deneme için: "yazi" ekstrası (100–200) yazı boyutunu ayarlar.
        intent?.getIntExtra("yazi", 0)?.takeIf { it in 100..200 }?.let { prefs.edit().putInt("textScale", it).apply() }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        places = runCatching { Places.parse(assets.open("yerler.json").bufferedReader().use { it.readText() }) }.getOrDefault(emptyList())
        buildViews()
        setContentView(root)
        applyOrientationSetting()
        rebuildOrder()
        pos = prefs.getInt("pos", 0)
        startedAt = prefs.getLong("startedAt", System.currentTimeMillis())
        catchUp()
        showPlace(animate = false)
        if (amoledMode || pendingAmoledMode) enterAmoledMode()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        if (!amoledMode) {
            catchUp()
            if (pendingAmoledMode) enterAmoledMode() else showPlace(animate = false)
        } else {
            renderClock()
            renderAmoledWeather()
        }
        ui.removeCallbacks(tick); ui.post(tick)
        ui.removeCallbacks(shift); ui.postDelayed(shift, 4 * 60_000L)
        ui.removeCallbacks(photoTick)
        if (!amoledMode) ui.post(photoTick)
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(tick)
        ui.removeCallbacks(shift)
        ui.removeCallbacks(photoTick)
        zoom?.cancel()
        save()
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdownNow()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (amoledMode) {
            layoutAmoled()
            renderClock()
            renderAmoledWeather()
            return
        }
        layoutForOrientation()
        loadPhoto(currentPhoto(), animate = false)
        renderWeather()
    }

    // ---------------------------------------------------------------- zamanlama

    private fun intervalMs(): Long = prefs.getInt("intervalMin", 5).coerceAtLeast(1) * 60_000L

    private fun rebuildOrder() {
        var seed = prefs.getLong("seed", 0L)
        if (seed == 0L) { seed = Random.nextLong(1, Long.MAX_VALUE); prefs.edit().putLong("seed", seed).apply() }
        order = Schedule.order(places.size, prefs.getBoolean("shuffled", false), seed)
    }

    /** Uygulama kapalıyken ya da ekran arkadayken geçen süreyi telafi eder. */
    private fun catchUp(): Boolean {
        if (amoledMode) return false
        val now = System.currentTimeMillis()
        val interval = intervalMs()
        val elapsedSteps = if (now >= startedAt && interval > 0L) (now - startedAt) / interval else 0L
        if (prefs.getBoolean("amoledOnFinish", true) && order.isNotEmpty() &&
            elapsedSteps > 0L && pos.toLong() + elapsedSteps >= order.size.toLong()) {
            pendingAmoledMode = true
        }
        val (p, s) = Schedule.advance(pos, startedAt, now, interval, order.size)
        val changed = p != pos
        pos = p; startedAt = s
        if (changed) save()
        return changed
    }

    private fun save() { prefs.edit().putInt("pos", pos).putLong("startedAt", startedAt).apply() }

    private fun onTick() {
        renderClock()
        val now = System.currentTimeMillis()
        if (prefs.getBoolean("weather", true)) {
            if (now - nowFetchedAt > 10 * 60_000L) refreshNow()
            if (now - daysFetchedAt > 60 * 60_000L) refreshDays()
        }
        val n = nightAllowed && prefs.getBoolean("nightDim", true) && Schedule.isNight(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
        if (n != night) { night = n; applyNight() }
    }

    /** Sınırda: süre dolduysa yeni yere geç, değilse aynı yerin sıradaki fotoğrafına. */
    private fun onPhotoTick() {
        if (amoledMode) return
        val changed = catchUp()
        if (pendingAmoledMode) { enterAmoledMode(); return }
        if (changed) { showPlace(animate = true); return }
        val p = current() ?: return
        val i = Schedule.photoIndex(startedAt, System.currentTimeMillis(), intervalMs(), p.photos.size)
        if (i != photoIdx) { photoIdx = i; renderCredit(); renderBody(); loadPhoto(currentPhoto(), animate = true) }
    }

    private fun go(delta: Int) {
        if (order.isEmpty()) return
        pos = Schedule.step(pos, delta, order.size)
        startedAt = System.currentTimeMillis() // elle seçilen yer de tam aralık kadar ekranda kalsın
        save()
        showPlace(animate = true)
        ui.removeCallbacks(photoTick); ui.postDelayed(photoTick, 1_000L)
    }

    private fun current(): Place? = if (order.isEmpty()) null else places[order[pos]]
    private fun currentPhoto(): Photo? = current()?.photos?.getOrNull(photoIdx)

    // ---------------------------------------------------------------- görünüm

    private fun buildViews() {
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        // En altta bulanık kopya: fotoğraf ekrana kırpılmadan sığdırıldığında boş kalan kenarları doldurur.
        photoBlur = photoView().apply { alpha = 0.55f }
        if (Build.VERSION.SDK_INT >= 31) photoBlur.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(30f, 30f, android.graphics.Shader.TileMode.CLAMP))
        photoBack = photoView(); photoFront = photoView()
        root.addView(photoBlur); root.addView(photoBack); root.addView(photoFront)

        shadeTop = View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xB3000000.toInt(), 0x00000000))
        }
        shadeBottom = View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xE6000000.toInt(), 0x99000000.toInt(), 0x00000000))
        }
        root.addView(shadeTop, FrameLayout.LayoutParams(-1, 0, Gravity.TOP))
        root.addView(shadeBottom, FrameLayout.LayoutParams(-1, 0, Gravity.BOTTOM))

        pad = FrameLayout(this)
        root.addView(pad, FrameLayout.LayoutParams(-1, -1))

        // Sol üst: saat
        val clockBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        clock = text(64f, Color.WHITE, bold = false).apply {
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            includeFontPadding = false
            isClickable = true
            isFocusable = true
            contentDescription = "AMOLED saat modunu aç"
            setOnClickListener { enterAmoledMode() }
        }
        dateLine = text(17f, 0xE6FFFFFF.toInt())
        tokyoLine = text(15f, 0xB3FFFFFF.toInt())
        clockBox.addView(clock); clockBox.addView(dateLine); clockBox.addView(tokyoLine)
        pad.addView(clockBox, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))

        // Sağ üst: hava
        wxBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        wxTemp = text(44f, Color.WHITE).apply { typeface = Typeface.create("sans-serif-light", Typeface.NORMAL); includeFontPadding = false; gravity = Gravity.END }
        wxLine = text(15f, 0xE6FFFFFF.toInt()).apply { gravity = Gravity.END }
        wxDays = text(15f, 0xCCFFFFFF.toInt()).apply { gravity = Gravity.END }
        wxBox.addView(wxTemp); wxBox.addView(wxLine); wxBox.addView(wxDays)
        wxBox.visibility = View.GONE
        pad.addView(wxBox, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))

        // Alt: yer kartı
        card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        kicker = text(13f, 0xFFF4B6B6.toInt(), bold = true).apply { letterSpacing = 0.14f; isAllCaps = true }
        title = text(38f, Color.WHITE, bold = true).apply { typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); setLineSpacing(0f, 1.02f) }
        meta = text(17f, 0xE6FFFFFF.toInt())
        body = text(18f, 0xF2FFFFFF.toInt()).apply { setLineSpacing(0f, 1.25f) }
        card.addView(kicker)
        card.addView(title, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2f) })
        card.addView(meta, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2f) })
        card.addView(body, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10f) })
        pad.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.START))

        credit = text(11f, 0x99FFFFFF.toInt()).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.END }
        pad.addView(credit, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END))

        // Üst orta: düğmeler (dokununca görünür)
        controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { setColor(0xCC111111.toInt()); cornerRadius = dp(24f).toFloat() }
            setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            visibility = View.GONE
            alpha = 0f
        }
        counter = text(14f, 0xCCFFFFFF.toInt()).apply { setPadding(dp(10f), 0, dp(10f), 0) }
        controls.addView(button("‹ Önceki") { go(-1); pokeControls() })
        controls.addView(counter)
        controls.addView(button("Sonraki ›") { go(1); pokeControls() })
        controls.addView(button("Ayarlar") { openSettings() })
        pad.addView(controls, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))

        buildAmoledViews()

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { toggleControls(); return true }
            override fun onDoubleTap(e: MotionEvent): Boolean { photoOnly = !photoOnly; applyNight(); return true }
            override fun onLongPress(e: MotionEvent) { openSettings() }
        })
        // Kaydırma: hız ne olursa olsun parmak kalkınca yatay mesafeye bakılır (yavaş kaydırma ve ağır karelerde de çalışsın)
        var downX = 0f; var downY = 0f
        root.setOnTouchListener { _, ev ->
            if (amoledMode) {
                if (ev.actionMasked == MotionEvent.ACTION_UP) exitAmoledMode()
                return@setOnTouchListener true
            }
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y }
                MotionEvent.ACTION_UP -> {
                    val dx = ev.x - downX; val dy = ev.y - downY
                    if (abs(dx) > dp(60f) && abs(dx) > abs(dy) * 1.5f) {
                        go(if (dx < 0) 1 else -1)
                        val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                        detector.onTouchEvent(cancel); cancel.recycle()
                        return@setOnTouchListener true
                    }
                }
            }
            detector.onTouchEvent(ev)
        }

        root.setOnApplyWindowInsetsListener { _, insets ->
            val cut = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout else null
            safeLeft = cut?.safeInsetLeft ?: 0; safeTop = cut?.safeInsetTop ?: 0
            safeRight = cut?.safeInsetRight ?: 0; safeBottom = cut?.safeInsetBottom ?: 0
            if (amoledMode) layoutAmoled() else layoutForOrientation()
            insets
        }
        if (amoledMode) layoutAmoled() else layoutForOrientation()
    }

    /** Tam siyah zeminli, düşük parlaklıklı flip-clock bekleme ekranı. */
    private fun buildAmoledViews() {
        amoledLayer = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            isClickable = true
            setOnClickListener { exitAmoledMode() }
            // Uzun basınca saat ekranından çıkmadan parlaklık ayarı açılır.
            setOnLongClickListener { showAmoledBrightnessDialog(); true }
        }
        amoledStack = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28f), dp(24f), dp(28f), dp(24f))
        }
        amoledDate = text(17f, 0xFF65766B.toInt(), bold = true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.12f
            setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }
        amoledStack.addView(amoledDate, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(24f)
        })
        val contentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val clockColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        amoledTimeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        fun digitTile(): TextView = TextView(this).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(0xFFE0EAE3.toInt())
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 178f)
            setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            background = GradientDrawable().apply {
                setColor(0xFF090D0A.toInt())
                cornerRadius = dp(20f).toFloat()
                setStroke(dp(1f), 0xFF29352D.toInt())
            }
            setPadding(dp(8f), dp(7f), dp(8f), dp(11f))
        }
        amoledHour = digitTile()
        amoledMinute = digitTile()
        amoledTimeRow.addView(amoledHour, LinearLayout.LayoutParams(dp(170f), dp(154f)).apply {
            marginEnd = dp(5f)
        })
        val colon = text(58f, 0xFF718078.toInt(), bold = false).apply {
            text = ":"
            gravity = Gravity.CENTER
            includeFontPadding = false
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }
        amoledTimeRow.addView(colon, LinearLayout.LayoutParams(dp(25f), dp(154f)))
        amoledTimeRow.addView(amoledMinute, LinearLayout.LayoutParams(dp(170f), dp(154f)).apply {
            marginStart = dp(5f)
        })
        clockColumn.addView(amoledTimeRow, LinearLayout.LayoutParams(-2, -2))
        amoledTokyo = text(15f, 0xFF829087.toInt()).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
            setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }
        clockColumn.addView(amoledTokyo, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(18f)
        })
        contentRow.addView(clockColumn, LinearLayout.LayoutParams(0, -2, 1.6f).apply {
            marginEnd = dp(30f)
        })
        amoledWeatherBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val weatherLabel = text(12f, 0xFF5D7063.toInt(), bold = true).apply {
            text = "İSTANBUL  ·  GÜNCEL HAVA"
            gravity = Gravity.CENTER
            letterSpacing = 0.13f
            setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }
        amoledWeatherBlock.addView(weatherLabel, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8f)
        })
        amoledTemp = text(52f, 0xFFB8C9BD.toInt()).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            includeFontPadding = false
            setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }
        amoledWeatherBlock.addView(amoledTemp)
        amoledDetails = text(14f, 0xFF718076.toInt()).apply {
            gravity = Gravity.CENTER
            setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }
        amoledWeatherBlock.addView(amoledDetails, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8f)
        })
        amoledForecast = text(13f, 0xFF58665D.toInt()).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.025f
            setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
        }
        amoledWeatherBlock.addView(amoledForecast, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(13f)
        })
        contentRow.addView(amoledWeatherBlock, LinearLayout.LayoutParams(0, -2, 0.82f))
        amoledStack.addView(contentRow, LinearLayout.LayoutParams(-1, -2))
        amoledLayer.addView(amoledStack, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        root.addView(amoledLayer, FrameLayout.LayoutParams(-1, -1))
        layoutAmoled()
    }

    private fun layoutAmoled() {
        if (!::amoledStack.isInitialized) return
        val land = isLandscape()
        val contentRow = amoledStack.getChildAt(1) as LinearLayout
        val clockColumn = contentRow.getChildAt(0) as LinearLayout
        amoledStack.setPadding(dp(if (land) 42f else 18f), dp(if (land) 20f else 18f),
            dp(if (land) 42f else 18f), dp(if (land) 20f else 18f))
        (amoledDate.layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(if (land) 44f else 22f)
        contentRow.orientation = if (land) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        clockColumn.layoutParams = if (land) {
            LinearLayout.LayoutParams(0, -2, 1.6f).apply { marginEnd = dp(30f) }
        } else {
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(34f) }
        }
        amoledWeatherBlock.layoutParams = if (land) {
            LinearLayout.LayoutParams(0, -2, 0.9f)
        } else {
            LinearLayout.LayoutParams(-1, -2)
        }
        amoledTimeRow.gravity = Gravity.CENTER
        val digitSize = if (land) 178f else 104f
        val tileWidth = dp(if (land) 230f else 154f)
        val tileHeight = dp(if (land) 226f else 142f)
        amoledHour.setTextSize(TypedValue.COMPLEX_UNIT_SP, digitSize)
        amoledMinute.setTextSize(TypedValue.COMPLEX_UNIT_SP, digitSize)
        for (i in listOf(0, 2)) {
            amoledTimeRow.getChildAt(i).layoutParams = LinearLayout.LayoutParams(tileWidth, tileHeight).apply {
                if (i == 0) marginEnd = dp(5f) else marginStart = dp(5f)
            }
        }
        amoledTimeRow.getChildAt(1).layoutParams = LinearLayout.LayoutParams(dp(if (land) 34f else 27f), tileHeight)
        amoledTemp.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (land) 64f else 52f)
        amoledDetails.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (land) 17f else 14f)
        amoledForecast.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (land) 15f else 13f)
        (amoledWeatherBlock.getChildAt(0).layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(12f)
        (amoledWeatherBlock.getChildAt(2).layoutParams as LinearLayout.LayoutParams).topMargin = dp(12f)
        (amoledWeatherBlock.getChildAt(3).layoutParams as LinearLayout.LayoutParams).topMargin = dp(18f)
        amoledTokyo.textSize = if (land) 17f else 15f
        amoledTokyo.setPadding(0, dp(4f), 0, 0)
        amoledStack.requestLayout()
    }

    private fun enterAmoledMode() {
        pendingAmoledMode = false
        amoledMode = true
        prefs.edit().putBoolean("amoledMode", true).apply()
        ui.removeCallbacks(photoTick)
        zoom?.cancel()
        photoFront.animate().cancel()
        photoBack.setImageDrawable(null)
        controls.visibility = View.GONE
        amoledLayer.visibility = View.VISIBLE
        renderClock()
        renderAmoledWeather()
        layoutAmoled()
        applyAmoledBrightness()
        hideSystemBars()
    }

    private fun applyAmoledBrightness() {
        val level = prefs.getInt("amoledBrightness", 30).coerceIn(5, 100)
        window.attributes = window.attributes.apply { screenBrightness = level / 100f }
    }

    private fun exitAmoledMode() {
        if (!amoledMode) return
        amoledMode = false
        prefs.edit().putBoolean("amoledMode", false).apply()
        amoledLayer.visibility = View.GONE
        startedAt = System.currentTimeMillis()
        save()
        showPlace(animate = false)
        applyNight()
        amoledStack.translationX = 0f
        amoledStack.translationY = 0f
        ui.removeCallbacks(photoTick)
        ui.post(photoTick)
    }

    private fun photoView() = ImageView(this).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        layoutParams = FrameLayout.LayoutParams(-1, -1)
    }

    private fun text(sp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setShadowLayer(dp(4f).toFloat(), 0f, dp(1f).toFloat(), 0xCC000000.toInt())
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        background = null
        setOnClickListener { action() }
    }

    private fun isLandscape() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    /** Yatayda kart sol altta dar bir sütun, dikeyde tam genişlik; yazı boyutları ekrana göre. */
    private fun layoutForOrientation() {
        val land = isLandscape()
        val m = dp(if (land) 26f else 20f)
        pad.setPadding(m + safeLeft, m + safeTop, m + safeRight, dp(16f) + safeBottom)

        val dm = resources.displayMetrics
        val big = min(dm.widthPixels, dm.heightPixels) / dm.density >= 600 // tablet

        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (big) 84f else if (land) 58f else 62f)
        wxTemp.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (big) 56f else if (land) 40f else 44f)
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, (if (big) 48f else if (land) 32f else 34f) * (1f + (textScale() - 1f) * 0.5f))
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, (if (big) 20f else 16f) * textScale())
        kicker.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * (1f + (textScale() - 1f) * 0.6f))

        val cardLp = card.layoutParams as FrameLayout.LayoutParams
        cardLp.width = if (land) (dm.widthPixels * min(0.9f, 0.58f * (1f + (textScale() - 1f) * 0.8f))).toInt().coerceAtMost(dp(820f * textScale())) else ViewGroup.LayoutParams.MATCH_PARENT
        cardLp.bottomMargin = dp(22f)
        card.layoutParams = cardLp
        val creditLp = credit.layoutParams as FrameLayout.LayoutParams
        creditLp.width = if (land) (dm.widthPixels * 0.36f).toInt() else ViewGroup.LayoutParams.MATCH_PARENT
        credit.layoutParams = creditLp

        root.post {
            val h = root.height.takeIf { it > 0 } ?: dm.heightPixels
            shadeTop.layoutParams = (shadeTop.layoutParams as FrameLayout.LayoutParams).apply { height = (h * 0.34f).toInt() }
            shadeBottom.layoutParams = (shadeBottom.layoutParams as FrameLayout.LayoutParams).apply { height = (h * if (land) 0.75f else 0.62f).toInt() }
            fitBody()
        }
    }

    private fun textScale(): Float = prefs.getInt("textScale", DEFAULT_TEXT_SCALE) / 100f

    /**
     * Bilgi metni seçilen yazı boyutunda gösterilir. Kart saatin üstüne taşacaksa önce yazı biraz
     * küçülür (en çok %10), yine sığmazsa metin cümle sınırlarından sayfalara bölünür ve her
     * fotoğraf değişiminde bir sonraki sayfa gelir.
     */
    private fun fitBody() {
        val p = current() ?: return
        val dm = resources.displayMetrics
        val big = min(dm.widthPixels, dm.heightPixels) / dm.density >= 600
        val base = (if (big) 24f else if (isLandscape()) 17f else 18f) * textScale()
        val cardWidth = if (isLandscape()) (card.layoutParams.width) else (pad.width - pad.paddingLeft - pad.paddingRight)
        if (cardWidth <= 0 || pad.height <= 0) return
        val topBlock = max(clock.height + dateLine.height + tokyoLine.height, if (wxBox.visibility == View.VISIBLE) wxBox.height else 0)
        val available = pad.height - pad.paddingTop - pad.paddingBottom - topBlock - dp(28f) - (card.layoutParams as FrameLayout.LayoutParams).bottomMargin
        fun fits(t: String, sp: Float): Boolean {
            body.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            body.text = t
            card.measure(View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            return card.measuredHeight <= available
        }
        var sp = base
        var pages: List<String>? = null
        while (pages == null) {
            if (fits(p.text, sp)) { pages = listOf(p.text); break }
            if (sp > base * 0.9f) { sp = max(base * 0.9f, sp - 0.5f); continue }
            val split = Schedule.paginate(Schedule.sentences(p.text)) { fits(it + "  (9/9)", sp) }
            // Her sayfa bir fotoğrafla gelir: sayfa sayısı fotoğraf sayısını geçerse bazı sayfalar hiç görünmez.
            if ((split != null && split.size <= max(1, p.photos.size)) || sp <= 12f) { pages = split ?: listOf(p.text); break }
            sp -= 1f // tek cümle bile sığmıyor: biraz daha küçült
        }
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        bodyPages = pages ?: listOf(p.text)
        renderBody()
    }

    private fun renderBody() {
        val n = bodyPages.size
        val i = if (n > 1) photoIdx % n else 0
        body.text = if (n > 1) bodyPages[i] + "  (${i + 1}/$n)" else bodyPages[0]
    }

    private fun showPlace(animate: Boolean) {
        val p = current()
        if (p == null) {
            title.text = "Liste boş"
            return
        }
        kicker.text = "Japonya · ${p.where}"
        title.text = p.name
        meta.text = listOf(p.nameJa, p.year).filter { it.isNotBlank() }.joinToString("  ·  ")
        photoIdx = Schedule.photoIndex(startedAt, System.currentTimeMillis(), intervalMs(), p.photos.size)
        bodyPages = listOf(p.text); renderBody()
        renderCredit()
        counter.text = "${pos + 1}/${order.size}"
        loadPhoto(currentPhoto(), animate)
        if (animate) {
            card.alpha = 0f
            card.animate().alpha(if (night || photoOnly) 0f else 1f).setDuration(900).start()
        }
        root.post { fitBody() }
    }

    private fun renderCredit() {
        val p = current() ?: return
        val f = currentPhoto()
        val n = if (p.photos.size > 1) "${photoIdx + 1}/${p.photos.size} · " else ""
        credit.text = f?.let { "Fotoğraf $n${it.author} · ${it.license} · Wikimedia Commons" } ?: ""
    }

    private fun loadPhoto(photo: Photo?, animate: Boolean) {
        val asset = photo?.asset ?: return
        val dm = resources.displayMetrics
        val targetW = dm.widthPixels; val targetH = dm.heightPixels
        val land = isLandscape()
        io.execute {
            val bmp = runCatching { decode(asset, targetW, targetH) }.getOrNull() ?: return@execute
            val small = runCatching { Bitmap.createScaledBitmap(bmp, max(1, bmp.width / 12), max(1, bmp.height / 12), true) }.getOrNull()
            // Kırpınca resmin yarıdan fazlası gidecekse kırpma: sığdır, kenarları bulanık kopya doldursun.
            val fit = Schedule.cropLoss(bmp.width, bmp.height, targetW, targetH) > 0.5
            val scale = if (!fit) ImageView.ScaleType.CENTER_CROP else if (land) ImageView.ScaleType.FIT_END else ImageView.ScaleType.FIT_CENTER
            ui.post {
                if (currentPhoto()?.asset != asset) return@post
                val level = if (night) 0.22f else 1f
                photoFront.animate().cancel()
                photoBlur.setImageBitmap(small)
                photoBlur.visibility = if (fit) View.VISIBLE else View.INVISIBLE
                if (!animate) {
                    photoFront.scaleType = scale
                    photoFront.setImageBitmap(bmp)
                    photoFront.alpha = level
                    photoBack.setImageDrawable(null)
                    startZoom(fit)
                    return@post
                }
                // Çapraz geçiş: eski resim alttaki görünüme kopyalanır, yeni resim üstte belirir.
                photoBack.scaleType = photoFront.scaleType
                photoBack.setImageDrawable(photoFront.drawable)
                photoBack.scaleX = photoFront.scaleX; photoBack.scaleY = photoFront.scaleY
                photoBack.alpha = level
                photoFront.scaleType = scale
                photoFront.setImageBitmap(bmp)
                photoFront.alpha = 0f
                photoFront.animate().alpha(level).setDuration(1400).withEndAction { photoBack.setImageDrawable(null) }.start()
                startZoom(fit)
            }
        }
    }

    /** Fotoğraf ekrandayken çok yavaş yakınlaşır: ekran canlı kalır, aynı pikseller sabit yanmaz. Sığdırılan resimde yapılmaz. */
    private fun startZoom(fit: Boolean) {
        zoom?.cancel()
        photoFront.scaleX = 1f; photoFront.scaleY = 1f
        if (fit) return
        val n = current()?.photos?.size?.coerceAtLeast(1) ?: 1
        val dur = (intervalMs() / n).coerceIn(20_000L, 15 * 60_000L)
        zoom = android.animation.ObjectAnimator.ofPropertyValuesHolder(
            photoFront,
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.06f),
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.06f),
        ).apply { duration = dur; interpolator = android.view.animation.LinearInterpolator(); start() }
    }

    private fun decode(asset: String, reqW: Int, reqH: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        assets.open(asset).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= reqW && bounds.outHeight / (sample * 2) >= reqH) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        return assets.open(asset).use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun renderClock() {
        val now = Date()
        clock.text = SimpleDateFormat("HH:mm", tr).format(now)
        dateLine.text = SimpleDateFormat("d MMMM EEEE", tr).format(now)
        tokyoLine.text = "Tokyo " + SimpleDateFormat("HH:mm", tr).apply { timeZone = TimeZone.getTimeZone("Asia/Tokyo") }.format(now)
        if (::amoledHour.isInitialized) {
            val hm = SimpleDateFormat("HH:mm", tr).format(now)
            amoledHour.text = hm.substring(0, 2)
            amoledMinute.text = hm.substring(3, 5)
            amoledDate.text = SimpleDateFormat("EEEE, d MMMM", tr).format(now).uppercase(tr)
            val tokyo = SimpleDateFormat("HH:mm", tr).apply {
                timeZone = TimeZone.getTimeZone("Asia/Tokyo")
            }.format(now)
            amoledTokyo.text = "TOKYO  $tokyo"
        }
    }

    // ---------------------------------------------------------------- hava

    private fun dayKeys(): List<String> {
        val f = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Europe/Istanbul") }
        val now = System.currentTimeMillis()
        return listOf(f.format(Date(now)), f.format(Date(now + 86_400_000L)))
    }

    private fun refreshNow() {
        nowFetchedAt = System.currentTimeMillis()
        io.execute {
            val n = Weather.fetchNow()
            ui.post { if (n != null) weatherNow = n; renderWeather() }
        }
    }

    private fun refreshDays() {
        daysFetchedAt = System.currentTimeMillis()
        val keys = dayKeys()
        io.execute {
            val d = Weather.fetchDays(keys)
            ui.post { if (d.isNotEmpty()) weatherDays = d; renderWeather() }
        }
    }

    private fun renderWeather() {
        val n = weatherNow
        if (!prefs.getBoolean("weather", true) || (n == null && weatherDays.isEmpty())) {
            wxBox.visibility = View.GONE
            renderAmoledWeather()
            return
        }
        wxBox.visibility = View.VISIBLE
        wxTemp.text = n?.let { Weather.deg(it.temp) } ?: ""
        wxTemp.visibility = if (n == null) View.GONE else View.VISIBLE
        val parts = mutableListOf("İstanbul")
        n?.feels?.let { parts += "Hissedilen ${Weather.deg(it)}" }
        n?.humidity?.let { parts += "Nem %${Math.round(it)}" }
        if (n != null && !n.live) parts += "eski veri"
        wxLine.text = parts.joinToString(" · ")
        val keys = dayKeys()
        val days = listOfNotNull(
            weatherDays[keys[0]]?.let { "Bugün ${Weather.deg(it.min)} / ${Weather.deg(it.max)}" },
            if (isLandscape() || resources.displayMetrics.widthPixels / resources.displayMetrics.density >= 380)
                weatherDays[keys[1]]?.let { "Yarın ${Weather.deg(it.min)} / ${Weather.deg(it.max)}" } else null,
        )
        wxDays.text = days.joinToString(" · ")
        wxDays.visibility = if (days.isEmpty()) View.GONE else View.VISIBLE
        renderAmoledWeather()
        root.post { if (!amoledMode) fitBody() }
    }

    /** AMOLED panelinde yalnızca mevcut API'nin gerçekten sağladığı veriler gösterilir. */
    private fun renderAmoledWeather() {
        if (!::amoledWeatherBlock.isInitialized) return
        if (!prefs.getBoolean("weather", true)) {
            amoledWeatherBlock.visibility = View.GONE
            return
        }
        amoledWeatherBlock.visibility = View.VISIBLE
        val n = weatherNow
        amoledTemp.text = n?.let { Weather.deg(it.temp) } ?: "—"
        val details = mutableListOf<String>()
        n?.feels?.let { details += "Hissedilen ${Weather.deg(it)}" }
        n?.humidity?.let { details += "Nem %${Math.round(it)}" }
        if (n != null && !n.live) details += "Eski veri"
        amoledDetails.text = if (details.isEmpty()) "Güncel gözlem bekleniyor" else details.joinToString("   ·   ")
        val keys = dayKeys()
        val forecast = listOfNotNull(
            weatherDays[keys[0]]?.let { "BUGÜN  ${Weather.deg(it.min)} / ${Weather.deg(it.max)}" },
            weatherDays[keys[1]]?.let { "YARIN  ${Weather.deg(it.min)} / ${Weather.deg(it.max)}" },
        )
        amoledForecast.text = forecast.joinToString("     ")
        amoledForecast.visibility = if (forecast.isEmpty()) View.GONE else View.VISIBLE
    }

    // ---------------------------------------------------------------- gece, düğmeler, ayarlar

    private fun applyNight() {
        if (amoledMode) {
            applyAmoledBrightness()
            return
        }
        val hideText = night || photoOnly
        card.animate().alpha(if (hideText) 0f else 1f).setDuration(600).start()
        credit.animate().alpha(if (hideText) 0f else 1f).setDuration(600).start()
        photoFront.animate().cancel()
        photoBack.setImageDrawable(null)
        photoFront.animate().alpha(if (night) 0.22f else 1f).setDuration(1500).start()
        photoBlur.animate().alpha(if (night) 0.12f else 0.55f).setDuration(1500).start()
        shadeBottom.animate().alpha(if (photoOnly && !night) 0.35f else 1f).setDuration(600).start()
        val top = if (night) 0.5f else 1f
        clock.alpha = top; dateLine.alpha = top; tokyoLine.alpha = top; wxBox.alpha = top
        // Gece ekran parlaklığını da en aza indir (yalnız bu uygulama açıkken geçerli).
        window.attributes = window.attributes.apply {
            screenBrightness = if (night) 0.02f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
    }

    private fun toggleControls() {
        if (controls.visibility == View.VISIBLE) { ui.removeCallbacks(hideControls); hideControls.run(); return }
        controls.visibility = View.VISIBLE
        controls.animate().alpha(1f).setDuration(200).start()
        pokeControls()
    }

    private fun pokeControls() {
        ui.removeCallbacks(hideControls)
        ui.postDelayed(hideControls, 6_000L)
    }

    private fun openSettings() {
        ui.removeCallbacks(hideControls)
        val intervals = intArrayOf(3, 5, 10, 15, 30, 60)
        val interval = prefs.getInt("intervalMin", 5)
        val orient = prefs.getString("orientation", "auto")
        val orientLabel = mapOf("auto" to "Otomatik", "land" to "Yatay", "port" to "Dikey")[orient] ?: "Otomatik"
        val scales = intArrayOf(100, 125, 150, 175, 200)
        val scaleNames = arrayOf("Küçük", "Orta", "Büyük", "Çok büyük", "En büyük")
        val scale = prefs.getInt("textScale", DEFAULT_TEXT_SCALE)
        val scaleName = scaleNames.getOrElse(scales.indexOf(scale)) { "Büyük" }
        val items = arrayOf(
            "Yer değişimi: $interval dakika (fotoğraflar arada döner)",
            "Yazı boyutu: $scaleName",
            "Sıra: " + if (prefs.getBoolean("shuffled", false)) "Karışık" else "Listedeki sırayla",
            "Gece karartması (23:00–07:00): " + if (prefs.getBoolean("nightDim", true)) "Açık" else "Kapalı",
            "Hava durumu: " + if (prefs.getBoolean("weather", true)) "Açık" else "Kapalı",
            "Ekran yönü: $orientLabel",
            "Fotoğrafın Commons sayfası",
            "Döngü sonunda AMOLED: " + if (prefs.getBoolean("amoledOnFinish", true)) "Açık" else "Kapalı",
            "AMOLED parlaklığı: %" + prefs.getInt("amoledBrightness", 30),
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Japonya Ekranı · sürüm " + packageManager.getPackageInfo(packageName, 0).versionName)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Yer değişimi")
                        .setSingleChoiceItems(intervals.map { "$it dakika" }.toTypedArray(), intervals.indexOf(interval).coerceAtLeast(0)) { d, i ->
                            prefs.edit().putInt("intervalMin", intervals[i]).apply()
                            startedAt = System.currentTimeMillis(); save(); d.dismiss()
                            showPlace(animate = false); ui.removeCallbacks(photoTick); ui.post(photoTick)
                        }.show()
                    1 -> AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Yazı boyutu")
                        .setSingleChoiceItems(scaleNames, scales.indexOf(scale).coerceAtLeast(0)) { d, i ->
                            prefs.edit().putInt("textScale", scales[i]).apply()
                            d.dismiss(); layoutForOrientation()
                        }.show()
                    2 -> {
                        val cur = order.getOrNull(pos)
                        prefs.edit().putBoolean("shuffled", !prefs.getBoolean("shuffled", false)).apply()
                        rebuildOrder()
                        pos = cur?.let { order.indexOf(it) }?.coerceAtLeast(0) ?: 0
                        save(); showPlace(animate = false)
                    }
                    3 -> {
                        prefs.edit().putBoolean("nightDim", !prefs.getBoolean("nightDim", true)).apply()
                        night = prefs.getBoolean("nightDim", true) && Schedule.isNight(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
                        applyNight()
                    }
                    4 -> {
                        prefs.edit().putBoolean("weather", !prefs.getBoolean("weather", true)).apply()
                        nowFetchedAt = 0; daysFetchedAt = 0
                        renderWeather(); onTick()
                    }
                    5 -> {
                        val keys = arrayOf("auto", "land", "port")
                        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle("Ekran yönü")
                            .setSingleChoiceItems(arrayOf("Otomatik (telefonu çevirince döner)", "Hep yatay", "Hep dikey"), keys.indexOf(orient).coerceAtLeast(0)) { d, i ->
                                prefs.edit().putString("orientation", keys[i]).apply()
                                applyOrientationSetting(); d.dismiss()
                            }.show()
                    }
                    6 -> currentPhoto()?.page?.takeIf { it.startsWith("https://commons.wikimedia.org/") }?.let {
                        runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(it))) }
                    }
                    7 -> prefs.edit().putBoolean("amoledOnFinish", !prefs.getBoolean("amoledOnFinish", true)).apply()
                    8 -> showAmoledBrightnessDialog()
                }
            }
            .setNegativeButton("Kapat", null)
            .setOnDismissListener { hideSystemBars() }
            .show()
    }

    private fun showAmoledBrightnessDialog() {
        val current = prefs.getInt("amoledBrightness", 30).coerceIn(5, 100)
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24f), dp(12f), dp(24f), dp(8f))
        }
        val value = TextView(this).apply {
            text = "%$current"
            textSize = 18f
            gravity = Gravity.CENTER
        }
        val seek = android.widget.SeekBar(this).apply {
            max = 95
            progress = current - 5
        }
        wrap.addView(value, LinearLayout.LayoutParams(-1, -2))
        wrap.addView(seek, LinearLayout.LayoutParams(-1, -2))
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("AMOLED ekran parlaklığı")
            .setView(wrap)
            .setNegativeButton("Kapat", null)
            .setPositiveButton("Kaydet", null)
            .create()
        seek.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                value.text = "%" + (progress + 5)
                // Kaydırırken yeni parlaklık hemen görünsün; kaydedilmezse eskisine dönülür.
                window.attributes = window.attributes.apply { screenBrightness = (progress + 5) / 100f }
            }
            override fun onStartTrackingTouch(bar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(bar: android.widget.SeekBar?) {}
        })
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val level = seek.progress + 5
                prefs.edit().putInt("amoledBrightness", level).apply()
                if (amoledMode) applyAmoledBrightness()
                dialog.dismiss()
            }
            hideSystemBars()
        }
        dialog.setOnDismissListener { restoreBrightness(); hideSystemBars() }
        dialog.show()
    }

    /** Pencere parlaklığını içinde bulunulan ekranın kayıtlı değerine döndürür. */
    private fun restoreBrightness() {
        if (amoledMode) { applyAmoledBrightness(); return }
        window.attributes = window.attributes.apply {
            screenBrightness = if (night) 0.02f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
    }

    private fun applyOrientationSetting() {
        requestedOrientation = when (prefs.getString("orientation", "auto")) {
            "land" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "port" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)
        }
    }

    private fun dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    companion object {
        /** Yazı boyutu yüzde olarak; ilk sürümdeki boyut 100'dü, küçük bulunduğu için varsayılan 150. */
        const val DEFAULT_TEXT_SCALE = 150
    }
}
