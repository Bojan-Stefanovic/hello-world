package com.docview.formats

import com.docview.model.Align
import com.docview.model.Block
import com.docview.model.CellStyle
import com.docview.model.Deck
import com.docview.model.Doc
import com.docview.model.ListMark
import com.docview.model.Merge
import com.docview.model.PageBreak
import com.docview.model.Para
import com.docview.model.Picture
import com.docview.model.Run
import com.docview.model.Shape
import com.docview.model.Sheet
import com.docview.model.SheetCell
import com.docview.model.Slide
import com.docview.model.Table
import com.docview.model.TableCell
import com.docview.model.VAnchor
import com.docview.model.Workbook
import java.util.zip.ZipFile

/** OpenDocument (LibreOffice): tekst (.odt), tabele (.ods), prezentacije (.odp). */
object OdfReader {
    const val MAX_CELLS = 400_000
    private const val MAX_REPEAT = 1000

    /** Svojstva stila (tekst, pasus, ćelija, crtež), sa nasleđivanjem preko parent-style-name. */
    private class St(val parent: String?, val text: XNode?, val para: XNode?, val cell: XNode?, val graphic: XNode?, val outline: Int, val dataStyle: String?, val master: String?)

    private class Ctx(val zip: ZipFile) {
        val styles = HashMap<String, St>()
        val listStyles = HashMap<String, XNode>()
        val pageLayouts = HashMap<String, XNode>()
        val masterPages = HashMap<String, XNode>()
        val numStyles = HashMap<String, XNode>()
        val images = LinkedHashMap<String, ByteArray>()

        fun load(root: XNode?) {
            root ?: return
            for (sec in root.elements()) if (sec.name == "styles" || sec.name == "automatic-styles" || sec.name == "master-styles") for (s in sec.elements()) {
                val name = s.attr("name") ?: continue
                when (s.name) {
                    "style", "default-style" -> styles[if (s.name == "default-style") "#default-${s.attr("family")}" else name] = St(
                        s.attr("parent-style-name"), s.child("text-properties"), s.child("paragraph-properties"),
                        s.child("table-cell-properties"), s.child("graphic-properties"),
                        s.attr("default-outline-level")?.toIntOrNull() ?: 0, s.attr("data-style-name"), s.attr("master-page-name"),
                    )
                    "list-style" -> listStyles[name] = s
                    "page-layout" -> pageLayouts[name] = s
                    "master-page" -> masterPages[name] = s
                    "number-style", "currency-style", "percentage-style", "date-style", "time-style", "boolean-style", "text-style" -> numStyles[name] = s
                }
            }
        }

        /** Vrednost svojstva duž lanca stilova. */
        fun prop(style: String?, pick: (St) -> XNode?, attr: String): String? {
            var cur = style; var depth = 0
            while (cur != null && depth++ < 20) {
                val st = styles[cur] ?: break
                pick(st)?.attr(attr)?.let { return it }
                cur = st.parent
            }
            return null
        }

        fun image(href: String?): String? {
            val p = href?.removePrefix("./") ?: return null
            if (p.startsWith("http")) return null
            if (p !in images) zip.bytes(p)?.let { images[p] = it } ?: return null
            return p
        }
    }

    private fun ctx(zip: ZipFile): Pair<Ctx, XNode> {
        val c = Ctx(zip)
        c.load(zip.xml("styles.xml"))
        val content = zip.xml("content.xml") ?: error("content.xml")
        c.load(content)
        return c to content
    }

    private fun pt(v: String?): Float? {
        v ?: return null
        val n = v.takeWhile { it.isDigit() || it == '.' || it == '-' }.toFloatOrNull() ?: return null
        return when {
            v.endsWith("pt") -> n; v.endsWith("in") -> n * 72f; v.endsWith("cm") -> n * 72f / 2.54f
            v.endsWith("mm") -> n * 72f / 25.4f; v.endsWith("pc") -> n * 12f; v.endsWith("px") -> n * 0.75f
            else -> null
        }
    }

    private fun color(v: String?) = v?.takeIf { it.startsWith("#") }?.let { hexColor(it) }

    // ---------------- tekst ----------------

    private class TCtx(val c: Ctx) {
        val counters = HashMap<String, IntArray>()
    }

