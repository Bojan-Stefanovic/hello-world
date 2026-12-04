package com.aodvreme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Crta jednu sličicu lika preko celog ekrana, na poziciji i veličini iz podešavanja. */
@Composable
fun FighterLayer(shot: ChargeDirector.Shot?, s: Settings, frame: Long, modifier: Modifier = Modifier, scale: Float = 1f) {
    val ctx = LocalContext.current
    Canvas(modifier.fillMaxSize()) {
        frame.hashCode() // čitanje stanja → ponovno crtanje svake sličice
        val sh = shot ?: return@Canvas
        val img = Sprites.frame(ctx, sh.seq, sh.index) ?: return@Canvas
        val h = (s.animDp.dp.toPx() * scale).roundToInt()
        val w = (h * Sprites.W / Sprites.H.toFloat()).roundToInt()
        val x = (s.animX * size.width - w / 2f).roundToInt()
        val y = (s.animY * size.height - h / 2f).roundToInt()
        drawImage(img, dstOffset = IntOffset(x, y), dstSize = IntSize(w, h), filterQuality = FilterQuality.Low)
    }
}
