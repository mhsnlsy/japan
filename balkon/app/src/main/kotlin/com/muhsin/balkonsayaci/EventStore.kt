package com.muhsin.balkonsayaci

import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Olayları uygulamanın kendi klasöründe düz bir metin dosyasında tutar.
 * Satır: başlangıçMs;bitişMs;vuruş;tepe;sayıldı(1/0);düşükGüven(1/0);not
 */
class EventStore(private val file: File) {
    private val events = mutableListOf<ShakeEvent>()

    init {
        load()
    }

    @Synchronized
    fun all(): List<ShakeEvent> = events.toList()

    @Synchronized
    fun add(e: ShakeEvent) {
        events.add(e)
        file.appendText(encode(e) + "\n")
    }

    /** Listedeki bir olayın sayılıp sayılmadığını elle değiştirir (yanlış sayımı düzeltmek için). */
    @Synchronized
    fun toggle(index: Int) {
        if (index !in events.indices) return
        val e = events[index]
        val note = if (e.counted) "Elle çıkarıldı" else "Elle eklendi"
        events[index] = e.copy(counted = !e.counted, note = note)
        save()
    }

    @Synchronized
    fun clear() {
        events.clear()
        save()
    }

    @Synchronized
    fun total(): Int = events.count { it.counted }

    @Synchronized
    fun today(now: Long = System.currentTimeMillis()): Int {
        val start = dayStart(now)
        return events.count { it.counted && it.startMs >= start }
    }

    @Synchronized
    fun toCsv(): String = buildCsv(events)

    private fun load() {
        events.clear()
        if (!file.exists()) return
        file.readLines().mapNotNullTo(events) { decode(it) }
    }

    private fun save() {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(events.joinToString("") { encode(it) + "\n" })
        tmp.renameTo(file)
    }

    companion object {
        fun encode(e: ShakeEvent): String = listOf(
            e.startMs, e.endMs, e.flaps, "%.4f".format(Locale.US, e.peak),
            if (e.counted) 1 else 0, if (e.lowConfidence) 1 else 0,
            e.note.replace(';', ',').replace('\n', ' '),
        ).joinToString(";")

        fun decode(line: String): ShakeEvent? {
            val p = line.split(';', limit = 7)
            if (p.size < 7) return null
            return ShakeEvent(
                startMs = p[0].toLongOrNull() ?: return null,
                endMs = p[1].toLongOrNull() ?: return null,
                flaps = p[2].toIntOrNull() ?: 0,
                peak = p[3].toFloatOrNull() ?: 0f,
                counted = p[4] == "1",
                lowConfidence = p[5] == "1",
                note = p[6],
            )
        }

        fun dayStart(now: Long): Long = Calendar.getInstance().run {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            timeInMillis
        }

        fun buildCsv(list: List<ShakeEvent>): String {
            val date = SimpleDateFormat("dd.MM.yyyy", Locale("tr"))
            val time = SimpleDateFormat("HH:mm:ss", Locale("tr"))
            val sb = StringBuilder("Tarih,Saat,Süre (sn),Vuruş sayısı,Sayıldı,Not\n")
            for (e in list) {
                val d = Date(e.startMs)
                val secs = ((e.endMs - e.startMs) / 1000.0)
                sb.append(date.format(d)).append(',')
                    .append(time.format(d)).append(',')
                    .append("%.1f".format(Locale.US, secs)).append(',')
                    .append(e.flaps).append(',')
                    .append(if (e.counted) "Evet" else "Hayır").append(',')
                    .append('"').append(e.note.replace("\"", "'")).append('"')
                    .append('\n')
            }
            return sb.toString()
        }
    }
}
