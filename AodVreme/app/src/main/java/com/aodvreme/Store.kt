package com.aodvreme

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** Sva podešavanja. Podrazumevane vrednosti su ovde. */
data class Settings(
    val enabled: Boolean = false,
    // Lokacija
    val placeName: String = "",
    val lat: Double = Double.NaN,
    val lon: Double = Double.NaN,
    // Prikaz
    val mode: String = MODE_ALWAYS,          // ALWAYS | TAP (dodirni za prikaz) | AUTO (gasi u mraku)
    val darkLux: Int = 3,                    // AUTO: ispod ovoliko luksa = mrak
    val fontKey: String = "thin",            // ključ iz Fonts.presets ili "custom"
    val clockStyle: String = STYLE_H,        // H vodoravno | V uspravno (sati iznad minuta)
    val clockSize: Int = 84,                 // sp
    val textSize: Int = 16,                  // sp
    val posX: Float = 0.5f,                  // centar prikaza, udeo širine ekrana
    val posY: Float = 0.30f,                 // centar prikaza, udeo visine ekrana
    val clockColor: Long = 0xFFFFFFFF,
    val textColor: Long = 0xFFBDBDBD,
    val showDate: Boolean = true,
    val showWeather: Boolean = true,
    val showMinMax: Boolean = true,
    val showPlace: Boolean = true,
    val showBattery: Boolean = true,
    val showNotifications: Boolean = true,
    val burnIn: Boolean = true,
    // Osvetljenost
    val dimPct: Int = 5,
    val activePct: Int = 30,
    val activeSec: Int = 8,
    val autoBrightness: Boolean = true,
    // Pokreti i dugmad
    val liftToWake: Boolean = true,
    val pocketMode: Boolean = true,
    val doubleTap: String = ACTION_LOCK,     // LOCK | BOUNCER | NONE
    val powerAction: String = ACTION_LOCK,   // LOCK (kao Samsung) | OFF
    // Zona otiska prsta
    val fpZone: Boolean = true,
    val fpIcon: Boolean = true,
    val fpX: Float = 0.5f,
    val fpY: Float = 0.87f,
    val fpSize: Int = 64,                    // dp
    // Animacija punjenja
    val chargeAnim: Boolean = true,
    val animPx: Int = 25,                    // veličina jednog piksela lika u desetinkama dp (25 = 2,5 dp)
    val animX: Float = 0.5f,
    val animY: Float = 0.66f,
    // Gašenje / baterija
    val timeoutMin: Int = 0,                 // 0 = nikad
    val minBatteryPct: Int = 15,             // 0 = uvek
) {
    val hasPlace get() = !lat.isNaN() && !lon.isNaN()

    fun toJson(): String = JSONObject().apply {
        put("enabled", enabled); put("placeName", placeName)
        if (hasPlace) { put("lat", lat); put("lon", lon) }
        put("mode", mode); put("darkLux", darkLux); put("fontKey", fontKey); put("clockStyle", clockStyle)
        put("clockSize", clockSize); put("textSize", textSize); put("posX", posX.toDouble()); put("posY", posY.toDouble())
        put("clockColor", clockColor); put("textColor", textColor)
        put("showDate", showDate); put("showWeather", showWeather); put("showMinMax", showMinMax)
        put("showPlace", showPlace); put("showBattery", showBattery); put("showNotifications", showNotifications)
        put("burnIn", burnIn)
        put("dimPct", dimPct); put("activePct", activePct); put("activeSec", activeSec); put("autoBrightness", autoBrightness)
        put("liftToWake", liftToWake); put("pocketMode", pocketMode); put("doubleTap", doubleTap); put("powerAction", powerAction)
        put("fpZone", fpZone); put("fpIcon", fpIcon); put("fpX", fpX.toDouble()); put("fpY", fpY.toDouble()); put("fpSize", fpSize)
        put("chargeAnim", chargeAnim); put("animPx", animPx); put("animX", animX.toDouble()); put("animY", animY.toDouble())
        put("timeoutMin", timeoutMin); put("minBatteryPct", minBatteryPct)
    }.toString()

    companion object {
        const val MODE_ALWAYS = "ALWAYS"
        const val MODE_TAP = "TAP"
        const val MODE_AUTO = "AUTO"
        const val STYLE_H = "H"
        const val STYLE_V = "V"
        const val ACTION_LOCK = "LOCK"
        const val ACTION_BOUNCER = "BOUNCER"
        const val ACTION_NONE = "NONE"
        const val ACTION_OFF = "OFF"

        fun fromJson(json: String): Settings {
            val o = JSONObject(json)
            val d = Settings()
            fun b(k: String, v: Boolean) = o.optBoolean(k, v)
            fun i(k: String, v: Int) = o.optInt(k, v)
            fun f(k: String, v: Float) = o.optDouble(k, v.toDouble()).toFloat()
            fun s(k: String, v: String) = o.optString(k, v)
            fun l(k: String, v: Long) = o.optLong(k, v)
            return Settings(
                enabled = b("enabled", d.enabled), placeName = s("placeName", d.placeName),
                lat = o.optDouble("lat", Double.NaN), lon = o.optDouble("lon", Double.NaN),
                mode = s("mode", d.mode), darkLux = i("darkLux", d.darkLux), fontKey = s("fontKey", d.fontKey), clockStyle = s("clockStyle", d.clockStyle),
                clockSize = i("clockSize", d.clockSize), textSize = i("textSize", d.textSize),
                posX = f("posX", d.posX), posY = f("posY", d.posY),
                clockColor = l("clockColor", d.clockColor), textColor = l("textColor", d.textColor),
                showDate = b("showDate", d.showDate), showWeather = b("showWeather", d.showWeather),
                showMinMax = b("showMinMax", d.showMinMax), showPlace = b("showPlace", d.showPlace),
                showBattery = b("showBattery", d.showBattery), showNotifications = b("showNotifications", d.showNotifications),
                burnIn = b("burnIn", d.burnIn),
                dimPct = i("dimPct", d.dimPct), activePct = i("activePct", d.activePct), activeSec = i("activeSec", d.activeSec),
                autoBrightness = b("autoBrightness", d.autoBrightness),
                liftToWake = b("liftToWake", d.liftToWake), pocketMode = b("pocketMode", d.pocketMode),
                doubleTap = s("doubleTap", d.doubleTap), powerAction = s("powerAction", d.powerAction),
                fpZone = b("fpZone", d.fpZone), fpIcon = b("fpIcon", d.fpIcon),
                fpX = f("fpX", d.fpX), fpY = f("fpY", d.fpY), fpSize = i("fpSize", d.fpSize),
                chargeAnim = b("chargeAnim", d.chargeAnim), animPx = i("animPx", d.animPx),
                animX = f("animX", d.animX), animY = f("animY", d.animY),
                timeoutMin = i("timeoutMin", d.timeoutMin), minBatteryPct = i("minBatteryPct", d.minBatteryPct),
            )
        }
    }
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
        _settings.value = sp.getString("settings_json", null)?.let {
            try { Settings.fromJson(it) } catch (_: Exception) { null }
        } ?: legacySettings()
        if (sp.contains("w_temp")) _weather.value = WeatherNow(
            tempC = sp.getFloat("w_temp", 0f).toDouble(),
            code = sp.getInt("w_code", 0),
            isDay = sp.getBoolean("w_day", true),
            maxC = sp.getFloat("w_max", Float.NaN).toDouble().takeUnless { it.isNaN() },
            minC = sp.getFloat("w_min", Float.NaN).toDouble().takeUnless { it.isNaN() },
            updatedAt = sp.getLong("w_time", 0),
        )
    }

    /** Podešavanja iz verzije 1.0. */
    private fun legacySettings() = Settings(
        enabled = sp.getBoolean("enabled", false),
        placeName = sp.getString("placeName", "") ?: "",
        lat = sp.getFloat("lat", Float.NaN).toDouble(),
        lon = sp.getFloat("lon", Float.NaN).toDouble(),
        dimPct = sp.getInt("brightness", 5),
        timeoutMin = sp.getInt("timeout", 0),
        minBatteryPct = sp.getInt("minBattery", 15),
    )

    fun update(f: (Settings) -> Settings) {
        val s = f(_settings.value)
        if (s == _settings.value) return
        _settings.value = s
        sp.edit().putString("settings_json", s.toJson()).apply()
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
    /** Ne prikazuj AOD do sledećeg paljenja ekrana od strane korisnika. */
    @Volatile var suppressed = false
    /** elapsedRealtime kada je ekran ugašen dok je AOD bio prikazan (power dugme). */
    @Volatile var powerPressedAt = 0L
    /** AUTO režim: ekran je ugašen zbog mraka (ne zbog power dugmeta); servis čeka da se upali svetlo. */
    @Volatile var darkOff = false
    /** Signal AOD ekranu da se zatvori (npr. telefon otključan). */
    val dismiss = MutableStateFlow(0)
}
