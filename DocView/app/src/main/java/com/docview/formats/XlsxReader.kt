package com.docview.formats

import com.docview.model.Align
import com.docview.model.CellStyle
import com.docview.model.Merge
import com.docview.model.Sheet
import com.docview.model.SheetCell
import com.docview.model.Workbook
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.util.zip.ZipFile

/** Excel 2007+ (.xlsx, .xlsm, .xltx). Listovi se čitaju "u toku" (SAX), pa i velike tabele staju u memoriju. */
object XlsxReader {
    const val MAX_CELLS = 400_000

    private class Xf(val numFmt: String, val style: CellStyle?)

    fun read(zip: ZipFile): Workbook {
        val wbPath = "xl/workbook.xml"
        val wb = zip.xml(wbPath) ?: error("workbook.xml")
        val rels = zip.rels(wbPath)
        val date1904 = wb.child("workbookPr")?.attr("date1904").let { it == "1" || it == "true" }
        val theme = themeColors(zip.xml("xl/theme/theme1.xml"))
        val strings = sharedStrings(zip)
        val xfs = styles(zip.xml("xl/styles.xml"), theme)
        var budget = MAX_CELLS
        val sheets = wb.child("sheets")?.kids("sheet").orEmpty()
            .filter { it.attr("state") != "hidden" && it.attr("state") != "veryHidden" }
            .mapNotNull { s ->
                val path = rels[s.attr("r:id")]?.first ?: return@mapNotNull null
                val sheet = sheet(zip, path, s.attr("name") ?: "Sheet", strings, xfs, date1904, budget)
                budget -= sheet.rows.values.sumOf { it.size }
                sheet
            }
        return Workbook(sheets)
    }

    fun themeColors(theme: XNode?): List<Int> {
        val scheme = theme?.find("clrScheme")?.firstOrNull() ?: return emptyList()
        return scheme.elements().map { c ->
            val e = c.elements().firstOrNull()
            hexColor(e?.attr("val")?.takeIf { e.name == "srgbClr" } ?: e?.attr("lastClr")) ?: 0xFF000000.toInt()
        }
    }

    /** Excel indeks teme: 0 lt1, 1 dk1, 2 lt2, 3 dk2, 4+ akcenti (u fajlu je redosled dk1, lt1, dk2, lt2, ...). */
    private fun themeColor(theme: List<Int>, idx: Int): Int? {
        val i = when (idx) { 0 -> 1; 1 -> 0; 2 -> 3; 3 -> 2; else -> idx }
        return theme.getOrNull(i)
    }

    private fun color(n: XNode?, theme: List<Int>): Int? {
        n ?: return null
        val base = hexColor(n.attr("rgb"))
            ?: n.attr("theme")?.toIntOrNull()?.let { themeColor(theme, it) }
            ?: n.attr("indexed")?.toIntOrNull()?.let { if (it == 64) null else NumFmt.indexed(it) }
            ?: return null
        return tint(base, n.attr("tint")?.toDoubleOrNull() ?: 0.0)
    }

    private fun sharedStrings(zip: ZipFile): List<String> {
        val out = ArrayList<String>()
        Xml.sax(zip, "xl/sharedStrings.xml", object : DefaultHandler() {
            val sb = StringBuilder(); var inT = false; var inPh = false
            override fun startElement(uri: String?, local: String, q: String, a: Attributes) {
                when (local) { "si" -> sb.clear(); "t" -> inT = !inPh; "rPh" -> inPh = true }
            }
            override fun endElement(uri: String?, local: String, q: String?) {
                when (local) { "si" -> out += sb.toString(); "t" -> inT = false; "rPh" -> inPh = false }
            }
            override fun characters(ch: CharArray, s: Int, l: Int) { if (inT) sb.appendRange(ch, s, s + l) }
        })
        return out
    }

    private fun styles(root: XNode?, theme: List<Int>): List<Xf> {
        root ?: return emptyList()
        val fmts = root.child("numFmts")?.kids("numFmt").orEmpty().associate { (it.attr("numFmtId")?.toIntOrNull() ?: -1) to (it.attr("formatCode") ?: "") }
        val fonts = root.child("fonts")?.kids("font").orEmpty()
        val fills = root.child("fills")?.kids("fill").orEmpty()
        return root.child("cellXfs")?.kids("xf").orEmpty().map { xf ->
            val fmtId = xf.attr("numFmtId")?.toIntOrNull() ?: 0
            val font = fonts.getOrNull(xf.attr("fontId")?.toIntOrNull() ?: 0)
            val fill = fills.getOrNull(xf.attr("fillId")?.toIntOrNull() ?: 0)?.child("patternFill")
            val al = xf.child("alignment")
            fun flag(n: String) = font?.child(n)?.let { it.attr("val") == null || it.attr("val") == "1" || it.attr("val") == "true" } == true
            val fontColor = color(font?.child("color"), theme)?.takeIf { it != 0xFF000000.toInt() }
            val fillColor = if (fill != null && fill.attr("patternType") != null && fill.attr("patternType") != "none") color(fill.child("fgColor"), theme) else null
            val size = font?.child("sz")?.attr("val")?.toFloatOrNull()
            val style = CellStyle(
                bold = flag("b"), italic = flag("i"),
                underline = font?.child("u")?.let { it.attr("val") != "none" } == true,
                color = fontColor, fill = fillColor,
                align = when (al?.attr("horizontal")) { "center", "centerContinuous" -> Align.CENTER; "right" -> Align.END; "left" -> Align.START; "justify" -> Align.JUSTIFY; else -> null },
                sizePt = size?.takeIf { it != 11f },
                wrap = al?.attr("wrapText") == "1" || al?.attr("wrapText") == "true",
            )
            Xf(NumFmt.code(fmtId, fmts[fmtId]), style.takeIf { it != CellStyle() })
        }
    }

