package com.muhsin.japonyaekrani

import org.json.JSONArray

/** Ekranda gösterilen bir yer. Liste assets/yerler.json dosyasından gelir (ekran/data/yerler.json'dan üretilir). */
data class Place(
    val id: String,
    val name: String,
    val nameJa: String,
    val where: String,
    val year: String,
    val text: String,
    val photo: Photo?,
)

data class Photo(val asset: String, val author: String, val license: String, val page: String)

object Places {
    fun parse(json: String): List<Place> {
        val arr = JSONArray(json)
        val out = ArrayList<Place>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val f = o.optJSONObject("foto")
            out += Place(
                id = o.getString("id"),
                name = o.getString("ad"),
                nameJa = o.optString("ja"),
                where = o.optString("yer"),
                year = o.optString("yil"),
                text = o.optString("metin"),
                photo = f?.let {
                    Photo(
                        asset = it.getString("dosya"),
                        author = it.optString("yazar", "Bilinmiyor"),
                        license = it.optString("lisans"),
                        page = it.optString("sayfa"),
                    )
                },
            )
        }
        return out
    }
}