    private fun run(text: String, style: String?, c: Ctx, link: String? = null, base: Run? = null): Run {
        fun p(a: String) = c.prop(style, { it.text }, a)
        val weight = p("font-weight"); val fstyle = p("font-style"); val under = p("text-underline-style"); val through = p("text-line-through-style")
        val pos = p("text-position")
        return Run(
            text,
            bold = weight?.let { it == "bold" || (it.toIntOrNull() ?: 400) >= 600 } ?: (base?.bold ?: false),
            italic = fstyle?.let { it == "italic" || it == "oblique" } ?: (base?.italic ?: false),
            underline = under?.let { it != "none" } ?: (base?.underline ?: false) || link != null,
            strike = through?.let { it != "none" } ?: (base?.strike ?: false),
            color = color(p("color")) ?: if (link != null) 0xFF1A5FB4.toInt() else base?.color,
            sizePt = pt(p("font-size")) ?: base?.sizePt,
            link = link ?: base?.link,
            code = (p("font-name") ?: p("font-family"))?.let { f -> listOf("mono", "courier", "consol").any { f.lowercase().contains(it) } } ?: (base?.code ?: false),
            highlight = color(p("background-color")) ?: base?.highlight,
            baseline = pos?.let { if (it.startsWith("super") || it.startsWith("33%")) 1 else if (it.startsWith("sub") || it.startsWith("-")) -1 else 0 } ?: (base?.baseline ?: 0),
        )
    }

    /** Sadržaj pasusa (span, a, s, tab, line-break …) u niz Run-ova. */
    private fun inline(n: XNode, style: String?, c: Ctx, out: MutableList<Run>, link: String? = null, frames: MutableList<Block>? = null) {
        val base = run("", style, c, link)
        for (k in n.children) when (k.name) {
            XNode.TEXT -> if (k.value.isNotEmpty()) out += base.copy(text = k.value.replace('\n', ' '))
            "span" -> inline(k, k.attr("style-name") ?: style, c, out, link, frames)
            "a" -> inline(k, k.attr("style-name") ?: style, c, out, k.attr("xlink:href"), frames)
            "s" -> out += base.copy(text = " ".repeat((k.attr("c")?.toIntOrNull() ?: 1).coerceIn(1, 100)))
            "tab" -> out += base.copy(text = "\t")
            "line-break" -> out += base.copy(text = "\n")
            "frame" -> frames?.let { frame(k, c, it) }
            "note" -> {}  // fusnote se ne prikazuju u tekstu
            "soft-page-break", "bookmark", "bookmark-start", "bookmark-end", "annotation", "annotation-end", "sequence-decls" -> {}
            else -> inline(k, style, c, out, link, frames)
        }
    }

    private fun frame(f: XNode, c: Ctx, out: MutableList<Block>) {
        f.child("image")?.let { im ->
            c.image(im.attr("xlink:href"))?.let { out += Picture(it, pt(f.attr("width")), pt(f.attr("height"))) }
            return
        }
        f.child("text-box")?.let { out += textBlocks(it, TCtx(c)) }
    }

    private fun para(p: XNode, c: Ctx, heading: Int, list: ListMark?, out: MutableList<Block>) {
        val style = p.attr("style-name")
        val runs = ArrayList<Run>(); val frames = ArrayList<Block>()
        inline(p, style, c, runs, frames = frames)
        val brk = c.prop(style, { it.para }, "break-before") == "page"
        if (brk && out.isNotEmpty()) out += PageBreak
        val align = when (c.prop(style, { it.para }, "text-align")) { "center" -> Align.CENTER; "end", "right" -> Align.END; "justify" -> Align.JUSTIFY; else -> Align.START }
        val h = if (heading != 0) heading else if (isTitle(style, c)) 7 else 0
        out += Para(merge(runs), heading = h, align = align, list = list, indentPt = pt(c.prop(style, { it.para }, "margin-left")) ?: 0f)
        out += frames
        if (c.prop(style, { it.para }, "break-after") == "page") out += PageBreak
    }

    private fun merge(runs: List<Run>): List<Run> {
        val out = ArrayList<Run>()
        for (r in runs) { val l = out.lastOrNull(); if (l != null && l.copy(text = "") == r.copy(text = "")) out[out.size - 1] = l.copy(text = l.text + r.text) else out += r }
        return out
    }

