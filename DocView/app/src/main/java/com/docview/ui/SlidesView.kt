package com.docview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.docview.R
import com.docview.model.Align
import com.docview.model.Deck
import com.docview.model.Para
import com.docview.model.Run
import com.docview.model.Shape as SlideShape
import com.docview.model.Slide
import com.docview.model.SlidesContent
import com.docview.model.Table
import com.docview.model.VAnchor
import kotlin.math.roundToInt

private object EllipseShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Generic(Path().apply { addOval(Rect(Offset.Zero, size)) })
}

@Composable
fun SlidesView(c: SlidesContent, search: SearchState) {
    val deck = c.deck
    val images = remember(c) { ImageCache(deck.images, 1600) }
    var present by rememberSaveable { mutableStateOf<Int?>(null) }
    val list = rememberLazyListState()
    SearchRunner(search) { c.searchUnits() }
    LaunchedEffect(search.current) { search.current?.let { list.animateScrollToItem(it.unit) } }

    LazyColumn(state = list, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
        itemsIndexed(deck.slides) { i, s ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 900.dp).fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.slide_n, i + 1), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 4.dp))
                        IconButton(onClick = { present = i }, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.Fullscreen, stringResource(R.string.full_screen), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Box(Modifier.shadow(2.dp, RoundedCornerShape(4.dp)).clip(RoundedCornerShape(4.dp)).clickable { present = i }) {
                        SlideCanvas(deck, s, images, search.highlight)
                    }
                    if (s.notes.isNotBlank()) Notes(s.notes)
                }
            }
        }
    }
    present?.let { start -> Presenter(deck, images, start) { present = null } }
}

@Composable
private fun Notes(text: String) {
    var open by remember { mutableStateOf(false) }
    Surface(onClick = { open = !open }, shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.notes), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = MaterialTheme.colorScheme.primary)
            }
            if (open) Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun Presenter(deck: Deck, images: ImageCache, start: Int, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val pager = rememberPagerState(initialPage = start) { deck.slides.size }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { i ->
                val z = remember { ZoomState() }
                Box(Modifier.fillMaxSize().zoomable(z), contentAlignment = Alignment.Center) {
                    SlideCanvas(deck, deck.slides[i], images, "", Modifier.padding(8.dp))
                }
            }
            Text("${pager.currentPage + 1} / ${deck.slides.size}", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 4.dp))
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(top = 32.dp, end = 8.dp)) { Icon(Icons.Filled.Close, stringResource(R.string.close), tint = Color.White) }
        }
    }
}

/** Jedan slajd: oblici se postavljaju kao udeo širine/visine; tekst se meri u tačkama srazmerno visini slajda. */
@Composable
fun SlideCanvas(deck: Deck, slide: Slide, images: ImageCache, query: String, modifier: Modifier = Modifier) {
    val ratio = (deck.widthPt / deck.heightPt).coerceIn(0.3f, 4f)
    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(ratio).background(Color(slide.background ?: 0xFFFFFFFF.toInt())).clip(RectangleShape)) {
        val d = LocalDensity.current
        val wPx = constraints.maxWidth.toFloat()
        val hPx = wPx / ratio
        val pxPerPt = wPx / deck.widthPt
        for (sh in slide.shapes) ShapeView(sh, wPx, hPx, pxPerPt, d, images, query)
    }
}

@Composable
private fun ShapeView(sh: SlideShape, W: Float, H: Float, k: Float, d: Density, images: ImageCache, query: String) {
    val w = with(d) { (sh.w * W).toDp() }; val h = with(d) { (sh.h * H).toDp() }
    val shape: Shape = if (sh.ellipse) EllipseShape else RectangleShape
    var m = Modifier.offset { IntOffset((sh.x * W).roundToInt(), (sh.y * H).roundToInt()) }.size(w, h)
    if (sh.rotation != 0f) m = m.rotate(sh.rotation)
    Box(m) {
        val isLine = sh.line != null && sh.fill == null && sh.text.isEmpty() && sh.image == null && sh.table == null && (sh.w * W < 2f || sh.h * H < 2f)
        if (isLine) {
            Canvas(Modifier.matchParentSize()) { drawLine(Color(sh.line!!), Offset.Zero, Offset(size.width, size.height), (1.2f * k).coerceAtLeast(1f)) }
            return@Box
        }
        if (sh.fill != null || sh.line != null) {
            var bg = Modifier.matchParentSize()
            sh.fill?.let { bg = bg.background(Color(it), shape) }
            sh.line?.let { bg = bg.border(with(d) { (0.9f * k).coerceAtLeast(1f).toDp() }, Color(it), shape) }
            Box(bg)
        }
        sh.image?.let { key ->
            val bmp by produceState<ImageBitmap?>(images.cached(key), key) { value = images.get(key) }
            bmp?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds) }
        }
        sh.table?.let { SlideTable(it, k, d, query) }
        if (sh.text.isNotEmpty()) {
            val inset = with(d) { (7.2f * k).toDp() }; val insetV = with(d) { (3.6f * k).toDp() }
            val align = when (sh.anchor) { VAnchor.TOP -> Alignment.TopStart; VAnchor.CENTER -> Alignment.CenterStart; VAnchor.BOTTOM -> Alignment.BottomStart }
            Box(Modifier.matchParentSize()) {
                Column(Modifier.align(align).fillMaxWidth().wrapContentHeight(unbounded = true, align = when (sh.anchor) { VAnchor.TOP -> Alignment.Top; VAnchor.CENTER -> Alignment.CenterVertically; VAnchor.BOTTOM -> Alignment.Bottom })
                    .padding(horizontal = inset, vertical = insetV)) {
                    for (p in sh.text) SlidePara(p, k, d, query)
                }
            }
        }
    }
}

