package com.docview.formats

import com.docview.model.Align
import com.docview.model.Block
import com.docview.model.Doc
import com.docview.model.PageBreak
import com.docview.model.Para
import com.docview.model.Picture
import com.docview.model.Run
import com.docview.model.Sheet
import com.docview.model.SheetCell
import com.docview.model.Workbook
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Običan tekst: prepoznavanje kodiranja (UTF-8/16 sa ili bez BOM-a, inače Windows-1250 za stare srpske fajlove). */
object TextDecode {
    const val MAX_BYTES = 8 * 1024 * 1024

    fun read(file: File): Pair<String, Boolean> {
        val len = file.length()
        val bytes = file.inputStream().use { s -> s.readNBytesCompat(MAX_BYTES) }
        return decode(bytes) to (len > MAX_BYTES)
    }

    fun decode(b: ByteArray): String {
        if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) return String(b, 3, b.size - 3, Charsets.UTF_8)
        if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16LE)
        if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) return String(b, 2, b.size - 2, Charsets.UTF_16BE)
        // UTF-16 bez BOM-a: mnogo nultih bajtova na neparnim mestima.
        if (b.size >= 8) {
            val sample = minOf(b.size, 4000)
            var oddZero = 0; var evenZero = 0
            for (i in 0 until sample) if (b[i].toInt() == 0) { if (i % 2 == 1) oddZero++ else evenZero++ }
            if (oddZero > sample / 4 && evenZero < sample / 50) return String(b, Charsets.UTF_16LE)
            if (evenZero > sample / 4 && oddZero < sample / 50) return String(b, Charsets.UTF_16BE)
        }
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(b, 0, utf8SafeEnd(b))).toString()
        } catch (_: CharacterCodingException) {
            String(b, runCatching { Charset.forName("windows-1250") }.getOrDefault(Charsets.ISO_8859_1))
        }
    }

    /** Ako je fajl odsečen usred UTF-8 znaka, ne smatrati to greškom. */
    private fun utf8SafeEnd(b: ByteArray): Int {
        var e = b.size; var k = 0
        while (k < 3 && e > 0 && (b[e - 1].toInt() and 0xC0) == 0x80) { e--; k++ }
        if (e > 0 && (b[e - 1].toInt() and 0xC0) == 0xC0) {
            val lead = b[e - 1].toInt() and 0xFF
            val need = when { lead >= 0xF0 -> 3; lead >= 0xE0 -> 2; else -> 1 }
            return if (need == k) b.size else e - 1
        }
        return b.size
    }

    private fun java.io.InputStream.readNBytesCompat(n: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(64 * 1024); var total = 0
        while (total < n) { val r = read(buf, 0, minOf(buf.size, n - total)); if (r < 0) break; out.write(buf, 0, r); total += r }
        return out.toByteArray()
    }

    /** JSON u čitljiv oblik (uvlačenje); ako nije ispravan JSON, vraća se kakav jeste. */
    fun prettyJson(s: String): String {
        val t = s.trim()
        if (t.isEmpty() || (t[0] != '{' && t[0] != '[')) return s
        if (t.count { it == '\n' } > 5) return s   // već je formatiran
        val sb = StringBuilder(t.length + t.length / 4); var ind = 0; var inStr = false; var esc = false
        fun nl() { sb.append('\n'); repeat(ind) { sb.append("  ") } }
        for (ch in t) {
            if (inStr) { sb.append(ch); if (esc) esc = false else if (ch == '\\') esc = true else if (ch == '"') inStr = false; continue }
            when (ch) {
                '"' -> { inStr = true; sb.append(ch) }
                '{', '[' -> { sb.append(ch); ind++; nl() }
                '}', ']' -> { ind = (ind - 1).coerceAtLeast(0); nl(); sb.append(ch) }
                ',' -> { sb.append(ch); nl() }
                ':' -> sb.append(": ")
                ' ', '\n', '\r', '\t' -> {}
                else -> sb.append(ch)
            }
        }
        return sb.toString().replace(Regex("\\{\\s+\\}"), "{}").replace(Regex("\\[\\s+\\]"), "[]")
    }
}