    private fun textBlocks(parent: XNode, t: TCtx, listStyle: String? = null, level: Int = 0, out: MutableList<Block> = ArrayList()): List<Block> {
        for (n in parent.elements()) when (n.name) {
            "p" -> para(n, t.c, 0, null, out)
            "h" -> para(n, t.c, (n.attr("outline-level")?.toIntOrNull() ?: 1).coerceIn(1, 6), null, out)
            "list" -> list(n, t, n.attr("style-name") ?: listStyle, level, out)
            "table" -> out += table(n, t)
            "section", "index-body", "table-of-content", "alphabetical-index", "illustration-index", "bibliography" -> textBlocks(n, t, listStyle, level, out)
            "frame" -> frame(n, t.c, out)
            "soft-page-break" -> {}
        }
        return out
    }

    private fun list(l: XNode, t: TCtx, styleName: String?, level: Int, out: MutableList<Block>) {
        val ls = styleName?.let { t.c.listStyles[it] }
        val lvl = ls?.elements()?.firstOrNull { it.attr("level")?.toIntOrNull() == level + 1 }
        val numbered = lvl?.name == "list-level-style-number"
        val counters = t.counters.getOrPut(styleName ?: "") { IntArray(10) }
        if (l.attr("continue-numbering") != "true" && l.attr("continue-list") == null && level == 0) counters.fill(0)
        for (item in l.kids("list-item") + l.kids("list-header")) {
            item.attr("start-value")?.toIntOrNull()?.let { counters[level.coerceAtMost(9)] = it - 1 }
            var first = true
            for (n in item.elements()) when (n.name) {
                "p", "h" -> {
                    val mark = if (!first || item.name == "list-header") null else if (numbered) {
                        val i = level.coerceAtMost(9); counters[i]++; for (j in i + 1 until 10) counters[j] = 0
                        val fmt = lvl?.attr("num-format") ?: "1"
                        val num = when (fmt) { "a" -> DocxReader.formatNumber(counters[i], "lowerLetter"); "A" -> DocxReader.formatNumber(counters[i], "upperLetter")
                            "i" -> DocxReader.roman(counters[i]).lowercase(); "I" -> DocxReader.roman(counters[i]); "" -> ""; else -> counters[i].toString() }
                        ListMark(level, (lvl?.attr("num-prefix") ?: "") + num + (lvl?.attr("num-suffix") ?: "."))
                    } else ListMark(level, lvl?.attr("bullet-char")?.let(::bullet) ?: listOf("•", "◦", "▪")[level % 3])
                    para(n, t.c, if (n.name == "h") (n.attr("outline-level")?.toIntOrNull() ?: 1).coerceIn(1, 6) else 0, mark, out)
                    first = false
                }
                "list" -> list(n, t, n.attr("style-name") ?: styleName, level + 1, out)
                else -> textBlocks(XNode("#", emptyMap()).also { it.children += n }, t, styleName, level, out)
            }
        }
    }

    private fun isTitle(style: String?, c: Ctx): Boolean {
        var cur = style; var d = 0
        while (cur != null && d++ < 20) { if (cur == "Title") return true; cur = c.styles[cur]?.parent }
        return false
    }

    private fun bullet(c: String) = when (c.firstOrNull()?.code ?: 0) {
        0, 0xF0B7, 0xF06C -> "•"; 0xF0A7, 0xF06E -> "▪"; 0xF0FC -> "✓"; 0xF0D8 -> "➢"; 0xF02D -> "–"
        in 0xE000..0xF8FF -> "•"
        else -> c
    }

    private fun table(tn: XNode, t: TCtx): Table {
        val rows = ArrayList<List<TableCell>>()
        fun rowsOf(n: XNode, header: Boolean) {
            for (r in n.elements()) when (r.name) {
                "table-row" -> {
                    val cells = ArrayList<TableCell>()
                    for (c in r.elements()) when (c.name) {
                        "table-cell" -> cells += TableCell(textBlocks(c, t), c.attr("number-columns-spanned")?.toIntOrNull() ?: 1,
                            color(t.c.prop(c.attr("style-name"), { it.cell }, "background-color")), header)
                        "covered-table-cell" -> {}
                    }
                    repeat((r.attr("number-rows-repeated")?.toIntOrNull() ?: 1).coerceIn(1, 50)) { rows += cells }
                }
                "table-header-rows" -> rowsOf(r, true)
                "table-rows", "table-row-group" -> rowsOf(r, header)
            }
        }
        rowsOf(tn, false)
        return Table(rows)
    }

