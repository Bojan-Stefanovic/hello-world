package com.aodvreme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val SR = Locale.forLanguageTag("sr-Latn-RS")
private val Dim = Color(0xFFBDBDBD)
private val Dimmer = Color(0xFF8A8A8A)

/** Sadržaj AOD ekrana: sat, datum, a ispod temperatura i vreme. scale služi za pregled u podešavanjima. */
@Composable
fun AodContent(
    now: LocalDateTime,
    is24h: Boolean,
    weather: WeatherNow?,
    place: String,
    batteryPct: Int?,
    modifier: Modifier = Modifier,
    scale: Float = 1f,
) {
    val clock = now.format(DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm", SR))
    val date = now.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", SR)).replaceFirstChar { it.titlecase(SR) }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(clock, color = Color.White, fontSize = (76 * scale).sp, fontWeight = FontWeight.Light,
            modifier = Modifier.alpha(0.9f))
        Text(date, color = Dim, fontSize = (16 * scale).sp)
        Spacer(Modifier.height((14 * scale).dp))
        if (weather != null) {
            val (emoji, desc) = Weather.describe(weather.code, weather.isDay)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Text(emoji, fontSize = (26 * scale).sp, modifier = Modifier.alpha(0.75f))
                Spacer(Modifier.width((8 * scale).dp))
                Text("${weather.tempC.roundToInt()}°", color = Color.White, fontSize = (30 * scale).sp,
                    fontWeight = FontWeight.Normal, modifier = Modifier.alpha(0.9f))
            }
            Text(listOf(desc, place).filter { it.isNotBlank() }.joinToString(" · "), color = Dim, fontSize = (15 * scale).sp)
            val range = if (weather.maxC != null && weather.minC != null)
                "↑ ${weather.maxC.roundToInt()}°  ↓ ${weather.minC.roundToInt()}°" else null
            val ageMin = ((System.currentTimeMillis() - weather.updatedAt) / 60_000).toInt()
            val age = if (ageMin >= 90) "ažurirano pre ${ageMin / 60} h" else null
            listOfNotNull(range, age).takeIf { it.isNotEmpty() }?.let {
                Text(it.joinToString("   "), color = Dimmer, fontSize = (13 * scale).sp)
            }
        } else {
            Text(if (place.isBlank()) "Izaberite grad u aplikaciji" else "Čekam prognozu…", color = Dimmer, fontSize = (14 * scale).sp)
        }
        if (batteryPct != null) {
            Spacer(Modifier.height((10 * scale).dp))
            Text("$batteryPct%", color = Dimmer, fontSize = (12 * scale).sp)
        }
    }
}