/** CSV/TSV: sam pogađa separator (zarez, tačka-zarez, tab, uspravna crta). */
object CsvReader {
    const val MAX_CELLS = 400_000

    fun delimiter(text: String, hint: Char? = null): Char {
        if (hint != null) return hint
        val lines = text.lineSequence().take(20).toList()
        return listOf(',', ';', '\t', '|').maxByOrNull { d ->
            val counts = lines.map { l -> var q = false; l.count { c -> if (c == '"') q = !q; !q && c == d } }.filter { it > 0 }
            if (counts.isEmpty()) 0.0 else counts.size * 10.0 + counts.average() - (counts.maxOrNull()!! - counts.minOrNull()!!)
        } ?: ','
    }

    fun parse(text: String, name: String, tab: Boolean): Workbook {
        val d = delimiter(text, if (tab) '\t' else null)
        val rows = HashMap<Int, HashMap<Int, SheetCell>>()
        var r = 0; var c = 0; var count = 0; var truncated = false
        val field = StringBuilder(); var quoted = false; var i = 0
        val num = Regex("^[-+]?(\\d{1,3}([ .,']\\d{3})*|\\d+)([.,]\\d+)?%?$")
        fun put() {
            val v = field.toString(); field.setLength(0)
            if (v.isNotEmpty()) {
                if (count >= MAX_CELLS) { truncated = true; return }
                val t = v.trim()
                rows.getOrPut(r) { HashMap() }[c] = SheetCell(v, num.matches(t)); count++
            }
            c++
        }
        while (i < text.length) {
            val ch = text[i]
            if (quoted) {
                if (ch == '"') { if (i + 1 < text.length && text[i + 1] == '"') { field.append('"'); i++ } else quoted = false } else field.append(ch)
            } else when (ch) {
                '"' -> if (field.isEmpty()) quoted = true else field.append(ch)
                d -> put()
                '\r' -> {}
                '\n' -> { put(); r++; c = 0; if (truncated) break }
                else -> field.append(ch)
            }
            i++
        }
        if (field.isNotEmpty() || c > 0) put()
        val maxCol = rows.values.maxOfOrNull { it.keys.maxOrNull() ?: 0 } ?: 0
        // Širina kolone prema najdužem sadržaju u prvih 200 redova.
        val widths = HashMap<Int, Float>()
        for (col in 0..maxCol.coerceAtMost(500)) {
            val w = (0..minOf(r, 200)).maxOfOrNull { rows[it]?.get(col)?.text?.length ?: 0 } ?: 0
            widths[col] = (w + 2f).coerceIn(6f, 60f)
        }
        // Prvi red kao zaglavlje ako su sve vrednosti tekst a drugi red ima brojeve.
        val first = rows[0]; val second = rows[1]
        if (first != null && first.values.none { it.numeric } && second?.values?.any { it.numeric } == true) {
            rows[0] = HashMap(first.mapValues { (_, v) -> v.copy(style = com.docview.model.CellStyle(bold = true, fill = 0xFFE8F0FE.toInt())) })
        }
        return Workbook(listOf(Sheet(name, rows, widths, emptyMap(), emptyList(), truncated)))
    }
}

/** RTF (osnovno): tekst, podebljano/kurziv/podvučeno, veličina, boje, poravnanje, slike (PNG/JPEG). */
object RtfReader {
    private class State(var bold: Boolean = false, var italic: Boolean = false, var underline: Boolean = false, var strike: Boolean = false,
                        var size: Float? = null, var color: Int? = null, var skip: Boolean = false, var uc: Int = 1, var super_: Int = 0) {
        fun copy() = State(bold, italic, underline, strike, size, color, skip, uc, super_)
    }

