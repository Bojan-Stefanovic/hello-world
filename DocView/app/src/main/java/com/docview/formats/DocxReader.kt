package com.docview.formats

import com.docview.model.Align
import com.docview.model.Block
import com.docview.model.Doc
import com.docview.model.ListMark
import com.docview.model.PageBreak
import com.docview.model.Para
import com.docview.model.Picture
import com.docview.model.Run
import com.docview.model.Table
import com.docview.model.TableCell
import java.util.zip.ZipFile

/** Word 2007+ (.docx, .docm, .dotx): pasusi, naslovi, liste, tabele, slike, linkovi, okviri sa tekstom. */
object DocxReader {
    const val EMU_PER_PT = 12700f

    private class Style(val name: String, val basedOn: String?, val outline: Int?, val bold: Boolean?, val italic: Boolean?,
                        val sizePt: Float?, val color: Int?, val numId: String?, val ilvl: Int?)

    private class Level(val fmt: String, val text: String, val start: Int)

    private class Ctx(
        val zip: ZipFile, val part: String,
        val rels: Map<String, Pair<String, String>>,
        val styles: Map<String, Style>,
        val nums: Map<String, Map<Int, Level>>,
        val images: MutableMap<String, ByteArray>,
    ) {
        val counters = HashMap<String, IntArray>()
    }

    fun read(zip: ZipFile): Doc {
        val part = mainPart(zip)
        val root = zip.xml(part) ?: error("document.xml")
        val ctx = Ctx(zip, part, zip.rels(part), styles(zip.xml("word/styles.xml")), numbering(zip.xml("word/numbering.xml")), LinkedHashMap())
        val body = root.child("body") ?: root
        return Doc(blocks(body, ctx), ctx.images)
    }

    private fun mainPart(zip: ZipFile): String {
        val types = zip.xml("[Content_Types].xml")
        val o = types?.kids("Override")?.firstOrNull { it.attr("ContentType")?.contains("wordprocessingml.document.main") == true
                || it.attr("ContentType")?.contains("wordprocessingml.template.main") == true
                || it.attr("ContentType")?.contains("document.macroEnabled.main") == true }
        return o?.attr("PartName")?.removePrefix("/") ?: "word/document.xml"
    }

    private fun on(n: XNode?): Boolean? = n?.let { val v = it.attr("val"); v == null || (v != "0" && v != "false" && v != "off" && v != "none") }

    private fun styles(root: XNode?): Map<String, Style> {
        root ?: return emptyMap()
        return root.kids("style").associate { s ->
            val ppr = s.child("pPr"); val rpr = s.child("rPr")
            (s.attr("styleId") ?: "") to Style(
                name = s.child("name")?.attr("val")?.lowercase() ?: "",
                basedOn = s.child("basedOn")?.attr("val"),
                outline = ppr?.child("outlineLvl")?.attr("val")?.toIntOrNull(),
                bold = on(rpr?.child("b")), italic = on(rpr?.child("i")),
                sizePt = rpr?.child("sz")?.attr("val")?.toFloatOrNull()?.div(2f),
                color = rpr?.child("color")?.attr("val")?.takeIf { it != "auto" }?.let(::hexColor),
                numId = ppr?.child("numPr")?.child("numId")?.attr("val"),
                ilvl = ppr?.child("numPr")?.child("ilvl")?.attr("val")?.toIntOrNull(),
            )
        }
    }

    private fun numbering(root: XNode?): Map<String, Map<Int, Level>> {
        root ?: return emptyMap()
        val abs = root.kids("abstractNum").associate { a ->
            (a.attr("abstractNumId") ?: "") to a.kids("lvl").associate { l ->
                (l.attr("ilvl")?.toIntOrNull() ?: 0) to Level(
                    l.child("numFmt")?.attr("val") ?: "decimal",
                    l.child("lvlText")?.attr("val") ?: "%1.",
                    l.child("start")?.attr("val")?.toIntOrNull() ?: 1,
                )
            }
        }
        return root.kids("num").associate { n ->
            val base = abs[n.child("abstractNumId")?.attr("val")] ?: emptyMap()
            val over = n.kids("lvlOverride").associate { o ->
                (o.attr("ilvl")?.toIntOrNull() ?: 0) to o.child("startOverride")?.attr("val")?.toIntOrNull()
            }
            (n.attr("numId") ?: "") to base.mapValues { (lvl, l) -> over[lvl]?.let { Level(l.fmt, l.text, it) } ?: l }
        }
    }

    /** Naslov iz stila (prati "basedOn" lanac): 1..6, 7 = Title, 0 = nije naslov. */
    private fun headingOf(id: String?, ctx: Ctx, depth: Int = 0): Int {
        if (id == null || depth > 8) return 0
        val s = ctx.styles[id] ?: return 0
        val n = s.name
        Regex("^heading (\\d)").find(n)?.let { return it.groupValues[1].toInt().coerceIn(1, 6) }
        if (n == "title") return 7
        if (n == "subtitle") return 2
        s.outline?.let { if (it in 0..5) return it + 1 }
        return headingOf(s.basedOn, ctx, depth + 1)
    }

