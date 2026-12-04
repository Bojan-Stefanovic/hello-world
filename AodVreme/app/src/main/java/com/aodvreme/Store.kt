package com.aodvreme

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
    val enabled: Boolean = false,
    val placeName: String = "",
    val lat: Double = Double.NaN,
    val lon: Double = Double.NaN,
    val brightnessPct: Int = 5,
    val timeoutMin: Int = 0,      // 0 = nikad
    val minBatteryPct: Int = 15,  // 0 = uvek
) {
    val hasPlace get() = !lat.isNaN() && !lon.isNaN()
}

/** Podešavanja i poslednja prognoza (SharedPreferences + StateFlow za UI). */
object Store {
    private lateinit var sp: SharedPreferences
    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()
    private val _weather = MutableStateFlow<WeatherNow?>(null)
    val weather: StateFlow<WeatherNow?> = _weather.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun init(context: Context) {
        sp = context.getSharedPreferences("aod", Context.MODE_PRIVATE)
        _settings.value = Settings(
            enabled = sp.getBoolean("enabled", false),
            placeName = sp.getString("placeName", "") ?: "",
            lat = sp.getFloat("lat", Float.NaN).toDouble(),
            lon = sp.getFloat("lon", Float.NaN).toDouble(),
            brightnessPct = sp.getInt("brightness", 5),
            timeoutMin = sp.getInt("timeout", 0),
            minBatteryPct = sp.getInt("minBattery", 15),
        )
        if (sp.contains("w_temp")) _weather.value = WeatherNow(
            tempC = sp.getFloat("w_temp", 0f).toDouble(),
            code = sp.getInt("w_code", 0),
            isDay = sp.getBoolean("w_day", true),
            maxC = sp.getFloat("w_max", Float.NaN).toDouble().takeUnless { it.isNaN() },
            minC = sp.getFloat("w_min", Float.NaN).toDouble().takeUnless { it.isNaN() },
            updatedAt = sp.getLong("w_time", 0),
        )
    }

    fun update(f: (Settings) -> Settings) {
        val s = f(_settings.value)
        _settings.value = s
        sp.edit()
            .putBoolean("enabled", s.enabled).putString("placeName", s.placeName)
            .putFloat("lat", s.lat.toFloat()).putFloat("lon", s.lon.toFloat())
            .putInt("brightness", s.brightnessPct).putInt("timeout", s.timeoutMin).putInt("minBattery", s.minBatteryPct)
            .apply()
    }

    fun setPlace(name: String, lat: Double, lon: Double) {
        update { it.copy(placeName = name, lat = lat, lon = lon) }
        _weather.value = null
        sp.edit().remove("w_temp").apply()
    }

    fun saveWeather(w: WeatherNow) {
        _weather.value = w
        _error.value = null
        sp.edit()
            .putFloat("w_temp", w.tempC.toFloat()).putInt("w_code", w.code).putBoolean("w_day", w.isDay)
            .putFloat("w_max", (w.maxC ?: Double.NaN).toFloat()).putFloat("w_min", (w.minC ?: Double.NaN).toFloat())
            .putLong("w_time", w.updatedAt)
            .apply()
    }

    fun setError(e: String?) { _error.value = e }

    /** Osvežava prognozu ako je starija od maxAgeMs. Poziva se sa IO niti. */
    fun refreshIfStale(maxAgeMs: Long): Boolean {
        val s = settings.value
        if (!s.hasPlace) return false
        val w = weather.value
        if (w != null && System.currentTimeMillis() - w.updatedAt < maxAgeMs) return false
        return try {
            saveWeather(Weather.fetch(s.lat, s.lon)); true
        } catch (e: Exception) {
            setError("Prognoza nije osvežena: ${e.message ?: e.javaClass.simpleName}"); false
        }
    }
}

/** Zajedničko stanje servisa i AOD ekrana. */
object AodState {
    /** AOD ekran je trenutno prikazan. */
    @Volatile var visible = false
    /** Ne prikazuj AOD do sledećeg paljenja ekrana od strane korisnika (posle power dugmeta ili isteka vremena). */
    @Volatile var suppressed = false
    /** Signal AOD ekranu da se zatvori (npr. telefon otključan). */
    val dismiss = MutableStateFlow(0)
}
