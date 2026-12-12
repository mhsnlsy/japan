package com.muhsin.japonyaekrani

import kotlin.random.Random

/** Hangi yerin ne zaman gösterileceği. Saf hesap: test edilebilir, Android'e bağlı değil. */
object Schedule {
    /** Gösterim sırası: sırayla ya da kuruluma özgü sabit bir karışık sıra. */
    fun order(count: Int, shuffled: Boolean, seed: Long): List<Int> {
        val base = (0 until count).toList()
        return if (shuffled) base.shuffled(Random(seed)) else base
    }

    /**
     * Son değişimden bu yana geçen süreye göre sıradaki konumu bulur.
     * Dönen çift: (yeni konum, bu konumun başladığı an). Saat geri alınmışsa yeni bir başlangıç sayılır.
     */
    fun advance(pos: Int, startedAt: Long, now: Long, intervalMs: Long, count: Int): Pair<Int, Long> {
        if (count <= 0) return 0 to now
        val safePos = ((pos % count) + count) % count
        if (now < startedAt || intervalMs <= 0) return safePos to now
        val steps = (now - startedAt) / intervalMs
        val newPos = ((safePos + steps) % count).toInt()
        return newPos to (startedAt + steps * intervalMs)
    }

    /** Yer ekrandayken kaçıncı fotoğrafın gösterileceği: aralık fotoğraf sayısına eşit bölünür. */
    fun photoIndex(startedAt: Long, now: Long, intervalMs: Long, photoCount: Int): Int {
        if (photoCount <= 1 || intervalMs <= 0 || now <= startedAt) return 0
        return (((now - startedAt) * photoCount) / intervalMs).toInt().coerceIn(0, photoCount - 1)
    }

    /** Bir sonraki fotoğraf ya da yer değişiminin zamanı. */
    fun nextPhotoAt(startedAt: Long, now: Long, intervalMs: Long, photoCount: Int): Long {
        val n = photoCount.coerceAtLeast(1)
        val i = photoIndex(startedAt, now, intervalMs, n)
        return startedAt + ((i + 1) * intervalMs) / n
    }

    fun step(pos: Int, delta: Int, count: Int): Int =
        if (count <= 0) 0 else (((pos + delta) % count) + count) % count

    /** Gece karartması: başlangıç saatinden bitiş saatine (gece yarısını aşabilir). */
    fun isNight(hour: Int, startHour: Int = 23, endHour: Int = 7): Boolean =
        if (startHour == endHour) false
        else if (startHour > endHour) hour >= startHour || hour < endHour
        else hour in startHour until endHour

    /** Resim ekrana kırpılarak doldurulursa kaybolan alan oranı (0 = hiç, 0,7 = %70'i gider). */
    fun cropLoss(imgW: Int, imgH: Int, screenW: Int, screenH: Int): Double {
        if (imgW <= 0 || imgH <= 0 || screenW <= 0 || screenH <= 0) return 0.0
        val a = imgW.toDouble() / imgH
        val b = screenW.toDouble() / screenH
        return 1.0 - minOf(a / b, b / a)
    }

    private val sentenceBreak = Regex("(?<=[a-zçğıöşüâîû0-9)\"'”’][.!?…])\\s+(?=[A-ZÇĞİÖŞÜ0-9\"“‘(])")

    /** Metni cümlelere böler; "M.Ö. 660" ya da "3. yüzyıl" gibi yerlerde bölmez. */
    fun sentences(text: String): List<String> =
        text.trim().split(sentenceBreak).map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * Cümleleri sığan en uzun sayfalara toplar. Tek bir cümle bile sığmıyorsa null döner
     * (çağıran yazıyı küçültüp yeniden dener).
     */
    fun paginate(sentences: List<String>, fits: (String) -> Boolean): List<String>? {
        val pages = mutableListOf<String>()
        var cur = ""
        for (s in sentences) {
            val cand = if (cur.isEmpty()) s else "$cur $s"
            if (fits(cand)) { cur = cand; continue }
            if (cur.isEmpty()) return null
            pages.add(cur)
            if (!fits(s)) return null
            cur = s
        }
        if (cur.isNotEmpty()) pages.add(cur)
        return pages
    }
}
