package com.docview.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---------------- pretraga ----------------

/** Pogodak: jedinica (blok, ćelija, slajd, red), početak u tekstu i redni broj pogotka u toj jedinici. */
data class Hit(val unit: Int, val start: Int, val nth: Int)

class SearchState {
    var active by mutableStateOf(false)
    var query by mutableStateOf("")
    var hits by mutableStateOf<List<Hit>>(emptyList())
    var index by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    val current: Hit? get() = hits.getOrNull(index)
    /** Upit koji se ističe u prikazu (prazan kad pretraga nije aktivna). */
    val highlight: String get() = if (active && query.length >= 1) query else ""
    fun next() { if (hits.isNotEmpty()) index = (index + 1) % hits.size }
    fun prev() { if (hits.isNotEmpty()) index = (index - 1 + hits.size) % hits.size }
    fun close() { active = false; query = ""; hits = emptyList(); index = 0 }
}

fun findHits(units: List<String>, q: String, limit: Int = 10_000): List<Hit> {
    if (q.isEmpty()) return emptyList()
    val out = ArrayList<Hit>()
    for ((u, text) in units.withIndex()) {
        var i = text.indexOf(q, ignoreCase = true); var n = 0
        while (i >= 0) { out += Hit(u, i, n++); if (out.size >= limit) return out; i = text.indexOf(q, i + q.length, ignoreCase = true) }
    }
    return out
}

/** Pokreće pretragu (sa malim zadrškom dok se kuca) nad jedinicama sadržaja. */
@Composable
fun SearchRunner(state: SearchState, units: () -> List<String>) {
    LaunchedEffect(state.query, state.active) {
        if (!state.active || state.query.isEmpty()) { state.hits = emptyList(); state.index = 0; return@LaunchedEffect }
        delay(250)
        state.busy = true
        val q = state.query
        state.hits = withContext(Dispatchers.Default) { findHits(units(), q) }
        state.index = 0
        state.busy = false
    }
}

/** Dodaje isticanje pogodaka u već izgrađen tekst. [current] = redni broj tekućeg pogotka u ovom tekstu. */
fun AnnotatedString.withHits(q: String, current: Int?): AnnotatedString {
    if (q.isEmpty()) return this
    var i = text.indexOf(q, ignoreCase = true)
    if (i < 0) return this
    val b = AnnotatedString.Builder(this)
    var n = 0
    while (i >= 0) {
        b.addStyle(SpanStyle(background = if (n == current) Palette.Current else Palette.Highlight, color = Color.Black), i, i + q.length)
        n++; i = text.indexOf(q, i + q.length, ignoreCase = true)
    }
    return b.toAnnotatedString()
}

// ---------------- pokreti ----------------

/**
 * Hvatanje dva prsta (uvećanje) pre nego što ga dobije lista; jedan prst ostaje listi za pomeranje.
 */
fun Modifier.pinch(onZoom: (zoom: Float, centroid: Offset) -> Unit, onEnd: () -> Unit = {}): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var zoomed = false
        do {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            if (ev.changes.count { it.pressed } >= 2) {
                val z = ev.calculateZoom()
                if (z != 1f) { onZoom(z, ev.calculateCentroid(useCurrent = true)); zoomed = true }
                ev.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (ev.changes.any { it.pressed })
        if (zoomed) onEnd()
    }
}

/** Stanje uvećanja za sliku ili slajd preko celog ekrana. */
class ZoomState {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    fun reset() { scale = 1f; offset = Offset.Zero }
}

/**
 * Uvećanje dva prsta, pomeranje kad je uvećano, dupli dodir za uvećanje/vraćanje.
 * Dok nije uvećano, jedan prst se ne troši (npr. listanje stranica radi).
 */
fun Modifier.zoomable(z: ZoomState, max: Float = 6f): Modifier = this
    .pointerInput(z) {
        fun clamp(o: Offset, s: Float) = Offset(
            o.x.coerceIn(-(s - 1) * size.width / 2, (s - 1) * size.width / 2),
            o.y.coerceIn(-(s - 1) * size.height / 2, (s - 1) * size.height / 2),
        )
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
                val ev = awaitPointerEvent()
                val n = ev.changes.count { it.pressed }
                if (n >= 2 || z.scale > 1.01f) {
                    val zoom = ev.calculateZoom(); val pan = ev.calculatePan()
                    val c = ev.calculateCentroid(useCurrent = true) - Offset(size.width / 2f, size.height / 2f)
                    val ns = (z.scale * zoom).coerceIn(1f, max)
                    z.offset = clamp(c - (c - z.offset) * (ns / z.scale) + pan, ns)
                    z.scale = ns
                    ev.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (ev.changes.any { it.pressed })
            if (z.scale < 1.03f) z.reset()
        }
    }
    .pointerInput(z) {
        detectTapGestures(onDoubleTap = { p ->
            if (z.scale > 1.01f) z.reset() else {
                val c = p - Offset(size.width / 2f, size.height / 2f)
                val ns = 2.5f
                z.offset = Offset((c.x - c.x * ns).coerceIn(-(ns - 1) * size.width / 2, (ns - 1) * size.width / 2),
                    (c.y - c.y * ns).coerceIn(-(ns - 1) * size.height / 2, (ns - 1) * size.height / 2))
                z.scale = ns
            }
        })
    }
    .graphicsLayer { scaleX = z.scale; scaleY = z.scale; translationX = z.offset.x; translationY = z.offset.y }

// ---------------- slike i boje ----------------

/** Dekodira bajtove slike, umanjeno tako da duža strana ne pređe [maxPx]. */
fun decodeImage(bytes: ByteArray, maxPx: Int): ImageBitmap? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    var sample = 1
    while (maxOf(o.outWidth, o.outHeight) / sample > maxPx) sample *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

/** Keš dekodiranih slika jednog dokumenta. */
class ImageCache(private val images: Map<String, ByteArray>, private val maxPx: Int = 2048) {
    private val map = HashMap<String, ImageBitmap?>()
    fun cached(key: String): ImageBitmap? = synchronized(map) { map[key] }
    suspend fun get(key: String): ImageBitmap? {
        synchronized(map) { if (map.containsKey(key)) return map[key] }
        val bmp = withContext(Dispatchers.IO) { images[key]?.let { decodeImage(it, maxPx) } }
        synchronized(map) { map[key] = bmp }
        return bmp
    }
}

/** U tamnoj temi tamne boje teksta postaju svetle (inače se ne vide na tamnom papiru). */
fun textColor(argb: Int?, dark: Boolean, default: Color): Color {
    argb ?: return default
    val c = Color(argb)
    if (dark && c.luminance() < 0.2f) return default
    return c
}

/** Popuna u tamnoj temi: prigušena prema papiru. */
fun fillColor(argb: Int, dark: Boolean, paper: Color): Color {
    val c = Color(argb)
    if (!dark) return c
    return Color(paper.red + (c.red - paper.red) * 0.35f, paper.green + (c.green - paper.green) * 0.35f, paper.blue + (c.blue - paper.blue) * 0.35f)
}
