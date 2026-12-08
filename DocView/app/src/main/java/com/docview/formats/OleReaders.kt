package com.docview.formats

import com.docview.model.Align
import com.docview.model.Block
import com.docview.model.CellStyle
import com.docview.model.Doc
import com.docview.model.ListMark
import com.docview.model.Merge
import com.docview.model.PageBreak
import com.docview.model.Para
import com.docview.model.Picture
import com.docview.model.Run
import com.docview.model.Sheet
import com.docview.model.SheetCell
import com.docview.model.Table
import com.docview.model.TableCell
import com.docview.model.Workbook
import org.apache.poi.hssf.usermodel.HSSFCell
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.hssf.util.HSSFColor
import org.apache.poi.hwpf.HWPFDocument
import org.apache.poi.hwpf.usermodel.CharacterRun
import org.apache.poi.hwpf.usermodel.Paragraph
import org.apache.poi.hwpf.usermodel.Range
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.FillPatternType
import org.apache.poi.ss.usermodel.FormulaError
import org.apache.poi.ss.usermodel.HorizontalAlignment
import java.io.File

/** Stari Word (.doc, 97–2003) preko Apache POI HWPF. */
object DocReader {
    /** Word "ico" paleta (indeks boje u starim dokumentima). */
    private val ICO = intArrayOf(0, 0x000000, 0x0000FF, 0x00FFFF, 0x00FF00, 0xFF00FF, 0xFF0000, 0xFFFF00, 0xFFFFFF,
        0x000080, 0x008080, 0x008000, 0x800080, 0x800000, 0x808000, 0x808080, 0xC0C0C0)
    private fun ico(i: Int): Int? = if (i in 1 until ICO.size) (0xFF000000.toInt() or ICO[i]) else null

    private class Ctx(val doc: HWPFDocument) {
        val images = LinkedHashMap<String, ByteArray>()
        val shown = HashSet<Int>()
        val counters = HashMap<Int, IntArray>()
        var inField = 0; var fieldResult = false
    }

    fun read(file: File): Doc {
        val doc = POIFSFileSystem(file, true).use { HWPFDocument(it) }
        val c = Ctx(doc)
        val out = ArrayList<Block>()
        blocks(doc.range, c, out)
        // Plutajuće slike koje nisu bile u tekstu.
        runCatching {
            for (p in doc.picturesTable.allPictures) {
                if (p.startOffset in c.shown) continue
                val key = "doc-pic-${p.startOffset}"
                if (p.suggestFileExtension().lowercase() in setOf("png", "jpg", "jpeg", "gif", "bmp")) { c.images[key] = p.content; out += Picture(key) }
            }
        }
        return Doc(out, c.images)
    }

    private fun blocks(range: Range, c: Ctx, out: MutableList<Block>) {
        var i = 0
        val n = range.numParagraphs()
        while (i < n) {
            val p = range.getParagraph(i)
            if (p.isInTable) {
                val t = runCatching { range.getTable(p) }.getOrNull()
                if (t != null) {
                    val rows = ArrayList<List<TableCell>>()
                    for (ri in 0 until t.numRows()) {
                        val row = t.getRow(ri)
                        val cells = ArrayList<TableCell>()
                        for (ci in 0 until row.numCells()) {
                            val cell = row.getCell(ci)
                            if (cell.isVerticallyMerged && !cell.isFirstVerticallyMerged) { cells += TableCell(emptyList()); continue }
                            if (cell.isMerged && !cell.isFirstMerged) continue
                            val inner = ArrayList<Block>()
                            for (k in 0 until cell.numParagraphs()) paragraph(cell.getParagraph(k), c, inner)
                            val fill: Int? = null
                            cells += TableCell(inner, 1, fill, row.isTableHeader)
                        }
                        rows += cells
                    }
                    out += Table(rows)
                    i += t.numParagraphs().coerceAtLeast(1)
                    continue
                }
            }
            paragraph(p, c, out)
            i++
        }
    }

    private fun heading(p: Paragraph, c: Ctx): Int {
        val name = runCatching { c.doc.styleSheet.getStyleDescription(p.styleIndex.toInt())?.name }.getOrNull()?.lowercase() ?: ""
        Regex("(heading|naslov|überschrift|titre)\\s*(\\d)").find(name)?.let { return it.groupValues[2].toInt().coerceIn(1, 6) }
        if (name == "title" || name == "naslov dokumenta") return 7
        val lvl = runCatching { p.lvl.toInt() }.getOrDefault(9)
        return if (lvl in 0..5) lvl + 1 else 0
    }

