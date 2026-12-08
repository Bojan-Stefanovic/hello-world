package com.docview.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

/** PDF preko ugrađenog Android PdfRenderer-a (bez dodatnih biblioteka). */
class PdfDoc(file: File) : Closeable {
    private val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = try { PdfRenderer(pfd) } catch (e: Throwable) { pfd.close(); throw e }
    val count = renderer.pageCount
    /** Odnos širina/visina svake stranice. */
    val ratios: FloatArray = FloatArray(count) { i -> renderer.openPage(i).use { it.width.toFloat() / it.height.coerceAtLeast(1) } }
    private val lock = Mutex()
    @OptIn(ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val cache = object : LruCache<String, Bitmap>(64 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    private var closed = false

    fun cached(i: Int, w: Int): Bitmap? = cache.get("$i@$w")

    suspend fun render(i: Int, w: Int): Bitmap? = withContext(io) {
        cache.get("$i@$w")?.let { return@withContext it }
        lock.withLock {
            if (closed) return@withLock null
            renderer.openPage(i).use { p ->
                val h = (w.toFloat() * p.height / p.width).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                cache.put("$i@$w", bmp)
                bmp
            }
        }
    }

    override fun close() {
        closed = true
        runCatching { renderer.close() }; runCatching { pfd.close() }
        cache.evictAll()
    }
}

@Composable
fun PdfView(file: File, onPages: (Int) -> Unit, onError: @Composable (Throwable) -> Unit) {
    val state by produceState<Result<PdfDoc>?>(null, file) {
        val r = withContext(Dispatchers.IO) { runCatching { PdfDoc(file) } }
        value = r
        r.getOrNull()?.let { onPages(it.count) }
        awaitDispose { r.getOrNull()?.close() }
    }
    val res = state ?: return CenterProgress()
    res.exceptionOrNull()?.let { return onError(it) }
    val doc = res.getOrThrow()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val viewW = constraints.maxWidth.toFloat()
        val padPx = with(density) { 8.dp.toPx() }
        val gapPx = with(density) { 8.dp.toPx() }
        var zoom by remember { mutableFloatStateOf(1f) }
        val hs = rememberScrollState()
        val list = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val pageW = (viewW - 2 * padPx) * zoom
        // Rezolucija iscrtavanja: zaokružena (da se ne crta ponovo pri svakom pokretu) i ograničena zbog memorije.
        val renderW = run {
            val step = 256
            ((pageW / step).toInt() + 1).times(step).coerceAtMost(2048).coerceAtLeast(256)
        }

        fun zoomTo(nz0: Float, cx: Float, cy: Float) {
            val nz = nz0.coerceIn(1f, 5f); val f = nz / zoom
            if (f == 1f) return
            // Apsolutni vertikalni položaj (zbir visina stranica pre prve vidljive).
            val oldW = pageW
            fun heightOf(i: Int, w: Float) = w / doc.ratios[i] + gapPx
            var abs = padPx
            for (i in 0 until list.firstVisibleItemIndex) abs += heightOf(i, oldW)
            abs += list.firstVisibleItemScrollOffset
            val target = (abs + cy) * f - cy
            val newW = oldW * f
            var acc = padPx; var idx = 0
            while (idx < doc.count - 1 && acc + heightOf(idx, newW) <= target) { acc += heightOf(idx, newW); idx++ }
            val hx = ((hs.value + cx) * f - cx)
            zoom = nz
            scope.launch { list.scrollToItem(idx, (target - acc).toInt().coerceAtLeast(0)) }
            scope.launch { hs.scrollTo(hx.toInt().coerceAtLeast(0)) }
        }

        Box(
            Modifier.fillMaxSize()
                .pinch({ z, c -> zoomTo(zoom * z, c.x, c.y) })
                .pointerInput(doc) { detectTapGestures(onDoubleTap = { p -> zoomTo(if (zoom > 1.2f) 1f else 2.5f, p.x, p.y) }) }
                .horizontalScroll(hs, enabled = zoom > 1.01f)
        ) {
            LazyColumn(
                state = list,
                modifier = Modifier.width(with(density) { (pageW + 2 * padPx).toDp() }).fillMaxHeight(),
                contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(doc.count) { i -> PdfPage(doc, i, with(density) { pageW.toDp() }, renderW) }
            }
        }
        val page by remember { derivedStateOf { list.firstVisibleItemIndex + if (list.firstVisibleItemScrollOffset > 200) 1 else 0 } }
        Text(
            "${(page + 1).coerceAtMost(doc.count)} / ${doc.count}", color = Color.White, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).background(Color(0xCC202124), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun PdfPage(doc: PdfDoc, i: Int, width: androidx.compose.ui.unit.Dp, renderW: Int) {
    var bmp by remember(doc, i) { mutableStateOf<ImageBitmap?>(doc.cached(i, renderW)?.asImageBitmap()) }
    LaunchedEffect(doc, i, renderW) { doc.render(i, renderW)?.let { bmp = it.asImageBitmap() } }
    Box(Modifier.width(width).aspectRatio(doc.ratios[i].coerceIn(0.05f, 20f)).shadow(1.5.dp).background(Color.White)) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
    }
}
