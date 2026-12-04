package com.aodvreme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val SR = Locale.forLanguageTag("sr-Latn-RS")

/** Stanje uređaja koje AOD prikazuje. */
data class DeviceInfo(val batteryPct: Int?, val charging: Boolean)

/**
 * Ceo AOD prikaz preko celog ekrana. scale = 1 na pravom AOD-u, manje u pregledu (podešavanja),
 * tako da pregled izgleda isto kao pravi ekran.
 */
@Composable
fun AodCanvas(
    s: Settings,
    weather: WeatherNow?,
    notifs: List<NotifIcon>,
    now: LocalDateTime,
    is24h: Boolean,
    device: DeviceInfo,
    modifier: Modifier = Modifier,
    scale: Float = 1f,
    contentVisible: Boolean = true,
    shiftDp: Pair<Int, Int> = 0 to 0,
    highlightFp: Boolean = false,
) {
    val ctx = LocalContext.current
    val family = remember(s.fontKey, Fonts.version) { FontFamily(Fonts.typeface(ctx, s.fontKey)) }
    Box(modifier.fillMaxSize()) {
        if (contentVisible) {
            Column(
                Modifier.layout { m, c ->
                    val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
                    layout(c.maxWidth, c.maxHeight) {
                        val x = (s.posX * c.maxWidth - p.width / 2f + shiftDp.first.dp.toPx() * scale).roundToInt()
                        val y = (s.posY * c.maxHeight - p.height / 2f + shiftDp.second.dp.toPx() * scale).roundToInt()
                        p.place(x.coerceIn(0, (c.maxWidth - p.width).coerceAtLeast(0)), y.coerceIn(0, (c.maxHeight - p.height).coerceAtLeast(0)))
                    }
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AodText(s, family, weather, notifs, now, is24h, device, scale)
            }
        }
        if (s.fpZone && (s.fpIcon && contentVisible || highlightFp)) {
            FingerprintMark(s, scale, Color(s.textColor), if (highlightFp) 1f else 0.45f)
        }
    }
}

@Composable
private fun AodText(
    s: Settings, family: FontFamily, weather: WeatherNow?, notifs: List<NotifIcon>,
    now: LocalDateTime, is24h: Boolean, device: DeviceInfo, scale: Float,
) {
    val clockColor = Color(s.clockColor)
    val textColor = Color(s.textColor)
    val t = s.textSize * scale
    val tight = TextStyle(lineHeight = 1.0.em, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both))
    val hours = now.format(DateTimeFormatter.ofPattern(if (is24h) "HH" else "h", SR))
    val minutes = now.format(DateTimeFormatter.ofPattern("mm", SR))

    if (s.clockStyle == Settings.STYLE_V) {
        Text(hours, color = clockColor, fontSize = (s.clockSize * scale).sp, fontFamily = family, style = tight, textAlign = TextAlign.Center)
        Text(minutes, color = clockColor, fontSize = (s.clockSize * scale).sp, fontFamily = family, style = tight, textAlign = TextAlign.Center)
    } else {
        Text("$hours:$minutes", color = clockColor, fontSize = (s.clockSize * scale).sp, fontFamily = family, style = tight)
    }
    Spacer(Modifier.height((6 * scale).dp))
    if (s.showDate) {
        val date = now.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", SR)).replaceFirstChar { it.titlecase(SR) }
        Text(date, color = textColor, fontSize = t.sp, fontFamily = family)
    }
    if (s.showWeather) {
        Spacer(Modifier.height((8 * scale).dp))
        if (weather != null) {
            val (emoji, desc) = Weather.describe(weather.code, weather.isDay)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(emoji, fontSize = (t * 1.5f).sp, modifier = Modifier.alpha(0.8f))
                Spacer(Modifier.width((6 * scale).dp))
                Text("${weather.tempC.roundToInt()}°", color = clockColor, fontSize = (t * 1.8f).sp, fontFamily = family)
            }
            val line = listOfNotNull(desc, s.placeName.takeIf { s.showPlace && it.isNotBlank() }).joinToString(" · ")
            Text(line, color = textColor, fontSize = (t * 0.95f).sp, fontFamily = family)
            if (s.showMinMax && weather.maxC != null && weather.minC != null) {
                Text("↑ ${weather.maxC.roundToInt()}°   ↓ ${weather.minC.roundToInt()}°", color = textColor.copy(alpha = 0.75f),
                    fontSize = (t * 0.85f).sp, fontFamily = family)
            }
            val ageMin = ((System.currentTimeMillis() - weather.updatedAt) / 60_000).toInt()
            if (ageMin >= 90) Text("ažurirano pre ${ageMin / 60} h", color = textColor.copy(alpha = 0.6f), fontSize = (t * 0.75f).sp)
        } else {
            Text(if (s.hasPlace) "Čekam prognozu…" else "Izaberite grad u aplikaciji", color = textColor.copy(alpha = 0.7f),
                fontSize = (t * 0.9f).sp, fontFamily = family)
        }
    }
    if (s.showNotifications && notifs.isNotEmpty()) {
        Spacer(Modifier.height((10 * scale).dp))
        NotifRow(notifs, textColor, (t * 1.2f).dp)
    }
    if (s.showBattery && device.batteryPct != null) {
        Spacer(Modifier.height((8 * scale).dp))
        Text(
            (if (device.charging) "⚡ Punjenje · " else "") + "${device.batteryPct}%",
            color = textColor.copy(alpha = 0.75f), fontSize = (t * 0.8f).sp, fontFamily = family,
        )
    }
}

@Composable
private fun NotifRow(notifs: List<NotifIcon>, color: Color, size: androidx.compose.ui.unit.Dp) {
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(size / 2), verticalAlignment = Alignment.CenterVertically) {
        notifs.take(6).forEach { n ->
            val bmp = remember(n) {
                try { n.icon?.loadDrawable(ctx)?.toBitmap(64, 64)?.asImageBitmap() } catch (_: Exception) { null }
            }
            if (bmp != null) Image(bmp, null, Modifier.size(size), colorFilter = ColorFilter.tint(color))
        }
        if (notifs.size > 6) Text("+${notifs.size - 6}", color = color, fontSize = (size.value * 0.8f).sp)
    }
}

/** Oznaka zone senzora otiska (krug sa lukovima), na poziciji iz podešavanja. */
@Composable
private fun FingerprintMark(s: Settings, scale: Float, color: Color, alpha: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(s.fpX * size.width, s.fpY * size.height)
        val r = s.fpSize.dp.toPx() * scale / 2f
        val stroke = Stroke(width = (1.5f * scale).dp.toPx().coerceAtLeast(1f))
        drawCircle(color.copy(alpha = alpha * 0.6f), r, c, style = stroke)
        for (k in 1..3) {
            val rr = r * (0.22f * k)
            drawArc(
                color.copy(alpha = alpha), startAngle = 200f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(c.x - rr, c.y - rr * 0.9f), size = androidx.compose.ui.geometry.Size(rr * 2, rr * 2.2f), style = stroke,
            )
        }
    }
}