    private fun styleNum(id: String?, ctx: Ctx, depth: Int = 0): Pair<String, Int>? {
        if (id == null || depth > 8) return null
        val s = ctx.styles[id] ?: return null
        if (s.numId != null) return s.numId to (s.ilvl ?: 0)
        return styleNum(s.basedOn, ctx, depth + 1)
    }

    private fun blocks(parent: XNode, ctx: Ctx): List<Block> {
        val out = ArrayList<Block>()
        for (el in parent.elements()) when (el.name) {
            "p" -> paragraph(el, ctx, out)
            "tbl" -> out += table(el, ctx)
            "sdt" -> el.child("sdtContent")?.let { out += blocks(it, ctx) }
            "customXml", "ins", "smartTag" -> out += blocks(el, ctx)
        }
        return out
    }

    private fun table(t: XNode, ctx: Ctx): Table {
        val rows = t.kids("tr").map { tr ->
            val header = tr.child("trPr")?.child("tblHeader") != null
            tr.kids("tc").map { tc ->
                val pr = tc.child("tcPr")
                val cont = pr?.child("vMerge")?.let { it.attr("val") == null || it.attr("val") == "continue" } == true
                TableCell(
                    blocks = if (cont) emptyList() else blocks(tc, ctx),
                    colSpan = pr?.child("gridSpan")?.attr("val")?.toIntOrNull() ?: 1,
                    fill = pr?.child("shd")?.attr("fill")?.takeIf { it != "auto" }?.let(::hexColor),
                    header = header,
                )
            }
        }
        return Table(rows)
    }

    private fun paragraph(p: XNode, ctx: Ctx, out: MutableList<Block>) {
        val ppr = p.child("pPr")
        val styleId = ppr?.child("pStyle")?.attr("val")
        val style = ctx.styles[styleId]
        if (on(ppr?.child("pageBreakBefore")) == true) out += PageBreak
        var heading = headingOf(styleId, ctx)
        ppr?.child("outlineLvl")?.attr("val")?.toIntOrNull()?.let { if (it in 0..5 && heading == 0) heading = it + 1 }
        val align = when (ppr?.child("jc")?.attr("val")) {
            "center" -> Align.CENTER
            "right", "end" -> Align.END
            "both", "distribute" -> Align.JUSTIFY
            else -> Align.START
        }
        val np = ppr?.child("numPr")
        val num = np?.child("numId")?.attr("val")?.let { it to (np.child("ilvl")?.attr("val")?.toIntOrNull() ?: 0) } ?: styleNum(styleId, ctx)
        val list = num?.takeIf { it.first != "0" }?.let { (id, lvl) -> mark(id, lvl, ctx) }
        val indent = ppr?.child("ind")?.let { (it.attr("left") ?: it.attr("start"))?.toFloatOrNull() }?.div(20f) ?: 0f

        val runs = ArrayList<Run>()
        val after = ArrayList<Block>()
        var breakAfter = false
        fun flush(first: Boolean) {
            if (runs.isNotEmpty() || first) out += Para(ArrayList(runs), heading, align, list, indentPt = if (list != null) 0f else indent)
            runs.clear()
        }
        var flushed = false
        fun picture(b: Block) { if (runs.isNotEmpty()) { flush(!flushed); flushed = true }; out += b }

        fun walk(node: XNode, link: String?) {
            for (c in node.elements()) when (c.name) {
                "r" -> run(c, style, link, ctx, runs, ::picture, after) { breakAfter = true }
                "hyperlink" -> {
                    val target = c.attr("r:id")?.let { ctx.rels[it]?.first } ?: c.attr("anchor")?.let { "#$it" }
                    walk(c, target)
                }
                "ins", "smartTag", "customXml", "fldSimple", "bdo", "dir" -> walk(c, link)
                "sdt" -> c.child("sdtContent")?.let { walk(it, link) }
            }
        }
        walk(p, null)
        if (runs.isNotEmpty() || !flushed) flush(true)
        out += after
        if (breakAfter) out += PageBreak
    }

