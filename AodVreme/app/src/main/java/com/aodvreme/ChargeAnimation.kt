package com.aodvreme

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Crta jednu sličicu borca preko celog ekrana, na poziciji i veličini iz podešavanja (pikseli bez zamućivanja). */
@Composable
fun FighterLayer(spec: Fighter.Spec?, s: Settings, frame: Long, modifier: Modifier = Modifier, scale: Float = 1f) {
    val bmp = remember { Bitmap.createBitmap(Fighter.W, Fighter.H, Bitmap.Config.ARGB_8888) }
    val img = remember(bmp) { bmp.asImageBitmap() }
    Canvas(modifier.fillMaxSize()) {
        frame.hashCode() // čitanje stanja → ponovno crtanje svake sličice
        val sp = spec ?: return@Canvas
        bmp.setPixels(Fighter.render(sp), 0, Fighter.W, 0, 0, Fighter.W, Fighter.H)
        img.prepareToDraw()
        val px = (s.animPx / 10f).dp.toPx() * scale
        val w = (Fighter.W * px).roundToInt(); val h = (Fighter.H * px).roundToInt()
        val x = (s.animX * size.width - w / 2f).roundToInt()
        val y = (s.animY * size.height - h / 2f).roundToInt()
        drawImage(img, dstOffset = IntOffset(x, y), dstSize = IntSize(w, h), filterQuality = FilterQuality.None)
    }
}