    fun readText(zip: ZipFile): Doc {
        val (c, content) = ctx(zip)
        val text = content.path("body", "text") ?: error("body/text")
        return Doc(textBlocks(text, TCtx(c)), c.images)
    }

    // ---------------- tabele ----------------

    fun readSheets(zip: ZipFile): Workbook {
        val (c, content) = ctx(zip)
        val ss = content.path("body", "spreadsheet") ?: error("body/spreadsheet")
        var budget = MAX_CELLS
        val sheets = ss.kids("table").filter { t ->
            t.attr("style-name")?.let { c.zipStyleProp(it, "table-properties", "display") } != "false"
        }.map { t -> sheet(t, c, budget).also { s -> budget -= s.rows.values.sumOf { it.size } } }
        return Workbook(sheets)
    }

    private fun sheet(t: XNode, c: Ctx, budget: Int): Sheet {
        val rows = HashMap<Int, HashMap<Int, SheetCell>>()
        val widths = HashMap<Int, Float>(); val heights = HashMap<Int, Float>(); val merges = ArrayList<Merge>()
        var count = 0; var truncated = false
        var col = 0
        // Stilovi kolona (podrazumevani stil ćelija i širina).
        val colStyles = HashMap<Int, String>()
        fun cols(n: XNode) {
            for (k in n.elements()) when (k.name) {
                "table-column" -> {
                    val rep = (k.attr("number-columns-repeated")?.toIntOrNull() ?: 1).coerceIn(1, MAX_REPEAT)
                    val w = widthOf(k.attr("style-name"), c)
                    for (i in 0 until rep) {
                        if (col + i > 1024) break
                        w?.let { widths[col + i] = it }
                        k.attr("default-cell-style-name")?.let { colStyles[col + i] = it }
                    }
                    col += rep
                }
                "table-columns", "table-header-columns", "table-column-group" -> cols(k)
            }
        }
        cols(t)

        var row = 0
        fun rowsOf(n: XNode) {
            for (r in n.elements()) when (r.name) {
                "table-row" -> {
                    val rep = (r.attr("number-rows-repeated")?.toIntOrNull() ?: 1)
                    val cells = r.elements().filter { it.name == "table-cell" || it.name == "covered-table-cell" }
                    val empty = cells.all { it.elements().isEmpty() && it.attr("value-type") == null }
                    if (empty) { row += rep; continue }
                    heightOf(r.attr("style-name"), c)?.let { h -> heights[row] = h }
                    for (ri in 0 until rep.coerceAtMost(MAX_REPEAT)) {
                        var cc = 0
                        for (cell in cells) {
                            val crep = (cell.attr("number-columns-repeated")?.toIntOrNull() ?: 1)
                            if (cell.name == "table-cell") {
                                val rs = cell.attr("number-rows-spanned")?.toIntOrNull() ?: 1; val cs = cell.attr("number-columns-spanned")?.toIntOrNull() ?: 1
                                if (ri == 0 && (rs > 1 || cs > 1)) merges += Merge(row, cc, row + rs - 1, cc + cs - 1)
                                val sc = cellOf(cell, colStyles[cc], c)
                                if (sc != null) for (k in 0 until crep.coerceAtMost(MAX_REPEAT)) {
                                    if (count >= budget) { truncated = true; break }
                                    rows.getOrPut(row) { HashMap() }[cc + k] = sc; count++
                                }
                            }
                            cc += crep
                        }
                        row++
                    }
                    if (rep > MAX_REPEAT) row += rep - MAX_REPEAT
                }
                "table-header-rows", "table-rows", "table-row-group" -> rowsOf(r)
            }
        }
        rowsOf(t)
        return Sheet(t.attr("name") ?: "Sheet", rows, widths, heights, merges, truncated)
    }

    /** Širina kolone u "znakovima" (kao Excel: 1 znak ≈ 7 px ≈ 5.25 pt). */
    private fun widthOf(style: String?, c: Ctx): Float? {
        val s = style ?: return null
        return pt(c.zipStyleProp(s, "table-column-properties", "column-width"))?.div(5.25f)
    }
    private fun heightOf(style: String?, c: Ctx): Float? =
        style?.let { s -> if (c.zipStyleProp(s, "table-row-properties", "use-optimal-row-height") == "true") null else pt(c.zipStyleProp(s, "table-row-properties", "row-height")) }