    private fun run(r: XNode, pStyle: Style?, link: String?, ctx: Ctx, runs: MutableList<Run>,
                    picture: (Block) -> Unit, after: MutableList<Block>, pageBreak: () -> Unit) {
        val rpr = r.child("rPr")
        val cs = ctx.styles[rpr?.child("rStyle")?.attr("val")]
        val base = Run(
            text = "",
            bold = on(rpr?.child("b")) ?: cs?.bold ?: false,
            italic = on(rpr?.child("i")) ?: cs?.italic ?: false,
            underline = on(rpr?.child("u")) ?: (link != null),
            strike = on(rpr?.child("strike")) ?: on(rpr?.child("dstrike")) ?: false,
            color = rpr?.child("color")?.attr("val")?.takeIf { it != "auto" }?.let(::hexColor) ?: cs?.color
                ?: (if (link != null) 0xFF1A5FB4.toInt() else null),
            sizePt = rpr?.child("sz")?.attr("val")?.toFloatOrNull()?.div(2f) ?: cs?.sizePt,
            link = link,
            highlight = rpr?.child("highlight")?.attr("val")?.let(::highlight)
                ?: rpr?.child("shd")?.attr("fill")?.takeIf { it != "auto" }?.let(::hexColor),
            baseline = when (rpr?.child("vertAlign")?.attr("val")) { "superscript" -> 1; "subscript" -> -1; else -> 0 },
        )
        val sb = StringBuilder()
        fun emit() { if (sb.isNotEmpty()) { runs += base.copy(text = sb.toString()); sb.clear() } }
        for (c in r.elements()) when (c.name) {
            "t", "delText" -> if (c.name == "t") sb.append(c.text())
            "tab", "ptab" -> sb.append('\t')
            "br" -> if (c.attr("type") == "page") pageBreak() else sb.append('\n')
            "cr" -> sb.append('\n')
            "noBreakHyphen" -> sb.append('‑')
            "softHyphen" -> {}
            "sym" -> c.attr("char")?.toIntOrNull(16)?.let { sb.appendCodePoint(if (it in 0xF000..0xF0FF) 0x2022 else it) }
            "drawing", "pict", "object" -> {
                emit()
                for (b in drawing(c, ctx)) picture(b)
                // tekst iz okvira (text box) ide posle pasusa
                c.find("txbxContent").forEach { after += blocks(it, ctx) }
            }
        }
        emit()
    }

    private fun drawing(d: XNode, ctx: Ctx): List<Block> {
        val out = ArrayList<Block>()
        val ext = d.find("extent").firstOrNull()
        val w = ext?.attr("cx")?.toFloatOrNull()?.div(EMU_PER_PT)
        val h = ext?.attr("cy")?.toFloatOrNull()?.div(EMU_PER_PT)
        val ids = d.find("blip").mapNotNull { it.attr("r:embed") ?: it.attr("r:link") } +
            d.find("imagedata").mapNotNull { it.attr("r:id") }
        for (id in ids.distinct()) {
            val path = ctx.rels[id]?.first ?: continue
            val bytes = ctx.zip.bytes(path) ?: continue
            ctx.images[path] = bytes
            out += Picture(path, w, h)
        }
        return out
    }

    private fun mark(numId: String, lvl: Int, ctx: Ctx): ListMark? {
        val levels = ctx.nums[numId] ?: return ListMark(lvl, "•")
        val l = levels[lvl] ?: return ListMark(lvl, "•")
        if (l.fmt == "bullet") return ListMark(lvl, bullet(lvl, l.text))
        if (l.fmt == "none") return ListMark(lvl, "")
        val cnt = ctx.counters.getOrPut(numId) { IntArray(10) { levels[it]?.start?.minus(1) ?: 0 } }
        cnt[lvl] += 1
        for (d in lvl + 1 until 10) cnt[d] = (levels[d]?.start ?: 1) - 1
        val text = Regex("%(\\d)").replace(l.text) { m ->
            val i = m.groupValues[1].toInt() - 1
            val lv = levels[i] ?: l
            formatNumber(maxOf(cnt.getOrElse(i) { 1 }, lv.start), if (i == lvl) l.fmt else lv.fmt)
        }
        return ListMark(lvl, text)
    }

    private fun bullet(lvl: Int, text: String): String {
        val c = text.firstOrNull()
        return when {
            c == null || c.code in 0xF000..0xF0FF -> when (lvl % 3) { 0 -> "•"; 1 -> "◦"; else -> "▪" }
            c == 'o' -> "◦"
            else -> c.toString()
        }
    }

    fun formatNumber(n: Int, fmt: String): String = when (fmt) {
        "lowerLetter" -> letters(n).lowercase()
        "upperLetter" -> letters(n)
        "lowerRoman" -> roman(n).lowercase()
        "upperRoman" -> roman(n)
        "decimalZero" -> if (n < 10) "0$n" else "$n"
        else -> n.toString()
    }

    private fun letters(n: Int): String { var x = n; val sb = StringBuilder(); while (x > 0) { x--; sb.insert(0, 'A' + x % 26); x /= 26 }; return sb.toString() }

    fun roman(n: Int): String {
        if (n <= 0 || n >= 4000) return n.toString()
        val v = intArrayOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
        val s = arrayOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
        var x = n; val sb = StringBuilder()
        for (i in v.indices) while (x >= v[i]) { sb.append(s[i]); x -= v[i] }
        return sb.toString()
    }

    private fun highlight(name: String): Int? = when (name) {
        "yellow" -> 0xFFFFFF00; "green" -> 0xFF00FF00; "cyan" -> 0xFF00FFFF; "magenta" -> 0xFFFF00FF
        "blue" -> 0xFF0000FF; "red" -> 0xFFFF0000; "darkBlue" -> 0xFF000080; "darkCyan" -> 0xFF008080
        "darkGreen" -> 0xFF008000; "darkMagenta" -> 0xFF800080; "darkRed" -> 0xFF800000; "darkYellow" -> 0xFF808000
        "darkGray" -> 0xFF808080; "lightGray" -> 0xFFC0C0C0; "black" -> 0xFF000000; "white" -> 0xFFFFFFFF
        else -> null
    }?.toInt()
}