    private val SKIP = setOf("fonttbl", "stylesheet", "info", "header", "footer", "headerl", "headerr", "headerf", "footerl", "footerr", "footerf",
        "footnote", "annotation", "xmlnstbl", "listtable", "listoverridetable", "rsidtbl", "generator", "themedata", "colorschememapping",
        "latentstyles", "datastore", "fldinst", "object", "filetbl", "revtbl", "pgdsctbl", "mmathPr", "pnseclvl", "bkmkstart", "bkmkend", "nonshppict")

    fun read(b: ByteArray): Doc {
        val s = String(b, Charsets.ISO_8859_1)
        var cp: Charset = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
        val colors = ArrayList<Int?>()
        val out = ArrayList<Block>()
        val images = LinkedHashMap<String, ByteArray>()
        var runs = ArrayList<Run>()
        var align = Align.START
        val sb = StringBuilder()
        val pending = java.io.ByteArrayOutputStream()   // bajtovi \'hh u kodnoj strani
        var st = State()
        val stack = ArrayList<State>()
        var ucSkip = 0
        var inColorTbl = false; var colorDepth = 0; var cr = -1; var cg = -1; var cb = -1
        var pict: StringBuilder? = null; var pictDepth = 0; var pictType = ""
        var depth = 0

        fun flushBytes() { if (pending.size() > 0) { sb.append(String(pending.toByteArray(), cp)); pending.reset() } }
        fun flushText() {
            flushBytes()
            if (sb.isNotEmpty()) {
                runs += Run(sb.toString(), st.bold, st.italic, st.underline, st.strike, st.color, st.size, baseline = st.super_); sb.setLength(0)
            }
        }
        fun endPara() { flushText(); out += Para(runs, align = align); runs = ArrayList() }

        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            when {
                ch == '{' -> { flushText(); stack += st.copy(); st = st.copy(); depth++; i++ }
                ch == '}' -> {
                    flushText()
                    if (pict != null && depth == pictDepth) {
                        val hex = pict.toString(); pict = null
                        if (pictType.isNotEmpty()) runCatching {
                            val bytes = ByteArray(hex.length / 2) { k -> hex.substring(k * 2, k * 2 + 2).toInt(16).toByte() }
                            val key = "rtf-${images.size}"; images[key] = bytes
                            if (runs.isNotEmpty()) endPara()
                            out += Picture(key)
                        }
                    }
                    if (inColorTbl && depth == colorDepth) inColorTbl = false
                    st = if (stack.isNotEmpty()) stack.removeAt(stack.size - 1) else State()
                    depth--; i++
                }
                ch == '\\' && i + 1 < n -> {
                    val c1 = s[i + 1]
                    when {
                        c1 == '\'' && i + 3 < n -> {
                            if (ucSkip > 0) ucSkip-- else if (!st.skip) s.substring(i + 2, i + 4).toIntOrNull(16)?.let { pending.write(it) }
                            i += 4
                        }
                        c1 == '*' -> { st.skip = true; i += 2 }
                        c1 == '\\' || c1 == '{' || c1 == '}' -> { if (!st.skip) { flushBytes(); sb.append(c1) }; i += 2 }
                        c1 == '~' -> { if (!st.skip) { flushBytes(); sb.append(' ') }; i += 2 }
                        c1 == '-' -> i += 2
                        c1 == '_' -> { if (!st.skip) { flushBytes(); sb.append('-') }; i += 2 }
                        c1 == '\n' || c1 == '\r' -> { if (!st.skip) endPara(); i += 2 }
                        c1.isLetter() -> {
                            var j = i + 1
                            while (j < n && s[j].isLetter()) j++
                            val word = s.substring(i + 1, j)
                            var k = j
                            if (k < n && (s[k] == '-' || s[k].isDigit())) { k++; while (k < n && s[k].isDigit()) k++ }
                            val param = s.substring(j, k).toIntOrNull()
                            if (k < n && s[k] == ' ') k++
                            i = k
                            if (word in SKIP) { st.skip = true; continue }
                            if (word == "colortbl") { inColorTbl = true; colorDepth = depth; cr = -1; cg = -1; cb = -1; st.skip = true; continue }
                            if (inColorTbl) { when (word) { "red" -> cr = param ?: 0; "green" -> cg = param ?: 0; "blue" -> cb = param ?: 0 }; continue }
                            if (word == "pict") { pict = StringBuilder(); pictDepth = depth; pictType = ""; continue }
                            if (pict != null) { when (word) { "pngblip" -> pictType = "png"; "jpegblip" -> pictType = "jpg"; "bin" -> {} }; continue }
                            if (word == "ansicpg") { flushBytes(); param?.let { p -> runCatching { cp = Charset.forName("windows-$p") }.recoverCatching { cp = Charset.forName("cp$p") } } ; continue }
                            if (st.skip) continue
                            when (word) {
                                "par", "sect" -> endPara()
                                "line" -> { flushBytes(); sb.append('\n') }
                                "tab" -> { flushBytes(); sb.append('\t') }
                                "cell" -> { flushBytes(); sb.append("   ") }
                                "row" -> endPara()
                                "page" -> { endPara(); out += PageBreak }
                                "pard" -> { flushText(); align = Align.START }
                                "plain" -> { flushText(); st.bold = false; st.italic = false; st.underline = false; st.strike = false; st.size = null; st.color = null; st.super_ = 0 }
                                "qc" -> align = Align.CENTER
                                "qr" -> align = Align.END
                                "qj" -> align = Align.JUSTIFY
                                "ql" -> align = Align.START
                                "b" -> { flushText(); st.bold = param != 0 }
                                "i" -> { flushText(); st.italic = param != 0 }
                                "ul" -> { flushText(); st.underline = param != 0 }
                                "ulnone" -> { flushText(); st.underline = false }
                                "strike" -> { flushText(); st.strike = param != 0 }
                                "super" -> { flushText(); st.super_ = 1 }
                                "sub" -> { flushText(); st.super_ = -1 }
                                "nosupersub" -> { flushText(); st.super_ = 0 }
                                "fs" -> { flushText(); st.size = param?.div(2f) }
                                "cf" -> { flushText(); st.color = param?.let { colors.getOrNull(it) } }
                                "uc" -> st.uc = param ?: 1
                                "u" -> { flushBytes(); param?.let { sb.append((if (it < 0) it + 65536 else it).toChar()) }; ucSkip = st.uc }
                                "emdash" -> sb.append('—'); "endash" -> sb.append('–'); "bullet" -> sb.append('•')
                                "lquote" -> sb.append('‘'); "rquote" -> sb.append('’'); "ldblquote" -> sb.append('“'); "rdblquote" -> sb.append('”')
                            }
                        }
                        else -> i += 2
                    }
                }
                ch == '\r' || ch == '\n' -> i++
                else -> {
                    if (pict != null) { if (ch.isLetterOrDigit()) pict.append(ch) }
                    else if (inColorTbl) { if (ch == ';') { colors += if (cr < 0) null else (0xFF shl 24) or (cr shl 16) or (cg.coerceAtLeast(0) shl 8) or cb.coerceAtLeast(0); cr = -1; cg = -1; cb = -1 } }
                    else if (ucSkip > 0) ucSkip--
                    else if (!st.skip) { flushBytes(); sb.append(ch) }
                    i++
                }
            }
        }
        flushText()
        if (runs.isNotEmpty()) out += Para(runs, align = align)
        // Spoj uzastopnih praznih pasusa.
        val cleaned = ArrayList<Block>()
        for (b0 in out) { if (b0 is Para && b0.plain().isBlank() && (cleaned.lastOrNull() as? Para)?.plain()?.isBlank() == true) continue; cleaned += b0 }
        return Doc(cleaned, images)
    }
}
