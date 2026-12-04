package com.aodvreme

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class WeatherNow(
    val tempC: Double,
    val code: Int,
    val isDay: Boolean,
    val maxC: Double?,
    val minC: Double?,
    val updatedAt: Long,
)

data class Place(val name: String, val detail: String, val lat: Double, val lon: Double)

/** Open-Meteo (besplatno, bez API ključa). */
object Weather {

    fun fetch(lat: Double, lon: Double): WeatherNow {
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                "&current=temperature_2m,weather_code,is_day&daily=temperature_2m_max,temperature_2m_min" +
                "&forecast_days=1&timezone=auto",
            lat, lon,
        )
        return parseForecast(get(url), System.currentTimeMillis())
    }

    fun search(name: String): List<Place> {
        val q = URLEncoder.encode(name.trim(), "UTF-8")
        return parsePlaces(get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=8&language=sr&format=json"))
    }

    fun parseForecast(json: String, now: Long): WeatherNow {
        val o = JSONObject(json)
        val cur = o.getJSONObject("current")
        val daily = o.optJSONObject("daily")
        fun first(key: String) = daily?.optJSONArray(key)?.takeIf { it.length() > 0 && !it.isNull(0) }?.getDouble(0)
        return WeatherNow(
            tempC = cur.getDouble("temperature_2m"),
            code = cur.getInt("weather_code"),
            isDay = cur.optInt("is_day", 1) == 1,
            maxC = first("temperature_2m_max"),
            minC = first("temperature_2m_min"),
            updatedAt = now,
        )
    }

    fun parsePlaces(json: String): List<Place> {
        val arr = JSONObject(json).optJSONArray("results") ?: return emptyList()
        return List(arr.length()) { i ->
            val r = arr.getJSONObject(i)
            Place(
                name = r.getString("name"),
                detail = listOf(r.optString("admin1"), r.optString("country")).filter { it.isNotBlank() }.joinToString(", "),
                lat = r.getDouble("latitude"),
                lon = r.getDouble("longitude"),
            )
        }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        try {
            if (c.responseCode != 200) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    /** WMO kod vremena -> (emoji, opis na srpskom). */
    fun describe(code: Int, isDay: Boolean): Pair<String, String> = when (code) {
        0 -> (if (isDay) "☀️" else "🌙") to "Vedro"
        1 -> (if (isDay) "🌤️" else "🌙") to "Pretežno vedro"
        2 -> "⛅" to "Delimično oblačno"
        3 -> "☁️" to "Oblačno"
        45, 48 -> "🌫️" to "Magla"
        51, 53, 55 -> "🌦️" to "Rosulja"
        56, 57 -> "🌧️" to "Ledena rosulja"
        61 -> "🌧️" to "Slaba kiša"
        63 -> "🌧️" to "Kiša"
        65 -> "🌧️" to "Jaka kiša"
        66, 67 -> "🌧️" to "Ledena kiša"
        71 -> "🌨️" to "Slab sneg"
        73 -> "❄️" to "Sneg"
        75 -> "❄️" to "Jak sneg"
        77 -> "🌨️" to "Snežna zrna"
        80, 81 -> "🌦️" to "Pljuskovi"
        82 -> "🌧️" to "Jaki pljuskovi"
        85, 86 -> "🌨️" to "Snežni pljuskovi"
        95 -> "⛈️" to "Grmljavina"
        96, 99 -> "⛈️" to "Grmljavina sa gradom"
        else -> "🌡️" to "—"
    }
}