    private fun paragraph(p: Paragraph, c: Ctx, out: MutableList<Block>) {
        val runs = ArrayList<Run>()
        var pageBreakBefore = runCatching { p.pageBreakBefore() }.getOrDefault(false)
        val pics = ArrayList<Block>()
        for (j in 0 until p.numCharacterRuns()) {
            val cr = p.getCharacterRun(j)
            val raw = cr.text() ?: continue
            if (runCatching { c.doc.picturesTable.hasPicture(cr) }.getOrDefault(false)) {
                runCatching {
                    val pic = c.doc.picturesTable.extractPicture(cr, false)
                    if (pic != null && pic.startOffset !in c.shown) {
                        c.shown += pic.startOffset
                        val ext = pic.suggestFileExtension().lowercase()
                        if (ext in setOf("png", "jpg", "jpeg", "gif", "bmp")) {
                            val key = "doc-pic-${pic.startOffset}"
                            c.images[key] = pic.content
                            val wPt = pic.dxaGoal / 20f * (pic.horizontalScalingFactor.takeIf { it > 0 } ?: 1000) / 1000f
                            val hPt = pic.dyaGoal / 20f * (pic.verticalScalingFactor.takeIf { it > 0 } ?: 1000) / 1000f
                            pics += Picture(key, wPt.takeIf { it > 0 }, hPt.takeIf { it > 0 })
                        }
                    }
                }
                continue
            }
            val sb = StringBuilder()
            for (ch in raw) when (ch.code) {
                0x13 -> { c.inField++; c.fieldResult = false }
                0x14 -> c.fieldResult = true
                0x15 -> { c.inField = (c.inField - 1).coerceAtLeast(0); c.fieldResult = false }
                else -> if (c.inField == 0 || c.fieldResult) when (ch.code) {
                    0x0D, 0x07 -> {}
                    0x0B -> sb.append('\n')
                    0x0C -> { if (runs.isEmpty() && sb.isEmpty()) pageBreakBefore = true else sb.append('\n') }
                    0x01, 0x08, 0x05, 0x02 -> {}
                    0x1E -> sb.append('-'); 0x1F -> {}
                    0xA0 -> sb.append(' ')
                    else -> if (ch.code >= 0x20 || ch == '\t') sb.append(ch)
                }
            }
            if (sb.isEmpty()) continue
            if (runCatching { cr.isMarkedDeleted || cr.isVanished }.getOrDefault(false)) continue
            runs += Run(
                sb.toString(),
                bold = cr.isBold, italic = cr.isItalic, underline = cr.underlineCode != 0,
                strike = cr.isStrikeThrough || cr.isDoubleStrikeThrough,
                color = runCatching { ico(cr.color) }.getOrNull(),
                sizePt = cr.fontSize / 2f,
                highlight = if (cr.isHighlighted) ico(cr.highlightedColor.toInt()) else null,
                baseline = when (cr.subSuperScriptIndex.toInt()) { 1 -> 1; 2 -> -1; else -> 0 },
                code = cr.fontName?.lowercase()?.let { it.contains("courier") || it.contains("consol") || it.contains("mono") } == true,
            )
        }
        if (pageBreakBefore && out.isNotEmpty()) out += PageBreak
        val list = if (p.isInList) runCatching {
            val l = p.list
            val lvl = p.ilvl.toInt().coerceIn(0, 8)
            val nfc = l.getNumberFormat(lvl.toChar()).toInt()
            if (nfc == 23 || nfc == 255) ListMark(lvl, listOf("•", "◦", "▪")[lvl % 3])
            else {
                val cnt = c.counters.getOrPut(p.ilfo) { IntArray(9) }
                if (cnt[lvl] == 0) cnt[lvl] = l.getStartAt(lvl.toChar()) - 1
                cnt[lvl]++; for (k in lvl + 1 until 9) cnt[k] = 0
                val num = when (nfc) { 1 -> DocxReader.roman(cnt[lvl]); 2 -> DocxReader.roman(cnt[lvl]).lowercase()
                    3 -> DocxReader.formatNumber(cnt[lvl], "upperLetter"); 4 -> DocxReader.formatNumber(cnt[lvl], "lowerLetter"); else -> cnt[lvl].toString() }
                ListMark(lvl, "$num.")
            }
        }.getOrElse { ListMark(0, "•") } else null
        val h = heading(p, c)
        if (runs.isNotEmpty() || pics.isEmpty()) out += Para(
            merge(runs), heading = if (list != null) 0 else h,
            align = when (p.justification.toInt()) { 1 -> Align.CENTER; 2 -> Align.END; 3, 4, 5 -> Align.JUSTIFY; else -> Align.START },
            list = list, indentPt = if (list != null) 0f else (p.indentFromLeft / 20f).coerceIn(0f, 200f),
        )
        out += pics
    }

    private fun merge(runs: List<Run>): List<Run> {
        val out = ArrayList<Run>()
        for (r in runs) { val l = out.lastOrNull(); if (l != null && l.copy(text = "") == r.copy(text = "")) out[out.size - 1] = l.copy(text = l.text + r.text) else out += r }
        return out
    }
}

