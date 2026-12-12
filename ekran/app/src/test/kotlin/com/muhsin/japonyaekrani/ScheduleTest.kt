package com.muhsin.japonyaekrani

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ScheduleTest {
    private val ten = 10 * 60_000L

    @Test fun advancesEveryInterval() {
        assertEquals(3 to 1000L, Schedule.advance(3, 1000L, 1000L + ten - 1, ten, 50))
        assertEquals(4 to 1000L + ten, Schedule.advance(3, 1000L, 1000L + ten, ten, 50))
        // 2 saat kapalı kaldıysa 12 adım ilerler
        assertEquals(15 to 120 * 60_000L, Schedule.advance(3, 0L, 125 * 60_000L, ten, 50))
    }

    @Test fun wrapsAround() {
        assertEquals(1 to 2 * ten, Schedule.advance(49, 0L, 2 * ten, ten, 50))
        assertEquals(49, Schedule.step(0, -1, 50))
        assertEquals(0, Schedule.step(49, 1, 50))
    }

    @Test fun clockMovedBack() {
        assertEquals(7 to 500L, Schedule.advance(7, 1000L, 500L, ten, 50))
    }

    @Test fun shuffledOrderIsAPermutationAndStable() {
        val a = Schedule.order(50, true, 42L)
        assertEquals((0 until 50).toList(), a.sorted())
        assertEquals(a, Schedule.order(50, true, 42L))
        assertEquals((0 until 50).toList(), Schedule.order(50, false, 42L))
    }

    @Test fun photosRotateWithinInterval() {
        val five = 5 * 60_000L
        assertEquals(0, Schedule.photoIndex(0L, 0L, five, 4))
        assertEquals(0, Schedule.photoIndex(0L, 74_999L, five, 4))
        assertEquals(1, Schedule.photoIndex(0L, 75_000L, five, 4))
        assertEquals(3, Schedule.photoIndex(0L, five - 1, five, 4))
        assertEquals(3, Schedule.photoIndex(0L, five + 10, five, 4)) // sınır aşıldıysa son fotoğrafta kalır
        assertEquals(0, Schedule.photoIndex(0L, 100_000L, five, 1))
        assertEquals(75_000L, Schedule.nextPhotoAt(0L, 10L, five, 4))
        assertEquals(five, Schedule.nextPhotoAt(0L, 230_000L, five, 4))
        assertEquals(five, Schedule.nextPhotoAt(0L, 10L, five, 1))
    }

    @Test fun night() {
        assertTrue(Schedule.isNight(23)); assertTrue(Schedule.isNight(2)); assertTrue(Schedule.isNight(6))
        assertFalse(Schedule.isNight(7)); assertFalse(Schedule.isNight(15)); assertFalse(Schedule.isNight(22))
    }

    @Test fun cropLoss() {
        // Yatay telefon (2400x1080) + 3:2 yatay fotoğraf: kırp (yaklaşık %32 gider)
        assertTrue(Schedule.cropLoss(1920, 1280, 2400, 1080) < 0.5)
        // Yatay telefon + dikey fotoğraf: sığdır
        assertTrue(Schedule.cropLoss(1280, 1920, 2400, 1080) > 0.5)
        // Dikey telefon + yatay fotoğraf: sığdır
        assertTrue(Schedule.cropLoss(1920, 1280, 1080, 2400) > 0.5)
        assertEquals(0.0, Schedule.cropLoss(0, 0, 1, 1), 0.0)
    }

    @Test fun weatherParsing() {
        val now = Weather.parseNow("""{"ok":true,"station":{"temperature_2m_c":10.8,"humidity_percent":81,"feels_like_c":9.4,"status":"live"}}""")!!
        assertEquals(10.8, now.temp, 1e-9)
        assertEquals("11°", Weather.deg(now.temp))
        assertTrue(now.live)
        val days = Weather.parseDays(
            """{"daily_summary":[{"date_istanbul":"2026-12-12","temperature_min_c":6.2,"temperature_max_c":12.6},{"date_istanbul":"2026-12-13","temperature_min_c":5,"temperature_max_c":11}]}""",
            listOf("2026-12-12", "2026-12-13"),
        )
        assertEquals(2, days.size)
        assertEquals(12.6, days["2026-12-12"]!!.max, 1e-9)
    }

    @Test fun bundledListIsComplete() {
        val f = listOf(File("src/main/assets/yerler.json"), File("app/src/main/assets/yerler.json")).first { it.exists() }
        val places = Places.parse(f.readText())
        assertEquals(70, places.size)
        assertEquals(70, places.map { it.id }.toSet().size)
        for (p in places) {
            assertTrue("${p.id}: en az 3 fotoğraf olmalı (${p.photos.size})", p.photos.size >= 3)
            assertEquals("${p.id}: aynı fotoğraf iki kez", p.photos.size, p.photos.map { it.asset }.toSet().size)
            for (photo in p.photos) assertTrue("eksik dosya: ${photo.asset}", File(f.parentFile, photo.asset).exists())
            assertTrue(p.text.length > 100)
        }
    }

    @Test fun splitsSentencesButNotAbbreviations() {
        val t = "Tapınak M.Ö. 660'ta kuruldu. 3. yüzyılda büyüdü! Bugün açık mı? Evet."
        assertEquals(listOf("Tapınak M.Ö. 660'ta kuruldu.", "3. yüzyılda büyüdü!", "Bugün açık mı?", "Evet."), Schedule.sentences(t))
    }

    @Test fun paginatesByLength() {
        val s = listOf("aaaa.", "bbbb.", "cccc.")
        assertEquals(listOf("aaaa. bbbb.", "cccc."), Schedule.paginate(s) { it.length <= 11 })
        assertEquals(listOf("aaaa. bbbb. cccc."), Schedule.paginate(s) { true })
        assertEquals(null, Schedule.paginate(s) { it.length <= 3 })
    }

    @Test fun everyPlaceTextSplits() {
        val json = listOf(File("src/main/assets/yerler.json"), File("app/src/main/assets/yerler.json")).firstOrNull { it.exists() } ?: return
        val texts = Regex("\"metin\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(json.readText()).map { it.groupValues[1] }.toList()
        assertTrue(texts.size >= 70)
        for (t in texts) {
            val parts = Schedule.sentences(t)
            assertTrue(t, parts.isNotEmpty())
            assertEquals(t.trim().replace(Regex("\\s+"), " "), parts.joinToString(" ").replace(Regex("\\s+"), " "))
        }
    }
}