private fun slideRunStyle(run: Run, k: Float, d: Density, defaultPt: Float): androidx.compose.ui.text.SpanStyle {
    val r = DocRender(1f, false, Color.White, Color.Black, Color.Gray, Color.Gray, ImageCache(emptyMap()), "")
    val base = runStyle(run.copy(sizePt = null), r, Color(run.color ?: 0xFF000000.toInt()))
    return base.copy(fontSize = with(d) { ((run.sizePt ?: defaultPt) * k).toSp() })
}

@Composable
private fun SlidePara(p: Para, k: Float, d: Density, query: String) {
    val defaultPt = p.runs.firstOrNull { it.sizePt != null }?.sizePt ?: 18f
    val text = remember(p, k, query) {
        androidx.compose.ui.text.buildAnnotatedString { for (run in p.runs) { pushStyle(slideRunStyle(run, k, d, defaultPt)); append(run.text); pop() } }.withHits(query, null)
    }
    val fs = with(d) { (defaultPt * k).toSp() }
    val style = TextStyle(
        fontSize = fs, lineHeight = fs * 1.15f,
        textAlign = when (p.align) { Align.CENTER -> TextAlign.Center; Align.END -> TextAlign.End; Align.JUSTIFY -> TextAlign.Justify; Align.START -> TextAlign.Start },
        color = Color(p.runs.firstOrNull()?.color ?: 0xFF000000.toInt()),
    )
    val indent = with(d) { ((p.list?.level ?: 0) * 27f * k + p.indentPt * k).toDp() }
    Row(Modifier.fillMaxWidth().padding(start = indent, bottom = with(d) { (defaultPt * 0.25f * k).toDp() })) {
        p.list?.let { lm -> Text(lm.marker, style = style.copy(textAlign = TextAlign.Start), modifier = Modifier.width(with(d) { (defaultPt * 1.3f * k * (if (lm.marker.length > 2) 1.6f else 1f)).toDp() })) }
        if (text.isEmpty()) Spacer(Modifier.height(with(d) { (defaultPt * k).toDp() })) else Text(text, style = style, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SlideTable(t: Table, k: Float, d: Density, query: String) {
    val cols = t.rows.maxOfOrNull { r -> r.sumOf { it.colSpan.coerceAtLeast(1) } }?.coerceAtLeast(1) ?: return
    val line = Color(0xFF9AA0A6)
    Column(Modifier.fillMaxWidth().border(1.dp, line)) {
        t.rows.forEachIndexed { ri, row ->
            Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                var used = 0
                for (cell in row) {
                    val span = cell.colSpan.coerceAtLeast(1); used += span
                    val fill = cell.fill?.let { Color(it) } ?: if (cell.header) Color(0xFF4472C4) else if (ri % 2 == 1) Color(0xFFE9EDF4) else Color(0xFFCFD5EA)
                    Box(Modifier.weight(span.toFloat()).fillMaxSize().background(fill).border(0.5.dp, Color.White).padding(with(d) { (5f * k).toDp() })) {
                        Column {
                            for (b in cell.blocks) if (b is Para) SlidePara(
                                if (cell.header && cell.fill == null) b.copy(runs = b.runs.map { it.copy(bold = true, color = 0xFFFFFFFF.toInt()) }) else b, k, d, query)
                        }
                    }
                }
                if (used < cols) Spacer(Modifier.weight((cols - used).toFloat()))
            }
        }
    }
}
