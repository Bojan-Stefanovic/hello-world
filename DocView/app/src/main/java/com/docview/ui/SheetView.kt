package com.docview.ui

import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.FloatExponentialDecaySpec
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docview.R
import com.docview.formats.XlsxReader
import com.docview.model.Align
import com.docview.model.Merge
import com.docview.model.Sheet
import com.docview.model.SheetCell
import com.docview.model.SheetContent
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

fun colName(c: Int): String { var x = c + 1; val sb = StringBuilder(); while (x > 0) { x--; sb.insert(0, 'A' + x % 26); x /= 26 }; return sb.toString() }

@Composable
fun SheetView(c: SheetContent, search: SearchState) {
    var sheetIdx by rememberSaveable { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var jump by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    SearchRunner(search) { c.searchUnits() }
    LaunchedEffect(search.current) {
        val h = search.current ?: return@LaunchedEffect
        val (s, r, col) = c.cellUnits[h.unit]
        sheetIdx = s; selected = r to col; jump = r to col
    }
    val sheets = c.book.sheets
    if (sheets.isEmpty()) return
    val sheet = sheets[sheetIdx.coerceIn(0, sheets.size - 1)]
    Column(Modifier.fillMaxSize()) {
        CellBar(sheet, selected)
        if (sheet.truncated) Text(
            stringResource(R.string.truncated, XlsxReader.MAX_CELLS), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Grid(sheet, selected, search.highlight, jump, onSelect = { selected = it }, onJumped = { jump = null })
        }
        SheetTabs(sheets.map { it.name }, sheetIdx) { sheetIdx = it; selected = null }
    }
}

@Composable
private fun CellBar(sheet: Sheet, sel: Pair<Int, Int>?) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.widthIn(min = 56.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                    Text(sel?.let { colName(it.second) + (it.first + 1) } ?: "", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
                Text("  fx  ", color = MaterialTheme.colorScheme.outline, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.labelLarge)
                Box(Modifier.weight(1f).heightIn(max = 72.dp).verticalScroll(rememberScrollState())) {
                    SelectionContainer { Text(sel?.let { sheet.cell(it.first, it.second)?.text } ?: "", style = MaterialTheme.typography.bodyMedium) }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun SheetTabs(names: List<String>, current: Int, onPick: (Int) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp)) {
                names.forEachIndexed { i, n ->
                    val sel = i == current
                    Surface(
                        onClick = { onPick(i) }, shape = RoundedCornerShape(8.dp),
                        color = if (sel) Palette.Sheet.copy(alpha = 0.14f) else Color.Transparent,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(n, color = if (sel) Palette.Sheet else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp).padding(horizontal = 14.dp, vertical = 8.dp))
                            if (sel) Box(Modifier.width(24.dp).height(3.dp).background(Palette.Sheet, RoundedCornerShape(2.dp)))
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}

/** Geometrija tabele u dp (bez uvećanja): početak svake kolone i reda. */
private class Geo(sheet: Sheet) {
    val nCols = max(sheet.maxCol + 1 + 3, 12).coerceAtMost(16384)
    val nRows = max(sheet.maxRow + 1 + 20, 60).coerceAtMost(1_048_576)
    val colX = FloatArray(nCols + 1).also { a -> for (c in 0 until nCols) a[c + 1] = a[c] + (sheet.colWidths[c]?.let { if (it <= 0f) 0f else (it * 7f + 5f) * 1.15f } ?: 74f) }
    val rowY = FloatArray(nRows + 1).also { a -> for (r in 0 until nRows) a[r + 1] = a[r] + (sheet.rowHeights[r]?.let { if (it <= 0f) 0f else it * 1.6f } ?: 24f) }
    val anchors = HashMap<Long, Merge>()
    val covered = HashSet<Long>()
    init {
        for (m in sheet.merges) {
            anchors[key(m.r0, m.c0)] = m
            if ((m.r1 - m.r0 + 1).toLong() * (m.c1 - m.c0 + 1) <= 20_000) for (r in m.r0..m.r1) for (c in m.c0..m.c1) if (r != m.r0 || c != m.c0) covered += key(r, c)
        }
    }
    fun key(r: Int, c: Int) = (r.toLong() shl 20) or c.toLong()
    /** Indeks prvog elementa i takvog da a[i+1] > v. */
    fun index(a: FloatArray, v: Float): Int {
        var lo = 0; var hi = a.size - 2
        while (lo < hi) { val mid = (lo + hi + 1) / 2; if (a[mid] <= v) lo = mid else hi = mid - 1 }
        return lo
    }
    fun mergeOf(r: Int, c: Int): Merge? = anchors[key(r, c)] ?: if (key(r, c) in covered) anchors.values.firstOrNull { r in it.r0..it.r1 && c in it.c0..it.c1 } else null
}

@Composable
private fun Grid(sheet: Sheet, selected: Pair<Int, Int>?, query: String, jump: Pair<Int, Int>?, onSelect: (Pair<Int, Int>) -> Unit, onJumped: () -> Unit) {
    val geo = remember(sheet) { Geo(sheet) }
    val density = LocalDensity.current.density
    var scale by remember(sheet) { mutableFloatStateOf(1f) }
    var ox by remember(sheet) { mutableFloatStateOf(0f) }
    var oy by remember(sheet) { mutableFloatStateOf(0f) }
    var view by remember { mutableStateOf(Size.Zero) }
    val scope = rememberCoroutineScope()
    var fling by remember { mutableStateOf<Job?>(null) }
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val colors = GridColors(
        paper = if (dark) Color(0xFF1E1F23) else Color.White,
        ink = if (dark) Color(0xFFE3E3E3) else Color(0xFF202124),
        line = if (dark) Color(0xFF3C4043) else Color(0xFFE2E3E3),
        header = if (dark) Color(0xFF282A2F) else Color(0xFFF8F9FA),
        headerInk = if (dark) Color(0xFF9AA0A6) else Color(0xFF5F6368),
        headerSel = if (dark) Color(0xFF34405A) else Color(0xFFD3E3FD),
        sel = Palette.Blue, dark = dark,
    )
    val hw = 44f * density; val hh = 26f * density

    fun maxX() = max(0f, geo.colX[geo.nCols] * density * scale - (view.width - hw))
    fun maxY() = max(0f, geo.rowY[geo.nRows] * density * scale - (view.height - hh))

    LaunchedEffect(jump, view) {
        val (r, c) = jump ?: return@LaunchedEffect
        if (view == Size.Zero) return@LaunchedEffect
        val k = density * scale
        val cx = geo.colX[c] * k; val cy = geo.rowY[r] * k
        val vw = view.width - hw; val vh = view.height - hh
        if (cx < ox || cx + (geo.colX[c + 1] - geo.colX[c]) * k > ox + vw) ox = (cx - vw / 3).coerceIn(0f, maxX())
        if (cy < oy || cy + (geo.rowY[r + 1] - geo.rowY[r]) * k > oy + vh) oy = (cy - vh / 3).coerceIn(0f, maxY())
        onJumped()
    }

    Canvas(
        Modifier.fillMaxSize().clipToBounds()
            .pointerInput(sheet) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fling?.cancel()
                    val tracker = VelocityTracker(); tracker.addPosition(down.uptimeMillis, down.position)
                    var moved = false; var multi = false; var travel = Offset.Zero
                    do {
                        val ev = awaitPointerEvent()
                        val zoom = ev.calculateZoom(); val pan = ev.calculatePan()
                        if (ev.changes.count { it.pressed } >= 2) multi = true
                        if (!moved) { travel += pan; if (travel.getDistance() > viewConfiguration.touchSlop || (multi && zoom != 1f)) moved = true }
                        if (moved) {
                            if (zoom != 1f) {
                                val ns = (scale * zoom).coerceIn(0.35f, 4f); val f = ns / scale
                                val cen = ev.calculateCentroid(useCurrent = true)
                                val cx = cen.x - hw; val cy = cen.y - hh
                                ox = (ox + cx) * f - cx; oy = (oy + cy) * f - cy
                                scale = ns
                            }
                            ox = (ox - pan.x).coerceIn(0f, maxX()); oy = (oy - pan.y).coerceIn(0f, maxY())
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                        ev.changes.firstOrNull()?.let { tracker.addPosition(it.uptimeMillis, it.position) }
                    } while (ev.changes.any { it.pressed })
                    if (moved && !multi) {
                        val v = tracker.calculateVelocity()
                        fling = scope.launch {
                            launch { animateDecay(ox, -v.x, FloatExponentialDecaySpec()) { value, _ -> ox = value.coerceIn(0f, maxX()) } }
                            launch { animateDecay(oy, -v.y, FloatExponentialDecaySpec()) { value, _ -> oy = value.coerceIn(0f, maxY()) } }
                        }
                    }
                }
            }
            .pointerInput(sheet) {
                detectTapGestures { p ->
                    if (p.x < hw || p.y < hh) return@detectTapGestures
                    val k = density * scale
                    val c = geo.index(geo.colX, (p.x - hw + ox) / k); val r = geo.index(geo.rowY, (p.y - hh + oy) / k)
                    val m = geo.mergeOf(r, c)
                    onSelect(if (m != null) m.r0 to m.c0 else r to c)
                }
            }
    ) {
        view = size
        drawGrid(sheet, geo, measurer, colors, density * scale, ox, oy, hw, hh, selected, query, scale)
    }
}

private class GridColors(val paper: Color, val ink: Color, val line: Color, val header: Color, val headerInk: Color, val headerSel: Color, val sel: Color, val dark: Boolean)

private fun DrawScope.drawGrid(
    sheet: Sheet, g: Geo, tm: TextMeasurer, col: GridColors, k: Float, ox: Float, oy: Float, hw: Float, hh: Float,
    sel: Pair<Int, Int>?, query: String, scale: Float,
) {
    drawRect(col.paper)
    val vw = size.width - hw; val vh = size.height - hh
    val c0 = g.index(g.colX, ox / k); val c1 = g.index(g.colX, (ox + vw) / k)
    val r0 = g.index(g.rowY, oy / k); val r1 = g.index(g.rowY, (oy + vh) / k)
    fun x(c: Int) = hw + g.colX[c] * k - ox
    fun y(r: Int) = hh + g.rowY[r] * k - oy
    val pad = 4f * k
    val fontPx = 12.5f * k

    clipRect(hw, hh, size.width, size.height) {
        // Popune ćelija.
        for (r in r0..r1) { val row = sheet.rows[r] ?: continue
            for (c in c0..c1) { val cell = row[c] ?: continue
                val f = cell.style?.fill ?: continue
                if (g.key(r, c) in g.covered || g.anchors.containsKey(g.key(r, c))) continue
                drawRect(fillColor(f, col.dark, col.paper), Offset(x(c), y(r)), Size(x(c + 1) - x(c), y(r + 1) - y(r)))
            }
        }
        // Mreža.
        for (c in c0..c1 + 1) { val xx = x(c); drawLine(col.line, Offset(xx, hh), Offset(xx, min(size.height, y(g.nRows))), 1f) }
        for (r in r0..r1 + 1) { val yy = y(r); drawLine(col.line, Offset(hw, yy), Offset(min(size.width, x(g.nCols)), yy), 1f) }
        // Spojene ćelije.
        for (m in sheet.merges) {
            if (m.r1 < r0 || m.r0 > r1 || m.c1 < c0 || m.c0 > c1) continue
            val cell = sheet.cell(m.r0, m.c0)
            val tl = Offset(x(m.c0), y(m.r0)); val sz = Size(x(m.c1 + 1) - tl.x, y(m.r1 + 1) - tl.y)
            drawRect(cell?.style?.fill?.let { fillColor(it, col.dark, col.paper) } ?: col.paper, tl, sz)
            drawRect(col.line, tl, sz, style = Stroke(1f))
            if (cell != null) drawCellText(tm, cell, tl.x, tl.y, sz.width, sz.height, tl.x + sz.width, col, fontPx, pad, query, true)
        }
        // Tekst.
        if (fontPx >= 4f) for (r in r0..r1) { val row = sheet.rows[r] ?: continue
            for (c in c0..c1) { val cell = row[c] ?: continue
                if (cell.text.isEmpty()) continue
                val key = g.key(r, c)
                if (key in g.covered || g.anchors.containsKey(key)) continue
                // Tekst poravnat levo se "preliva" u prazne ćelije desno (kao u Excelu).
                var right = x(c + 1)
                if (!cell.numeric && cell.style?.wrap != true && (cell.style?.align ?: Align.START) == Align.START) {
                    var cc = c + 1
                    while (cc <= c1 + 10 && cc < g.nCols && (row[cc]?.text.isNullOrEmpty()) && g.key(r, cc) !in g.covered && !g.anchors.containsKey(g.key(r, cc))) { right = x(cc + 1); cc++ }
                }
                drawCellText(tm, cell, x(c), y(r), x(c + 1) - x(c), y(r + 1) - y(r), right, col, fontPx, pad, query, false)
            }
        }
        // Izabrana ćelija.
        sel?.let { (r, c) ->
            val m = g.anchors[g.key(r, c)]
            val tl = Offset(x(c), y(r)); val br = Offset(x((m?.c1 ?: c) + 1), y((m?.r1 ?: r) + 1))
            drawRect(col.sel, tl, Size(br.x - tl.x, br.y - tl.y), style = Stroke(2.dp.toPx()))
        }
    }

    // Zaglavlja (slova kolona i brojevi redova).
    val headStyle = TextStyle(fontSize = 11.sp, color = col.headerInk)
    drawRect(col.header, Offset(hw, 0f), Size(size.width - hw, hh))
    drawRect(col.header, Offset(0f, hh), Size(hw, size.height - hh))
    clipRect(hw, 0f, size.width, hh) {
        for (c in c0..c1) {
            val l = x(c); val w = x(c + 1) - l
            if (sel?.second == c) drawRect(col.headerSel, Offset(l, 0f), Size(w, hh))
            drawLine(col.line, Offset(l, 0f), Offset(l, hh), 1f)
            if (w > 14f) { val t = tm.measure(colName(c), headStyle); drawText(t, topLeft = Offset(l + (w - t.size.width) / 2, (hh - t.size.height) / 2)) }
        }
    }
    clipRect(0f, hh, hw, size.height) {
        for (r in r0..r1) {
            val t0 = y(r); val h = y(r + 1) - t0
            if (sel?.first == r) drawRect(col.headerSel, Offset(0f, t0), Size(hw, h))
            drawLine(col.line, Offset(0f, t0), Offset(hw, t0), 1f)
            if (h > 10f) { val t = tm.measure((r + 1).toString(), headStyle); drawText(t, topLeft = Offset((hw - t.size.width) / 2, t0 + (h - t.size.height) / 2)) }
        }
    }
    drawRect(col.header, Offset.Zero, Size(hw, hh))
    drawLine(col.line, Offset(0f, hh), Offset(size.width, hh), 1.5f)
    drawLine(col.line, Offset(hw, 0f), Offset(hw, size.height), 1.5f)
}

private fun DrawScope.drawCellText(
    tm: TextMeasurer, cell: SheetCell, x: Float, y: Float, w: Float, h: Float, right: Float, col: GridColors, fontPx: Float, pad: Float, query: String, merged: Boolean,
) {
    val st = cell.style
    val px = fontPx * ((st?.sizePt ?: 11f) / 11f).coerceIn(0.6f, 3f)
    val hit = query.isNotEmpty() && cell.text.contains(query, ignoreCase = true)
    val style = TextStyle(
        fontSize = (px / density / fontScale).sp,
        color = if (hit) Color.Black else textColor(st?.color, col.dark, col.ink),
        fontWeight = if (st?.bold == true) FontWeight.Bold else null,
        fontStyle = if (st?.italic == true) FontStyle.Italic else null,
        textDecoration = if (st?.underline == true) TextDecoration.Underline else null,
        fontFamily = if (cell.numeric) FontFamily.Default else null,
        background = if (hit) Palette.Highlight else Color.Unspecified,
    )
    val wrap = st?.wrap == true
    val maxW = ((if (wrap || merged) w else right - x) - 2 * pad).toInt().coerceAtLeast(1)
    val layout: TextLayoutResult = tm.measure(
        cell.text, style, overflow = TextOverflow.Clip, softWrap = wrap || merged, maxLines = if (wrap || merged) 50 else 1,
        constraints = Constraints(maxWidth = if (wrap || merged) maxW else Constraints.Infinity),
    )
    val align = st?.align ?: if (cell.numeric) Align.END else Align.START
    val tw = layout.size.width.toFloat()
    // Broj koji ne staje: prikaži od početka ćelije (ne odsecati levo), kao u Google Sheets.
    val fits = tw <= w - 2 * pad
    val tx = when {
        !fits && !wrap && !merged -> x + pad
        align == Align.CENTER -> x + (w - tw) / 2
        align == Align.END -> x + w - pad - tw
        else -> x + pad
    }
    val ty = if (layout.size.height > h) y + 1f else y + (h - layout.size.height) / 2
    clipRect(x + 0.5f, y + 0.5f, if (align == Align.START) right - 0.5f else x + w - 0.5f, y + h - 0.5f) {
        drawText(layout, topLeft = Offset(tx, ty))
    }
}
