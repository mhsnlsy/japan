package com.muhsin.balkonsayaci

import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Ekranda görülen (dik) görüntüye göre 0–1 arası dikdörtgen. */
data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top

    fun normalized(): NormRect = NormRect(
        min(left, right).coerceIn(0f, 1f), min(top, bottom).coerceIn(0f, 1f),
        max(left, right).coerceIn(0f, 1f), max(top, bottom).coerceIn(0f, 1f),
    )

    fun encode(): String = "$left,$top,$right,$bottom"

    companion object {
        fun decode(s: String?): NormRect? {
            val p = s?.split(',')?.mapNotNull { it.toFloatOrNull() } ?: return null
            if (p.size != 4) return null
            val r = NormRect(p[0], p[1], p[2], p[3]).normalized()
            return if (r.width > 0.01f && r.height > 0.01f) r else null
        }
    }
}

/** Kamera arabelleğinde piksel dikdörtgeni (yarı açık: right/bottom hariç). */
data class PixRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

object RoiSampler {
    const val MAX_CELLS = 96

    /**
     * Dik görüntüdeki bölgeyi kamera arabelleğindeki dikdörtgene çevirir.
     * [crop] arabellekte ekranda görünen alan, [rotation] görüntüyü dik yapmak için
     * saat yönünde gereken dönüş (0, 90, 180, 270).
     */
    fun toBuffer(roi: NormRect, crop: PixRect, rotation: Int): PixRect {
        fun map(u: Float, v: Float): Pair<Float, Float> = when (((rotation % 360) + 360) % 360) {
            90 -> v to (1f - u)
            180 -> (1f - u) to (1f - v)
            270 -> (1f - v) to u
            else -> u to v
        }
        val (ax, ay) = map(roi.left, roi.top)
        val (bx, by) = map(roi.right, roi.bottom)
        val x0 = crop.left + min(ax, bx) * crop.width
        val x1 = crop.left + max(ax, bx) * crop.width
        val y0 = crop.top + min(ay, by) * crop.height
        val y1 = crop.top + max(ay, by) * crop.height
        val l = x0.roundToInt().coerceIn(crop.left, crop.right - 1)
        val t = y0.roundToInt().coerceIn(crop.top, crop.bottom - 1)
        val r = x1.roundToInt().coerceIn(l + 1, crop.right)
        val b = y1.roundToInt().coerceIn(t + 1, crop.bottom)
        return PixRect(l, t, r, b)
    }

    /** Hücre ızgarasının boyutu: en fazla [MAX_CELLS] x [MAX_CELLS], en-boy oranı korunur. */
    fun gridSize(rect: PixRect): Pair<Int, Int> {
        val w = rect.width
        val h = rect.height
        val scale = min(1f, MAX_CELLS.toFloat() / max(w, h))
        return max(4, (w * scale).roundToInt()).coerceAtMost(max(1, w)) to
            max(4, (h * scale).roundToInt()).coerceAtMost(max(1, h))
    }

    /**
     * Y (parlaklık) düzleminden bölgeyi okuyup her hücrenin ortalamasını döndürür.
     * Her hücreden en fazla 4x4 nokta okunur, böylece büyük bölgede de hızlıdır.
     */
    fun sample(y: ByteBuffer, rowStride: Int, pixelStride: Int, rect: PixRect): IntArray {
        val (gw, gh) = gridSize(rect)
        val out = IntArray(gw * gh)
        val cellW = rect.width.toFloat() / gw
        val cellH = rect.height.toFloat() / gh
        val stepsX = min(4, max(1, cellW.toInt()))
        val stepsY = min(4, max(1, cellH.toInt()))
        val limit = y.limit()
        for (gy in 0 until gh) {
            for (gx in 0 until gw) {
                var sum = 0
                var cnt = 0
                for (sy in 0 until stepsY) {
                    val py = rect.top + ((gy + (sy + 0.5f) / stepsY) * cellH).toInt()
                    val rowBase = py * rowStride
                    for (sx in 0 until stepsX) {
                        val px = rect.left + ((gx + (sx + 0.5f) / stepsX) * cellW).toInt()
                        val idx = rowBase + px * pixelStride
                        if (idx in 0 until limit) {
                            sum += y.get(idx).toInt() and 0xFF
                            cnt++
                        }
                    }
                }
                out[gy * gw + gx] = if (cnt == 0) 0 else sum / cnt
            }
        }
        return out
    }
}