    /** Svojstva kolona i redova nisu u St (retko trebaju), pa se čuvaju posebno. */
    private val rawStyles = java.util.WeakHashMap<Ctx, HashMap<String, XNode>>()
    private fun Ctx.zipStyleProp(style: String, propNode: String, attr: String): String? {
        val map = rawStyles.getOrPut(this) {
            val m = HashMap<String, XNode>()
            for (f in listOf("content.xml", "styles.xml")) zip.xml(f)?.let { root ->
                for (sec in root.elements()) if (sec.name == "automatic-styles" || sec.name == "styles") for (s in sec.kids("style")) s.attr("name")?.let { m.putIfAbsent(it, s) }
            }
            m
        }
        return map[style]?.child(propNode)?.attr(attr)
    }

    private fun cellOf(cell: XNode, colStyle: String?, c: Ctx): SheetCell? {
        val styleName = cell.attr("style-name") ?: colStyle
        val type = cell.attr("value-type")
        val text = cell.kids("p").joinToString("\n") { p -> val r = ArrayList<Run>(); inline(p, null, c, r); r.joinToString("") { it.text } }
        val style = cellStyle(styleName, c)
        if (text.isEmpty() && type == null) return style?.fill?.let { SheetCell("", false, style) }
        val numeric = type == "float" || type == "percentage" || type == "currency" || type == "date" || type == "time"
        return SheetCell(text, numeric, style)
    }

    private fun cellStyle(name: String?, c: Ctx): CellStyle? {
        name ?: return null
        fun tp(a: String) = c.prop(name, { it.text }, a)
        val st = CellStyle(
            bold = tp("font-weight")?.let { it == "bold" || (it.toIntOrNull() ?: 400) >= 600 } == true,
            italic = tp("font-style") == "italic",
            underline = tp("text-underline-style")?.let { it != "none" } == true,
            color = color(tp("color"))?.takeIf { it != 0xFF000000.toInt() },
            fill = color(c.prop(name, { it.cell }, "background-color")),
            align = when (c.prop(name, { it.para }, "text-align")) { "center" -> Align.CENTER; "end", "right" -> Align.END; "start", "left" -> Align.START; "justify" -> Align.JUSTIFY; else -> null },
            sizePt = pt(tp("font-size"))?.takeIf { it != 10f },
            wrap = c.prop(name, { it.cell }, "wrap-option") == "wrap",
        )
        return st.takeIf { it != CellStyle() }
    }

    // ---------------- prezentacije ----------------

    fun readSlides(zip: ZipFile): Deck {
        val (c, content) = ctx(zip)
        val pres = content.path("body", "presentation") ?: error("body/presentation")
        val pages = pres.kids("page")
        val master = c.masterPages[pages.firstOrNull()?.attr("master-page-name")] ?: c.masterPages.values.firstOrNull()
        val layout = c.pageLayouts[master?.attr("page-layout-name")]?.child("page-layout-properties")
        val wPt = pt(layout?.attr("page-width")) ?: 720f
        val hPt = pt(layout?.attr("page-height")) ?: 405f
        val slides = pages.map { pg -> runCatching { page(pg, c, wPt, hPt) }.getOrElse { Slide(emptyList()) } }
        return Deck(wPt, hPt, slides, c.images)
    }

    private fun page(pg: XNode, c: Ctx, w: Float, h: Float): Slide {
        val out = ArrayList<Shape>()
        val master = c.masterPages[pg.attr("master-page-name")]
        fun bg(style: String?) = color(c.zipDrawingProp(style, "fill-color")?.takeIf { c.zipDrawingProp(style, "fill") == "solid" })
        val background = bg(pg.attr("style-name")) ?: bg(master?.attr("style-name"))
        master?.let { m -> for (n in m.elements()) if (n.attr("class") == null && n.attr("presentation:class") == null) drawShape(n, c, w, h, out, decor = true) }
        for (n in pg.elements()) drawShape(n, c, w, h, out, decor = false)
        val notes = pg.child("notes")?.elements()?.filter { it.name == "frame" && it.attr("class") == "notes" }?.joinToString("\n") { it.text() }?.trim() ?: ""
        return Slide(out, background ?: 0xFFFFFFFF.toInt(), notes)
    }

