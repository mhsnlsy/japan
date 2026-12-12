package com.muhsin.balkonsayaci

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

/**
 * Hassasiyet (1–10) ile eşikler arasındaki bağ. 1 en az hassas, 10 en hassas.
 */
object Sensitivity {
    const val MIN = 1
    const val MAX = 10
    const val DEFAULT = 5

    /** Bir pikselin "değişti" sayılması için gereken parlaklık farkı (0–255). */
    fun pixelThreshold(s: Int): Int = 42 - 3 * s.coerceIn(MIN, MAX)

    /** Bölgenin en az ne kadarı aynı anda kıpırdarsa bir "vuruş" sayılır (0–1). */
    fun areaThreshold(s: Int): Float = (0.20 * 0.72.pow(s.coerceIn(MIN, MAX) - 1)).toFloat()
}

/** Tek karenin analiz sonucu. */
data class FrameResult(
    /** Önceki kareye göre değişen piksellerin oranı (0–1). */
    val motion: Float,
    /** Bu karede vuruş için gereken oran (gürültüye göre ayarlanmış). */
    val threshold: Float,
    /** Bölgenin ortalama parlaklığı (0–255). */
    val brightness: Int,
    val dark: Boolean,
    /** Ani ışık değişimi ya da kamera sarsıntısı: bu kare yok sayıldı. */
    val lighting: Boolean,
    /** Arka plan henüz öğreniliyor. */
    val warmingUp: Boolean,
)

/**
 * Seçilen bölgenin küçültülmüş gri görüntüsünü kare kare karşılaştırır.
 * Görüntü saklamaz; yalnızca bir önceki küçük kareyi bellekte tutar.
 */
class MotionDetector(var sensitivity: Int = Sensitivity.DEFAULT) {
    private var prev: IntArray? = null
    private var prevMean = 0f
    private var frames = 0
    private var noise = 0f

    fun reset() {
        prev = null
        frames = 0
        noise = 0f
    }

    fun feed(frame: IntArray): FrameResult {
        val n = frame.size
        var sum = 0L
        for (v in frame) sum += v
        val mean = if (n == 0) 0f else sum.toFloat() / n
        val dark = mean < DARK_LEVEL
        val base = Sensitivity.areaThreshold(sensitivity)
        val p = prev
        if (p == null || p.size != n || n == 0) {
            prev = frame.copyOf()
            prevMean = mean
            frames = 0
            return FrameResult(0f, base, mean.toInt(), dark, lighting = false, warmingUp = true)
        }
        val thr = Sensitivity.pixelThreshold(sensitivity)
        // Ortalama parlaklık farkı çıkarılır: kamera pozlaması değişince tüm kare "hareket" sayılmasın.
        val shift = mean - prevMean
        var changed = 0
        for (i in 0 until n) {
            if (abs(frame[i] - p[i] - shift) > thr) changed++
        }
        val frac = changed.toFloat() / n
        val lighting = abs(shift) > LIGHT_JUMP || frac > SHAKE_FRACTION
        System.arraycopy(frame, 0, p, 0, n)
        prevMean = mean
        frames++
        val warming = frames < WARMUP_FRAMES
        // Sakin karelerde zemin gürültüsünü öğren (yaprak, ışık titremesi vb.).
        if (!lighting && frac < base) noise = noise * 0.98f + frac * 0.02f
        val threshold = max(base, noise * 4f)
        val motion = if (lighting || warming) 0f else frac
        return FrameResult(motion, threshold, mean.toInt(), dark, lighting, warming)
    }

    companion object {
        const val DARK_LEVEL = 35f
        const val LIGHT_JUMP = 30f
        const val SHAKE_FRACTION = 0.85f
        const val WARMUP_FRAMES = 20
    }
}

/** Bir silkeleme olayı (ya da sayılmayan bir hareket). */
data class ShakeEvent(
    val startMs: Long,
    val endMs: Long,
    /** Kaç sert hareket (vuruş) görüldü. */
    val flaps: Int,
    /** En yüksek hareket oranı (0–1). */
    val peak: Float,
    val counted: Boolean,
    /** Karanlıkta ya da düşük ışıkta görüldü. */
    val lowConfidence: Boolean,
    val note: String,
)

/**
 * Hareket oranlarını vuruşlara, birbirine yakın vuruşları tek silkeleme olayına çevirir.
 *
 * - Vuruş: hareket eşiğin üstüne çıkıp sonra eşiğin %60'ının altına inmesi.
 * - Olay: aralarında [gapMs]'den az boşluk olan vuruşlar.
 * - Sayılan olay: en az [minFlaps] vuruş ve [maxDurationMs]'den kısa. Daha uzun sürekli
 *   hareket (rüzgârda uçuşan çamaşır gibi) listeye "sayılmadı" diye yazılır.
 */
class ShakeCounter(
    var gapMs: Long = 2500,
    var minFlaps: Int = 2,
    var maxDurationMs: Long = 60_000,
) {
    private var inFlap = false
    private var active = false
    private var start = 0L
    private var lastActive = 0L
    private var flaps = 0
    private var peak = 0f
    private var frames = 0
    private var darkFrames = 0

    val isActive: Boolean get() = active
    val currentFlaps: Int get() = flaps

    fun reset() {
        inFlap = false
        active = false
        flaps = 0
        peak = 0f
        frames = 0
        darkFrames = 0
    }

    /** Bir kareyi işler; bir olay bittiyse onu döndürür. */
    fun feed(tMs: Long, motion: Float, threshold: Float, dark: Boolean): ShakeEvent? {
        if (!inFlap && motion >= threshold) {
            inFlap = true
            if (!active) {
                active = true
                start = tMs
                flaps = 0
                peak = 0f
                frames = 0
                darkFrames = 0
            }
            flaps++
        } else if (inFlap && motion < threshold * 0.6f) {
            inFlap = false
        }
        if (!active) return null
        frames++
        if (dark) darkFrames++
        if (motion > peak) peak = motion
        if (inFlap || motion >= threshold * 0.6f) lastActive = tMs
        if (tMs - lastActive > gapMs) return finish()
        return null
    }

    /** Süren bir olayı hemen kapatır (izleme durdurulunca). */
    fun flush(): ShakeEvent? = if (active) finish() else null

    private fun finish(): ShakeEvent {
        val duration = lastActive - start
        val low = frames > 0 && darkFrames * 2 >= frames
        val (counted, note) = when {
            flaps < minFlaps -> false to "Tek hareket (sayılmadı)"
            duration > maxDurationMs -> false to "Uzun süren hareket, rüzgâr olabilir (sayılmadı)"
            low -> true to "Karanlık, güven düşük"
            else -> true to ""
        }
        val e = ShakeEvent(start, max(lastActive, start), flaps, peak, counted, low, note)
        active = false
        inFlap = false
        flaps = 0
        peak = 0f
        return e
    }
}
