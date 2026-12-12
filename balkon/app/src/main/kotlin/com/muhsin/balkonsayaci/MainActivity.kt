package com.muhsin.balkonsayaci

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var store: EventStore
    private lateinit var analysisExecutor: ExecutorService

    private lateinit var previewView: PreviewView
    private lateinit var overlay: OverlayView
    private lateinit var countToday: TextView
    private lateinit var countTotal: TextView
    private lateinit var statusText: TextView
    private lateinit var panel: LinearLayout
    private lateinit var infoPanel: LinearLayout
    private lateinit var startButton: Button
    private lateinit var zoomLabel: TextView
    private lateinit var zoomBar: SeekBar
    private lateinit var sensLabel: TextView
    private lateinit var sensBar: SeekBar
    private lateinit var cancelDrawButton: Button
    private lateinit var dimView: FrameLayout
    private lateinit var dimText: TextView

    private var camera: Camera? = null
    private var provider: ProcessCameraProvider? = null
    private var minZoom = 1f
    private var maxZoom = 1f

    // Analiz iş parçacığıyla paylaşılan durum.
    @Volatile private var roi: NormRect? = null
    @Volatile private var running = false
    @Volatile private var sensitivity = Sensitivity.DEFAULT
    @Volatile private var needReset = true
    private val detector = MotionDetector()
    private val counter = ShakeCounter()
    private var lastFrameMs = 0L
    private var flashUntil = 0L

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startCamera() else statusText.text = "Kamera izni verilmedi. Ayarlar > Uygulamalar > Balkon Sayacı > İzinler'den açabilirsin."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = getSharedPreferences("ayarlar", MODE_PRIVATE)
        store = EventStore(File(filesDir, "olaylar.txt"))
        analysisExecutor = Executors.newSingleThreadExecutor()

        roi = NormRect.decode(prefs.getString("roi", null))
        sensitivity = prefs.getInt("hassasiyet", Sensitivity.DEFAULT)
        running = prefs.getBoolean("calisiyor", true) && roi != null

        buildUi()
        refreshCounts()
        refreshStartButton()

        if (!prefs.getBoolean("bilgi_gosterildi", false)) showIntro()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            askCamera.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        analysisExecutor.shutdown()
    }

    // ---------- Arayüz ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun panelBg(): GradientDrawable = GradientDrawable().apply {
        setColor(Color.argb(170, 0, 0, 0)); cornerRadius = dp(12).toFloat()
    }

    private fun label(size: Float, bold: Boolean = false): TextView = TextView(this).apply {
        setTextColor(Color.WHITE); textSize = size
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun button(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 15f
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun buildUi() {
        val root = FrameLayout(this)
        val match = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        root.addView(previewView, match)

        overlay = OverlayView(this).apply {
            roi = this@MainActivity.roi
            onRoiDrawn = { r -> setRoi(r) }
        }
        root.addView(overlay, match)

        // Sol üst: sayılar ve durum.
        infoPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panelBg()
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        countToday = label(30f, bold = true)
        countTotal = label(16f)
        statusText = label(14f).apply { maxWidth = dp(320) }
        infoPanel.addView(countToday)
        infoPanel.addView(countTotal)
        infoPanel.addView(statusText)
        root.addView(infoPanel, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START,
        ).apply { setMargins(dp(12), dp(12), dp(12), dp(12)) })

        // Sağ: düğmeler ve ayarlar.
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = panelBg()
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        startButton = button("Başlat") { toggleRunning() }
        panel.addView(startButton)
        panel.addView(button("Bölge çiz") { startDrawing() })
        panel.addView(button("Kayıtlar") { showList() })
        panel.addView(button("Ekranı karart") { setDim(true) })
        zoomLabel = label(13f)
        zoomBar = SeekBar(this).apply { max = 1000; isEnabled = false }
        sensLabel = label(13f)
        sensBar = SeekBar(this).apply {
            max = Sensitivity.MAX - Sensitivity.MIN
            progress = sensitivity - Sensitivity.MIN
        }
        panel.addView(zoomLabel)
        panel.addView(zoomBar)
        panel.addView(sensLabel)
        panel.addView(sensBar)
        root.addView(panel, FrameLayout.LayoutParams(dp(230), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL)
            .apply { setMargins(dp(12), dp(12), dp(12), dp(12)) })

        cancelDrawButton = Button(this).apply {
            text = "İptal"; isAllCaps = false; visibility = View.GONE
            setOnClickListener { stopDrawing() }
        }
        root.addView(cancelDrawButton, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END,
        ).apply { setMargins(dp(16), dp(16), dp(16), dp(16)) })

        // Karartma: kamera çalışmaya devam eder, ekran en düşük parlaklıkta siyah kalır.
        dimView = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            setOnClickListener { setDim(false) }
        }
        dimText = TextView(this).apply { setTextColor(Color.rgb(60, 60, 60)); textSize = 16f }
        dimView.addView(dimText, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER,
        ))
        root.addView(dimView, match)

        setContentView(root)

        updateSensLabel()
        sensBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                sensitivity = p + Sensitivity.MIN
                updateSensLabel()
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {
                prefs.edit().putInt("hassasiyet", sensitivity).apply()
            }
        })
        zoomBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                if (!fromUser) return
                val z = zoomFor(p)
                camera?.cameraControl?.setZoomRatio(z)
                zoomLabel.text = "Yakınlaştırma: %.1fx".format(Locale("tr"), z)
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {
                prefs.edit().putFloat("zoom", zoomFor(s.progress)).apply()
                needReset = true
            }
        })
        zoomLabel.text = "Yakınlaştırma: kamera açılıyor"
    }

    private fun updateSensLabel() {
        sensLabel.text = "Hassasiyet: $sensitivity / ${Sensitivity.MAX}"
    }

    private fun zoomFor(progress: Int): Float =
        if (maxZoom <= minZoom) minZoom else (minZoom * (maxZoom / minZoom).pow(progress / 1000f))

    private fun progressFor(zoom: Float): Int =
        if (maxZoom <= minZoom) 0 else ((ln(zoom / minZoom) / ln(maxZoom / minZoom)) * 1000).roundToInt().coerceIn(0, 1000)

    private fun showIntro() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Balkon Sayacı")
            .setMessage(
                "1. Telefonu yatay olarak cama sabitle ve şarja tak.\n" +
                    "2. Yakınlaştırma çubuğuyla balkonu büyüt.\n" +
                    "3. 'Bölge çiz'e bas, korkuluğun üstünü ve hemen dışındaki boşluğu parmağınla çerçevele.\n" +
                    "4. 'Başlat'a bas. İstersen 'Ekranı karart' ile ekranı söndür, sayım sürer.\n\n" +
                    "Görüntü ya da video kaydedilmez. Yalnızca silkelemenin saati ve süresi telefona yazılır.",
            )
            .setPositiveButton("Tamam") { _, _ -> prefs.edit().putBoolean("bilgi_gosterildi", true).apply() }
            .show()
    }

    private fun refreshCounts() {
        countToday.text = "Bugün: ${store.today()}"
        countTotal.text = "Toplam: ${store.total()}"
        dimText.text = "Bugün: ${store.today()}  ·  Dokun: aç"
    }

    private fun refreshStartButton() {
        startButton.text = if (running) "Durdur" else "Başlat"
    }

    private fun toggleRunning() {
        if (roi == null) {
            statusText.text = "Önce 'Bölge çiz' ile balkonu çerçevele."
            return
        }
        running = !running
        prefs.edit().putBoolean("calisiyor", running).apply()
        refreshStartButton()
    }

    private fun startDrawing() {
        overlay.drawing = true
        panel.visibility = View.GONE
        infoPanel.visibility = View.GONE
        cancelDrawButton.visibility = View.VISIBLE
    }

    private fun stopDrawing() {
        overlay.drawing = false
        panel.visibility = View.VISIBLE
        infoPanel.visibility = View.VISIBLE
        cancelDrawButton.visibility = View.GONE
    }

    private fun setRoi(r: NormRect) {
        roi = r
        overlay.roi = r
        prefs.edit().putString("roi", r.encode()).apply()
        needReset = true
        stopDrawing()
        if (!running) {
            running = true
            prefs.edit().putBoolean("calisiyor", true).apply()
            refreshStartButton()
        }
    }

    private fun setDim(on: Boolean) {
        dimView.visibility = if (on) View.VISIBLE else View.GONE
        val lp = window.attributes
        lp.screenBrightness = if (on) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = lp
    }

    // ---------- Kayıtlar ----------

    private fun showList() {
        val all = store.all()
        val fmt = SimpleDateFormat("dd.MM HH:mm:ss", Locale("tr"))
        val shown = all.indices.reversed().take(300)
        val items = shown.map { i ->
            val e = all[i]
            val secs = ((e.endMs - e.startMs) / 1000.0).roundToInt()
            val mark = if (e.counted) "✓" else "✗"
            val note = if (e.note.isNotEmpty()) "\n   ${e.note}" else ""
            "$mark ${fmt.format(Date(e.startMs))} · ${e.flaps} vuruş · $secs sn$note"
        }.toTypedArray()
        val b = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Kayıtlar (bugün ${store.today()}, toplam ${store.total()})")
            .setNegativeButton("Kapat", null)
        if (items.isEmpty()) {
            b.setMessage("Henüz kayıt yok.")
        } else {
            b.setItems(items) { _, which ->
                store.toggle(shown[which])
                refreshCounts()
                showList()
            }
            b.setPositiveButton("Paylaş (CSV)") { _, _ -> shareCsv() }
            b.setNeutralButton("Sıfırla") { _, _ -> confirmClear() }
        }
        b.show()
    }

    private fun confirmClear() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Tüm kayıtlar silinsin mi?")
            .setMessage("Bu geri alınamaz. İstersen önce 'Paylaş (CSV)' ile bir kopyasını gönder.")
            .setPositiveButton("Sil") { _, _ -> store.clear(); refreshCounts() }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun shareCsv() {
        val dir = File(cacheDir, "paylas").apply { mkdirs() }
        val file = File(dir, "balkon-silkeleme-kayitlari.csv")
        file.writeText("﻿" + store.toCsv())
        val uri = FileProvider.getUriForFile(this, "$packageName.dosyalar", file)
        val all = store.all().filter { it.counted }
        val fmt = SimpleDateFormat("dd.MM.yyyy", Locale("tr"))
        val range = if (all.isEmpty()) "" else
            " (${fmt.format(Date(all.first().startMs))} – ${fmt.format(Date(all.last().startMs))})"
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Balkon silkeleme kayıtları")
            putExtra(Intent.EXTRA_TEXT, "Toplam ${all.size} silkeleme$range. Ayrıntılar ekteki dosyada.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Kayıtları paylaş"))
    }

    // ---------- Kamera ----------

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            provider = future.get()
            previewView.post { bindCamera() }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val p = provider ?: return
        val viewPort = previewView.viewPort
        if (viewPort == null) {
            previewView.postDelayed({ bindCamera() }, 100)
            return
        }
        val ratio = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .build()
        val preview = Preview.Builder().setResolutionSelector(ratio).build()
        preview.setSurfaceProvider(previewView.surfaceProvider)

        val analysisSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
                ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
            )
            .build()
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(analysisSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .build()
        analysis.setAnalyzer(analysisExecutor) { img ->
            try {
                analyze(img)
            } catch (t: Throwable) {
                runOnUiThread { statusText.text = "Analiz hatası: ${t.message}" }
            } finally {
                img.close()
            }
        }

        val group = UseCaseGroup.Builder()
            .setViewPort(viewPort)
            .addUseCase(preview)
            .addUseCase(analysis)
            .build()
        try {
            p.unbindAll()
            val cam = p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, group)
            camera = cam
            var zoomReady = false
            cam.cameraInfo.zoomState.observe(this) { state ->
                minZoom = state.minZoomRatio
                maxZoom = state.maxZoomRatio
                if (!zoomReady) {
                    zoomReady = true
                    zoomBar.isEnabled = maxZoom > minZoom
                    val saved = prefs.getFloat("zoom", minZoom).coerceIn(minZoom, maxZoom)
                    cam.cameraControl.setZoomRatio(saved)
                    zoomBar.progress = progressFor(saved)
                    zoomLabel.text = "Yakınlaştırma: %.1fx (en çok %.0fx)".format(Locale("tr"), saved, maxZoom)
                }
            }
        } catch (t: Throwable) {
            statusText.text = "Kamera açılamadı: ${t.message}"
        }
    }

    /** Analiz iş parçacığında çalışır. Görüntü yalnızca bellekte, küçültülmüş olarak işlenir. */
    private fun analyze(img: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastFrameMs < FRAME_INTERVAL_MS) return
        lastFrameMs = now

        if (needReset) {
            needReset = false
            detector.reset()
            counter.reset()
        }
        val r = roi
        if (r == null) {
            runOnUiThread { statusText.text = "Önce 'Bölge çiz' ile balkonu çerçevele." }
            return
        }
        val c = img.cropRect
        val rect = RoiSampler.toBuffer(r, PixRect(c.left, c.top, c.right, c.bottom), img.imageInfo.rotationDegrees)
        val plane = img.planes[0]
        val small = RoiSampler.sample(plane.buffer, plane.rowStride, plane.pixelStride, rect)

        detector.sensitivity = sensitivity
        val res = detector.feed(small)
        val wall = System.currentTimeMillis()
        val event = if (running) counter.feed(wall, res.motion, res.threshold, res.dark) else counter.flush()
        val activeFlaps = if (counter.isActive) counter.currentFlaps else 0

        runOnUiThread { onFrame(res, activeFlaps, event) }
    }

    private fun onFrame(res: FrameResult, activeFlaps: Int, event: ShakeEvent?) {
        if (event != null && (event.counted || event.flaps >= counter.minFlaps)) {
            store.add(event)
            if (event.counted) {
                flashUntil = SystemClock.elapsedRealtime() + 1500
                refreshCounts()
            }
        }
        overlay.motion = res.motion
        overlay.threshold = res.threshold
        overlay.flash = SystemClock.elapsedRealtime() < flashUntil
        overlay.invalidate()
        statusText.text = when {
            overlay.flash -> "Silkeleme sayıldı!"
            !running -> "Duraklatıldı. Saymak için 'Başlat'a bas."
            res.warmingUp -> "Hazırlanıyor…"
            res.lighting -> "Işık değişti, bu an atlandı."
            activeFlaps > 0 -> "Hareket var: $activeFlaps vuruş"
            res.dark -> "Karanlık: sayım güvenilir değil."
            else -> "İzliyor"
        }
    }

    companion object {
        /** Saniyede yaklaşık 15 kare işlenir. */
        const val FRAME_INTERVAL_MS = 66L
    }
}