    private fun Ctx.zipDrawingProp(style: String?, attr: String): String? {
        style ?: return null
        val map = rawStyles.getOrPut(this) {
            val m = HashMap<String, XNode>()
            for (f in listOf("content.xml", "styles.xml")) zip.xml(f)?.let { root ->
                for (sec in root.elements()) if (sec.name == "automatic-styles" || sec.name == "styles") for (s in sec.kids("style")) s.attr("name")?.let { m.putIfAbsent(it, s) }
            }
            m
        }
        var cur: String? = style; var d = 0
        while (cur != null && d++ < 20) {
            val s = map[cur] ?: break
            (s.child("drawing-page-properties") ?: s.child("graphic-properties"))?.attr(attr)?.let { return it }
            cur = s.attr("parent-style-name")
        }
        return null
    }

    private fun drawShape(n: XNode, c: Ctx, w: Float, h: Float, out: MutableList<Shape>, decor: Boolean) {
        val x = pt(n.attr("x")) ?: 0f; val y = pt(n.attr("y")) ?: 0f
        val sw = pt(n.attr("width")) ?: 0f; val sh = pt(n.attr("height")) ?: 0f
        val style = n.attr("style-name")
        val fill = c.zipDrawingProp(style, "fill").let { f -> if (f == "solid") color(c.zipDrawingProp(style, "fill-color")) else null }
        val line = c.zipDrawingProp(style, "stroke").let { s -> if (s != null && s != "none") color(c.zipDrawingProp(style, "stroke-color")) ?: 0xFF3465A4.toInt() else null }
        val anchor = when (c.zipDrawingProp(style, "textarea-vertical-align")) { "middle" -> VAnchor.CENTER; "bottom" -> VAnchor.BOTTOM; else -> VAnchor.TOP }
        fun paras(container: XNode?): List<Para> {
            val blocks = container?.let { textBlocks(it, TCtx(c)) }.orEmpty()
            return blocks.filterIsInstance<Para>()
        }
        when (n.name) {
            "frame" -> {
                val cls = n.attr("class")
                if (decor && cls != null) return
                val img = n.child("image")?.attr("xlink:href")?.let { c.image(it) }
                val tbl = n.child("table")?.let { table(it, TCtx(c)) }
                val tb = n.child("text-box")
                val text = paras(tb)
                if (img == null && tbl == null && text.none { it.plain().isNotBlank() } && fill == null) return
                val defSize = if (cls == "title") 40f else 24f
                out += Shape(x / w, y / h, sw / w, sh / h, fill = fill, line = null,
                    text = text.map { p -> p.copy(runs = p.runs.map { r -> if (r.sizePt == null) r.copy(sizePt = defSize) else r }) },
                    anchor = if (cls == "title") VAnchor.CENTER else anchor, image = img, table = tbl)
            }
            "rect", "ellipse", "custom-shape", "circle" -> {
                val geo = n.child("enhanced-geometry")?.attr("type")
                val text = paras(n)
                out += Shape(x / w, y / h, sw / w, sh / h, fill = fill ?: if (c.zipDrawingProp(style, "fill") == null) 0xFF729FCF.toInt() else null, line = line,
                    ellipse = n.name == "ellipse" || n.name == "circle" || geo == "ellipse",
                    text = text.map { p -> p.copy(runs = p.runs.map { r -> if (r.sizePt == null) r.copy(sizePt = 18f) else r }) },
                    anchor = if (c.zipDrawingProp(style, "textarea-vertical-align") == null) VAnchor.CENTER else anchor)
            }
            "line" -> {
                val x1 = pt(n.attr("x1")) ?: 0f; val y1 = pt(n.attr("y1")) ?: 0f; val x2 = pt(n.attr("x2")) ?: 0f; val y2 = pt(n.attr("y2")) ?: 0f
                out += Shape(minOf(x1, x2) / w, minOf(y1, y2) / h, kotlin.math.abs(x2 - x1) / w, kotlin.math.abs(y2 - y1) / h, line = line ?: 0xFF000000.toInt())
            }
            "g" -> for (k in n.elements()) drawShape(k, c, w, h, out, decor)
        }
    }
}
