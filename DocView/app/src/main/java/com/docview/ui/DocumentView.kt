package com.docview.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import com.docview.model.Align
import com.docview.model.Block
import com.docview.model.CodeBlock
import com.docview.model.DocContent
import com.docview.model.PageBreak
import com.docview.model.Para
import com.docview.model.Picture
import com.docview.model.Rule
import com.docview.model.Run
import com.docview.model.Table

/** Tačka iz dokumenta → sp na ekranu (11 pt tekst ≈ 15 sp). */
const val PT_SP = 15f / 11f

/** Sve što je potrebno za crtanje blokova (uvećanje, tema, slike, pretraga). */
class DocRender(
    val zoom: Float, val dark: Boolean, val paper: Color, val ink: Color, val muted: Color, val grid: Color,
    val images: ImageCache, val query: String,
)

private class Item(val block: Int, val first: Boolean, val last: Boolean, val gap: Boolean = false)

@Composable
fun DocumentView(c: DocContent, search: SearchState) {
    val blocks = c.doc.blocks
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    val images = remember(c) { ImageCache(c.doc.images) }
    SearchRunner(search) { c.searchUnits() }

    // Stranice: PageBreak deli "papir" na listove; razmak između listova je posebna stavka.
    val items = remember(blocks) {
        val out = ArrayList<Item>()
        var start = true
        val real = blocks.indices.toList()
        for ((k, i) in real.withIndex()) {
            if (blocks[i] is PageBreak) { if (out.isNotEmpty() && !out.last().gap) { out[out.size - 1] = Item(out.last().block, out.last().first, true); out += Item(i, false, false, gap = true) }; start = true; continue }
            val nextBreak = k + 1 >= real.size || blocks[real[k + 1]] is PageBreak
            out += Item(i, start, nextBreak); start = false
        }
        if (out.isEmpty()) out += Item(-1, true, true)
        out
    }
    val itemOfBlock = remember(items) { HashMap<Int, Int>().apply { items.forEachIndexed { idx, it -> if (!it.gap) put(it.block, idx) } } }
    val list = rememberLazyListState()
    LaunchedEffect(search.current) { search.current?.let { h -> itemOfBlock[h.unit]?.let { list.animateScrollToItem(it, -200) } } }

    val r = DocRender(
        zoom, dark,
        paper = if (dark) Color(0xFF1E1F23) else Color.White,
        ink = if (dark) Color(0xFFE3E3E3) else Color(0xFF202124),
        muted = if (dark) Color(0xFF9AA0A6) else Color(0xFF5F6368),
        grid = if (dark) Color(0xFF3C4043) else Color(0xFFBDC1C6),
        images = images, query = search.highlight,
    )
    val pagePad = if (c.paged) 22.dp else 18.dp
    Box(Modifier.fillMaxSize().pinch({ z, _ -> zoom = (zoom * z).coerceIn(0.5f, 3f) })) {
        LazyColumn(state = list, contentPadding = PaddingValues(vertical = 12.dp), modifier = Modifier.fillMaxSize()) {
            items(items.size) { idx ->
                val it = items[idx]
                if (it.gap) { Spacer(Modifier.height(14.dp)); return@items }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    val shape = RoundedCornerShape(
                        topStart = if (it.first) 6.dp else 0.dp, topEnd = if (it.first) 6.dp else 0.dp,
                        bottomStart = if (it.last) 6.dp else 0.dp, bottomEnd = if (it.last) 6.dp else 0.dp,
                    )
                    Box(
                        Modifier.widthIn(max = 860.dp).fillMaxWidth().padding(horizontal = 10.dp).clip(shape).background(r.paper)
                            .padding(start = pagePad, end = pagePad, top = if (it.first) pagePad + 4.dp else 0.dp, bottom = if (it.last) pagePad + 12.dp else 0.dp)
                    ) {
                        if (it.block >= 0) {
                            val cur = search.current?.takeIf { h -> h.unit == it.block }?.nth
                            BlockView(blocks[it.block], r, cur, top = true)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BlockView(b: Block, r: DocRender, currentHit: Int?, top: Boolean = false) {
    when (b) {
        is Para -> ParaView(b, r, currentHit)
        is Table -> TableView(b, r, top)
        is Picture -> PictureView(b, r)
        is CodeBlock -> CodeView(b, r)
        Rule -> HorizontalDivider(Modifier.padding(vertical = (10 * r.zoom).dp), color = r.grid)
        PageBreak -> Spacer(Modifier.height(8.dp))
    }
}

private fun headingSize(h: Int): Float = when (h) { 7 -> 28f; 1 -> 24f; 2 -> 20f; 3 -> 18f; 4 -> 16.5f; 5 -> 15.5f; 6 -> 15f; else -> 15f }

fun runStyle(run: Run, r: DocRender, defaultColor: Color): SpanStyle {
    val deco = listOfNotNull(TextDecoration.Underline.takeIf { run.underline }, TextDecoration.LineThrough.takeIf { run.strike })
    return SpanStyle(
        fontWeight = if (run.bold) FontWeight.Bold else null,
        fontStyle = if (run.italic) FontStyle.Italic else null,
        textDecoration = if (deco.isEmpty()) null else TextDecoration.combine(deco),
        color = textColor(run.color, r.dark, defaultColor),
        fontSize = run.sizePt?.let { (it.coerceIn(5f, 72f) * PT_SP * r.zoom).sp } ?: TextUnit.Unspecified,
        fontFamily = if (run.code) FontFamily.Monospace else null,
        background = run.highlight?.let { fillColor(it, r.dark, r.paper) }
            ?: if (run.code) (if (r.dark) Color(0xFF2D2F34) else Color(0xFFF1F3F4)) else Color.Unspecified,
        baselineShift = when (run.baseline) { 1 -> BaselineShift.Superscript; -1 -> BaselineShift.Subscript; else -> null },
    ).let { if (run.baseline != 0) it.copy(fontSize = if (it.fontSize == TextUnit.Unspecified) 0.7.em else it.fontSize * 0.7f) else it }
}

fun annotate(runs: List<Run>, r: DocRender, color: Color): AnnotatedString = buildAnnotatedString {
    for (run in runs) {
        val st = runStyle(run, r, color)
        val link = run.link
        if (link != null && (link.startsWith("http") || link.startsWith("mailto:"))) {
            withLink(LinkAnnotation.Url(link, TextLinkStyles(style = st))) { append(run.text) }
        } else withStyle(st) { append(run.text) }
    }
}

@Composable
fun ParaView(p: Para, r: DocRender, currentHit: Int?) {
    val heading = p.heading
    val base = (if (heading > 0) headingSize(heading) else 15f) * r.zoom
    val text = remember(p, r.zoom, r.dark, r.query, currentHit) { annotate(p.runs, r, r.ink).withHits(r.query, currentHit) }
    val style = TextStyle(
        fontSize = base.sp, lineHeight = (base * if (heading > 0) 1.3f else 1.45f).sp,
        fontWeight = if (heading > 0) FontWeight.SemiBold else null, color = r.ink,
        textAlign = when (p.align) { Align.CENTER -> TextAlign.Center; Align.END -> TextAlign.End; Align.JUSTIFY -> TextAlign.Justify; Align.START -> TextAlign.Start },
    )
    val topSpace = if (heading in 1..3) 12f else if (heading > 0) 8f else 0f
    var m = Modifier.fillMaxWidth().padding(top = (topSpace * r.zoom).dp, bottom = ((if (heading > 0) 6f else 7f) * r.zoom).dp)
    if (p.quote > 0) m = m.padding(start = (4 * r.zoom).dp)
    Row(m.height(IntrinsicSize.Min)) {
        repeat(p.quote) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)))
            Spacer(Modifier.width((10 * r.zoom).dp))
        }
        val indent = (p.list?.level?.let { it * 22f } ?: (p.indentPt * 0.6f).coerceAtMost(120f)) * r.zoom
        if (indent > 0) Spacer(Modifier.width(indent.dp))
        p.list?.let { lm ->
            Text(lm.marker, style = style.copy(textAlign = TextAlign.Start, color = r.muted.takeIf { lm.marker.length == 1 } ?: r.ink),
                modifier = Modifier.width(max((22 * r.zoom).dp, (lm.marker.length * 8 * r.zoom).dp)))
        }
        if (text.isEmpty()) Spacer(Modifier.height((base * 1.2f).dp)) else Text(text, style = style, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun TableView(t: Table, r: DocRender, top: Boolean) {
    val cols = t.rows.maxOfOrNull { row -> row.sumOf { it.colSpan.coerceAtLeast(1) } }?.coerceAtLeast(1) ?: return
    val headerFill = if (r.dark) Color(0xFF2A2D33) else Color(0xFFF1F3F4)
    val body: @Composable (Modifier) -> Unit = { mod ->
        Column(mod.padding(vertical = (6 * r.zoom).dp).border(1.dp, r.grid)) {
            for (row in t.rows) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                var used = 0
                for (cell in row) {
                    val span = cell.colSpan.coerceAtLeast(1); used += span
                    val fill = cell.fill?.let { fillColor(it, r.dark, r.paper) } ?: if (cell.header) headerFill else Color.Transparent
                    Box(Modifier.weight(span.toFloat()).fillMaxHeight().background(fill).border(0.5.dp, r.grid).padding(horizontal = (6 * r.zoom).dp, vertical = (4 * r.zoom).dp)) {
                        Column {
                            for (b in cell.blocks) {
                                if (cell.header && b is Para) ParaView(b.copy(runs = b.runs.map { it.copy(bold = true) }), r, null) else BlockView(b, r, null)
                            }
                        }
                    }
                }
                if (used < cols) Spacer(Modifier.weight((cols - used).toFloat()))
            }
        }
    }
    if (!top) { body(Modifier.fillMaxWidth()); return }
    // Na vrhu dokumenta široka tabela može da se pomera vodoravno.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val minW: Dp = (cols * 92 * r.zoom).dp
        if (minW <= maxWidth) body(Modifier.fillMaxWidth())
        else Box(Modifier.horizontalScroll(rememberScrollState())) { body(Modifier.width(minW)) }
    }
}

@Composable
private fun PictureView(p: Picture, r: DocRender) {
    val bmp by produceState<ImageBitmap?>(r.images.cached(p.key), p.key) { value = r.images.get(p.key) }
    val wDp = p.widthPt?.let { (it * PT_SP * r.zoom).dp }
    val ratio = bmp?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: run {
        if (p.widthPt != null && p.heightPt != null && p.heightPt > 0) p.widthPt / p.heightPt else 1.5f
    }
    val m = Modifier.padding(vertical = (6 * r.zoom).dp).let { if (wDp != null) it.widthIn(max = wDp) else it }.fillMaxWidth().aspectRatio(ratio.coerceIn(0.05f, 20f))
    val b = bmp
    if (b != null) Image(b, null, m, contentScale = ContentScale.Fit)
    else Box(m.background(r.grid.copy(alpha = 0.25f), RectangleShape))
}

@Composable
private fun CodeView(b: CodeBlock, r: DocRender) {
    val text = remember(b, r.query) { AnnotatedString(b.text).withHits(r.query, null) }
    Box(
        Modifier.padding(vertical = (6 * r.zoom).dp).fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(if (r.dark) Color(0xFF26282C) else Color(0xFFF6F8FA)).horizontalScroll(rememberScrollState())
            .padding((12 * r.zoom).dp)
    ) {
        Text(text, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = (13 * r.zoom).sp, lineHeight = (19 * r.zoom).sp, color = r.ink), softWrap = false)
    }
}
