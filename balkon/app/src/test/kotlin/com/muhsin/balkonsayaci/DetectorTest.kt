package com.muhsin.balkonsayaci

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class DetectorTest {
    private val w = 60
    private val h = 40
    private val rnd = Random(7)

    /** Gri zemin, hafif gürültü; isteğe bağlı beyaz örtü [clothX] konumunda. */
    private fun frame(base: Int = 110, clothX: Int? = null, clothW: Int = 18): IntArray {
        val f = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var v = base + rnd.nextInt(7) - 3
            if (clothX != null && x in clothX until clothX + clothW && y in 5 until 30) v = 230
            f[y * w + x] = v.coerceIn(0, 255)
        }
        return f
    }

    private class Run(val events: MutableList<ShakeEvent> = mutableListOf()) {
        val det = MotionDetector()
        val cnt = ShakeCounter()
        var t = 0L
        fun feed(f: IntArray) {
            val r = det.feed(f)
            cnt.feed(t, r.motion, r.threshold, r.dark)?.let { events.add(it) }
            t += 66
        }
        fun quiet(frames: Int, make: () -> IntArray) = repeat(frames) { feed(make()) }
    }

    @Test
    fun staticSceneCountsNothing() {
        val run = Run()
        run.quiet(600) { frame() }
        run.cnt.flush()?.let { run.events.add(it) }
        assertTrue(run.events.isEmpty())
    }

    @Test
    fun shakingIsOneCountedEvent() {
        val run = Run()
        run.quiet(60) { frame() }
        // Örtü 4 sn boyunca saniyede ~3 kez sağa sola savruluyor.
        for (i in 0 until 60) {
            val x = if ((i / 2) % 2 == 0) 5 else 35
            run.feed(frame(clothX = x))
        }
        run.quiet(80) { frame() }
        assertEquals(1, run.events.size)
        val e = run.events[0]
        assertTrue(e.counted)
        assertTrue("vuruş: ${e.flaps}", e.flaps >= 5)
    }

    @Test
    fun twoSeparateShakesAreTwoEvents() {
        val run = Run()
        run.quiet(60) { frame() }
        repeat(2) {
            for (i in 0 until 30) run.feed(frame(clothX = if ((i / 2) % 2 == 0) 5 else 35))
            run.quiet(120) { frame() }
        }
        assertEquals(2, run.events.count { it.counted })
    }

    @Test
    fun lightingJumpIsIgnored() {
        val run = Run()
        run.quiet(60) { frame(base = 110) }
        run.quiet(5) { frame(base = 170) }
        run.quiet(5) { frame(base = 110) }
        run.quiet(80) { frame(base = 110) }
        run.cnt.flush()?.let { run.events.add(it) }
        assertTrue(run.events.none { it.counted })
    }

    @Test
    fun longContinuousMotionIsNotCounted() {
        val run = Run()
        run.cnt.maxDurationMs = 10_000
        run.quiet(60) { frame() }
        for (i in 0 until 300) run.feed(frame(clothX = if ((i / 2) % 2 == 0) 5 else 35)) // ~20 sn
        run.quiet(80) { frame() }
        assertEquals(1, run.events.size)
        assertFalse(run.events[0].counted)
    }

    @Test
    fun darkSceneIsLowConfidence() {
        val run = Run()
        run.quiet(60) { frame(base = 15) }
        for (i in 0 until 30) run.feed(frame(base = 15, clothX = if ((i / 2) % 2 == 0) 5 else 35).map { minOf(it, 90) }.toIntArray())
        run.quiet(80) { frame(base = 15) }
        assertNotNull(run.events.firstOrNull())
        assertTrue(run.events[0].lowConfidence)
    }

    @Test
    fun roiMapsThroughRotation() {
        val crop = PixRect(0, 0, 1000, 500)
        val roi = NormRect(0.1f, 0.2f, 0.3f, 0.6f)
        assertEquals(PixRect(100, 100, 300, 300), RoiSampler.toBuffer(roi, crop, 0))
        assertEquals(PixRect(700, 200, 900, 400), RoiSampler.toBuffer(roi, crop, 180))
        // 90°: x = v, y = 1 - u
        assertEquals(PixRect(200, 350, 600, 450), RoiSampler.toBuffer(roi, crop, 90))
    }

    @Test
    fun storeLineRoundTrips() {
        val e = ShakeEvent(1000, 5000, 7, 0.123f, true, false, "not; deneme")
        val back = EventStore.decode(EventStore.encode(e))!!
        assertEquals(e.copy(note = "not, deneme", peak = back.peak), back)
        assertTrue(EventStore.buildCsv(listOf(e)).lines()[1].contains(",4.0,7,Evet,"))
    }
}