    fun colIndex(ref: String): Int {
        var c = 0
        for (ch in ref) { if (ch in 'A'..'Z') c = c * 26 + (ch - 'A' + 1) else if (ch in 'a'..'z') c = c * 26 + (ch - 'a' + 1) else break }
        return c - 1
    }
    fun rowIndex(ref: String): Int = ref.dropWhile { it.isLetter() || it == '$' }.toIntOrNull()?.minus(1) ?: -1

    private fun sheet(zip: ZipFile, path: String, name: String, strings: List<String>, xfs: List<Xf>, date1904: Boolean, budget: Int): Sheet {
        val rows = HashMap<Int, HashMap<Int, SheetCell>>()
        val widths = HashMap<Int, Float>(); val heights = HashMap<Int, Float>(); val merges = ArrayList<Merge>()
        var count = 0; var truncated = false
        Xml.sax(zip, path, object : DefaultHandler() {
            var row = -1; var nextRow = 0; var col = -1; var nextCol = 0
            var type: String? = null; var style = 0
            val v = StringBuilder(); var inV = false; var inIs = false
            override fun startElement(uri: String?, local: String, q: String, a: Attributes) {
                when (local) {
                    "row" -> {
                        row = a.getValue("r")?.toIntOrNull()?.minus(1) ?: nextRow; nextRow = row + 1; nextCol = 0
                        a.getValue("ht")?.toFloatOrNull()?.let { if (a.getValue("customHeight") == "1") heights[row] = it }
                    }
                    "c" -> {
                        val r = a.getValue("r")
                        col = if (r != null) colIndex(r) else nextCol; nextCol = col + 1
                        type = a.getValue("t"); style = a.getValue("s")?.toIntOrNull() ?: 0; v.clear()
                    }
                    "v" -> { inV = true }
                    "is" -> inIs = true
                    "t" -> if (inIs) inV = true
                    "col" -> {
                        val min = a.getValue("min")?.toIntOrNull() ?: return; val max = (a.getValue("max")?.toIntOrNull() ?: min).coerceAtMost(min + 200)
                        val w = if (a.getValue("hidden") == "1") 0f else a.getValue("width")?.toFloatOrNull() ?: return
                        for (i in min..max) widths[i - 1] = w
                    }
                    "mergeCell" -> a.getValue("ref")?.split(':')?.takeIf { it.size == 2 }?.let { (s, e) ->
                        merges += Merge(rowIndex(s), colIndex(s), rowIndex(e), colIndex(e))
                    }
                }
            }
            override fun endElement(uri: String?, local: String, q: String?) {
                when (local) {
                    "v", "t" -> inV = false
                    "is" -> inIs = false
                    "c" -> {
                        if (v.isEmpty() || row < 0 || col < 0) return
                        if (count >= budget) { truncated = true; return }
                        val xf = xfs.getOrNull(style)
                        val raw = v.toString()
                        val cell = when (type) {
                            "s" -> SheetCell(strings.getOrElse(raw.trim().toIntOrNull() ?: -1) { "" }, false, xf?.style)
                            "inlineStr", "str" -> SheetCell(raw, false, xf?.style)
                            "b" -> SheetCell(if (raw.trim() == "1") "TRUE" else "FALSE", false, (xf?.style ?: CellStyle()).copy(align = (xf?.style?.align ?: Align.CENTER)))
                            "e" -> SheetCell(raw, false, (xf?.style ?: CellStyle()).copy(align = xf?.style?.align ?: Align.CENTER))
                            else -> raw.trim().toDoubleOrNull()?.let { d -> SheetCell(NumFmt.format(d, xf?.numFmt ?: "General", date1904), true, xf?.style) }
                                ?: SheetCell(raw, false, xf?.style)
                        }
                        rows.getOrPut(row) { HashMap() }[col] = cell; count++
                    }
                }
            }
            override fun characters(ch: CharArray, s: Int, l: Int) { if (inV) v.appendRange(ch, s, s + l) }
        })
        return Sheet(name, rows, widths, heights, merges, truncated)
    }
}