/** Stari Excel (.xls, 97–2003) preko Apache POI HSSF (sačuvani rezultati formula, bez ponovnog računanja). */
object XlsReader {
    const val MAX_CELLS = 400_000

    fun read(file: File): Workbook {
        val wb = POIFSFileSystem(file, true).use { HSSFWorkbook(it.root, true) }
        val date1904 = runCatching { wb.internalWorkbook.isUsing1904DateWindowing }.getOrDefault(false)
        val styles = HashMap<Short, Pair<String, CellStyle?>>()
        var budget = MAX_CELLS
        val sheets = ArrayList<Sheet>()
        for (si in 0 until wb.numberOfSheets) {
            if (wb.isSheetHidden(si) || wb.isSheetVeryHidden(si)) continue
            val sh = wb.getSheetAt(si)
            val rows = HashMap<Int, HashMap<Int, SheetCell>>()
            val heights = HashMap<Int, Float>()
            var count = 0; var truncated = false; var maxCol = 0
            for (row in sh) {
                if (row.zeroHeight) heights[row.rowNum] = 0f else if (row.height != sh.defaultRowHeight) heights[row.rowNum] = row.heightInPoints
                for (cell in row) {
                    if (count >= budget) { truncated = true; break }
                    val st = styles.getOrPut(cell.cellStyle.index) { style(wb, cell as HSSFCell) }
                    val sc = cellOf(cell as HSSFCell, st, date1904) ?: continue
                    rows.getOrPut(row.rowNum) { HashMap() }[cell.columnIndex] = sc; count++
                    if (cell.columnIndex > maxCol) maxCol = cell.columnIndex
                }
            }
            val widths = HashMap<Int, Float>()
            for (c in 0..maxCol.coerceAtMost(1000)) widths[c] = if (sh.isColumnHidden(c)) 0f else sh.getColumnWidth(c) / 256f
            val merges = (0 until sh.numMergedRegions).map { sh.getMergedRegion(it) }.map { Merge(it.firstRow, it.firstColumn, it.lastRow, it.lastColumn) }
            sheets += Sheet(wb.getSheetName(si), rows, widths, heights, merges, truncated)
            budget -= count
        }
        wb.close()
        return Workbook(sheets)
    }

    private fun rgb(c: HSSFColor?): Int? {
        c ?: return null
        if (c.index.toInt() == HSSFColor.HSSFColorPredefined.AUTOMATIC.index.toInt()) return null
        val t = c.triplet
        return (0xFF shl 24) or (t[0].toInt() shl 16) or (t[1].toInt() shl 8) or t[2].toInt()
    }

    private fun style(wb: HSSFWorkbook, cell: HSSFCell): Pair<String, CellStyle?> {
        val cs = cell.cellStyle
        val font = cs.getFont(wb)
        val palette = wb.customPalette
        val fill = if (cs.fillPattern != FillPatternType.NO_FILL) rgb(palette.getColor(cs.fillForegroundColor)) else null
        val st = CellStyle(
            bold = font.bold, italic = font.italic, underline = font.underline.toInt() != 0,
            color = rgb(palette.getColor(font.color))?.takeIf { it != 0xFF000000.toInt() },
            fill = fill,
            align = when (cs.alignment) { HorizontalAlignment.CENTER, HorizontalAlignment.CENTER_SELECTION -> Align.CENTER
                HorizontalAlignment.RIGHT -> Align.END; HorizontalAlignment.LEFT -> Align.START; HorizontalAlignment.JUSTIFY -> Align.JUSTIFY; else -> null },
            sizePt = font.fontHeightInPoints.toFloat().takeIf { it != 10f },
            wrap = cs.wrapText,
        )
        return (cs.dataFormatString ?: "General") to st.takeIf { it != CellStyle() }
    }

    private fun cellOf(cell: HSSFCell, st: Pair<String, CellStyle?>, date1904: Boolean): SheetCell? {
        val type = if (cell.cellType == CellType.FORMULA) cell.cachedFormulaResultType else cell.cellType
        return when (type) {
            CellType.NUMERIC -> SheetCell(NumFmt.format(cell.numericCellValue, st.first, date1904), true, st.second)
            CellType.STRING -> cell.stringCellValue.takeIf { it.isNotEmpty() }?.let { SheetCell(it, false, st.second) }
            CellType.BOOLEAN -> SheetCell(if (cell.booleanCellValue) "TRUE" else "FALSE", false, (st.second ?: CellStyle()).let { it.copy(align = it.align ?: Align.CENTER) })
            CellType.ERROR -> SheetCell(runCatching { FormulaError.forInt(cell.errorCellValue).string }.getOrDefault("#ERR"), false, (st.second ?: CellStyle()).let { it.copy(align = it.align ?: Align.CENTER) })
            else -> st.second?.fill?.let { SheetCell("", false, st.second) }
        }
    }
}
