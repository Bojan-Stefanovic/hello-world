package com.aodvreme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    @Test fun parsesForecast() {
        val json = """{"latitude":44.8,"longitude":20.46,"current":{"time":"2026-12-04T10:00","temperature_2m":6.7,
            "weather_code":3,"is_day":1},"daily":{"time":["2026-12-04"],"temperature_2m_max":[9.4],"temperature_2m_min":[2.1]}}"""
        val w = Weather.parseForecast(json, 123L)
        assertEquals(6.7, w.tempC, 0.001)
        assertEquals(3, w.code)
        assertTrue(w.isDay)
        assertEquals(9.4, w.maxC!!, 0.001)
        assertEquals(2.1, w.minC!!, 0.001)
        assertEquals("Oblačno", Weather.describe(w.code, w.isDay).second)
    }

    @Test fun parsesPlaces() {
        val json = """{"results":[{"name":"Beograd","latitude":44.80401,"longitude":20.46513,"country":"Srbija","admin1":"Central Serbia"}]}"""
        val p = Weather.parsePlaces(json)
        assertEquals(1, p.size)
        assertEquals("Beograd", p[0].name)
        assertEquals("Central Serbia, Srbija", p[0].detail)
        assertTrue(Weather.parsePlaces("{}").isEmpty())
    }

    @Test fun nightClearShowsMoon() {
        assertEquals("🌙", Weather.describe(0, false).first)
    }
}

class SettingsTest {
    @Test fun jsonRoundTrip() {
        val s = Settings(enabled = true, placeName = "Novi Sad", lat = 45.25, lon = 19.84, fontKey = "serif",
            clockStyle = Settings.STYLE_V, clockSize = 120, posX = 0.3f, posY = 0.6f, clockColor = 0xFF4FC3F7,
            showMinMax = false, doubleTap = Settings.ACTION_BOUNCER, powerAction = Settings.ACTION_OFF, fpY = 0.9f, fpSize = 80)
        assertEquals(s, Settings.fromJson(s.toJson()))
    }

    @Test fun missingKeysUseDefaults() {
        val s = Settings.fromJson("{\"clockSize\":100}")
        assertEquals(100, s.clockSize)
        assertEquals(Settings().textSize, s.textSize)
        assertTrue(s.lat.isNaN())
    }
}
