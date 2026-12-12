package com.muhsin.japonyaekrani

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

/** Hava köşesi: istanbulunhavasi.com'daki Balkon istasyonu ve ECMWF günlük özeti. */
data class Now(val temp: Double, val feels: Double?, val humidity: Double?, val live: Boolean)
data class DayRange(val min: Double, val max: Double)

object Weather {
    private const val BASE = "https://istanbulunhavasi.com"

    fun parseNow(json: String): Now? {
        val root = JSONObject(json)
        val s = root.optJSONObject("station") ?: return null
        val t = s.optDouble("temperature_2m_c")
        if (t.isNaN()) return null
        return Now(
            temp = t,
            feels = s.optDouble("feels_like_c").takeUnless { it.isNaN() },
            humidity = s.optDouble("humidity_percent").takeUnless { it.isNaN() },
            live = s.optString("status") != "stale",
        )
    }

    /** ECMWF daily_summary içinden verilen günlerin (YYYY-MM-DD, İstanbul) en düşük/en yüksek değerleri. */
    fun parseDays(json: String, keys: List<String>): Map<String, DayRange> {
        val arr = JSONObject(json).optJSONArray("daily_summary") ?: return emptyMap()
        val out = LinkedHashMap<String, DayRange>()
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            val key = d.optString("date_istanbul")
            if (key !in keys) continue
            val lo = d.optDouble("temperature_min_c")
            val hi = d.optDouble("temperature_max_c")
            if (!lo.isNaN() && !hi.isNaN()) out[key] = DayRange(lo, hi)
        }
        return out
    }

    fun deg(v: Double): String = "${v.roundToInt()}°"

    fun fetchNow(): Now? = runCatching { parseNow(get("$BASE/api/stations/balkon")) }.getOrNull()

    fun fetchDays(keys: List<String>): Map<String, DayRange> =
        runCatching { parseDays(get("$BASE/api/ecmwf/latest"), keys) }.getOrDefault(emptyMap())

    private fun get(url: String): String {
        val c = URL(url + (if ('?' in url) "&" else "?") + "t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "JaponyaEkrani/1.0 (Android)")
        c.setRequestProperty("Cache-Control", "no-cache")
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
