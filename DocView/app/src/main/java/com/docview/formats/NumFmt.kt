package com.docview.formats

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Prikaz brojeva iz tabela po Excel formatu ("0.00", "#,##0", "0%", "dd.mm.yyyy", ...).
 * Pokriva česte formate; za neobične pada nazad na "General".
 */
object NumFmt {
    var locale: Locale = Locale.getDefault()

    private val BUILTIN = mapOf(
        0 to "General", 1 to "0", 2 to "0.00", 3 to "#,##0", 4 to "#,##0.00",
        9 to "0%", 10 to "0.00%", 11 to "0.00E+00", 12 to "# ?/?", 13 to "# ??/??",
        14 to "d.m.yyyy", 15 to "d-mmm-yy", 16 to "d-mmm", 17 to "mmm-yy",
        18 to "h:mm AM/PM", 19 to "h:mm:ss AM/PM", 20 to "h:mm", 21 to "h:mm:ss", 22 to "d.m.yyyy h:mm",
        37 to "#,##0 ;(#,##0)", 38 to "#,##0 ;(#,##0)", 39 to "#,##0.00;(#,##0.00)", 40 to "#,##0.00;(#,##0.00)",
        45 to "mm:ss", 46 to "[h]:mm:ss", 47 to "mm:ss.0", 48 to "##0.0E+0", 49 to "@",
    )

    fun code(id: Int, custom: String?): String = custom ?: BUILTIN[id] ?: "General"

    fun isDate(code: String): Boolean {
        val c = clean(code.split(';').first()).lowercase()
        if (c.contains("general")) return false
        return c.any { it == 'y' || it == 'd' || it == 'h' || it == 's' } || (c.contains('m') && !c.contains('0') && !c.contains('#'))
    }

    /** Ukloni [boje], [$-lokal], navodnike i \ escape. */
    private fun clean(s: String): String {
        val sb = StringBuilder(); var i = 0; var q = false
        while (i < s.length) {
            val ch = s[i]
            when {
                ch == '"' -> q = !q
                q -> sb.append(ch)
                ch == '\\' && i + 1 < s.length -> { sb.append(s[i + 1]); i++ }
                ch == '[' -> {
                    val end = s.indexOf(']', i)
                    if (end < 0) { i = s.length; continue }
                    val inner = s.substring(i + 1, end)
                    if (inner.startsWith("$")) sb.append(inner.removePrefix("$").substringBefore('-'))
                    else if (inner.matches(Regex("[hms]+", RegexOption.IGNORE_CASE))) sb.append(inner)
                    i = end
                }
                ch == '_' && i + 1 < s.length -> { sb.append(' '); i++ }
                ch == '*' && i + 1 < s.length -> i++
                else -> sb.append(ch)
            }
            i++
        }
        return sb.toString()
    }

    fun format(v: Double, code: String, date1904: Boolean = false): String {
        val sections = splitSections(code)
        if (sections.first().equals("General", true) || code.isBlank()) return general(v)
        if (sections.first().trim() == "@") return general(v)
        var sec = sections[0]; var value = v
        if (v < 0 && sections.size > 1 && sections[1].isNotBlank()) { sec = sections[1]; value = -v }
        else if (v == 0.0 && sections.size > 2) sec = sections[2]
        if (isDate(sec)) return date(v, clean(sec), date1904)
        val c = clean(sec)
        if (c.equals("general", true)) return general(value)
        return number(value, c)
    }

    private fun splitSections(code: String): List<String> {
        val out = ArrayList<String>(); val sb = StringBuilder(); var q = false
        for (ch in code) { if (ch == '"') q = !q; if (ch == ';' && !q) { out += sb.toString(); sb.clear() } else sb.append(ch) }
        out += sb.toString(); return out
    }

    fun general(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return v.toString()
        val sym = DecimalFormatSymbols(locale)
        if (v == floor(v) && abs(v) < 1e11) return DecimalFormat("0", sym).format(v)
        if (abs(v) >= 1e11 || (abs(v) < 1e-9 && v != 0.0)) return DecimalFormat("0.#####E0", sym).format(v).replace("E", "E+").replace("E+-", "E-")
        val digits = (10 - kotlin.math.log10(abs(v)).let { if (it < 0) 0 else it.toInt() + 1 }).coerceIn(0, 10)
        return DecimalFormat("0." + "#".repeat(digits.coerceAtLeast(1)), sym).format(v)
    }

    private fun number(v: Double, c: String): String {
        val m = Regex("[#0?,.]*[0#?][#0?,.]*(E[+-][0#]+)?").find(c) ?: return c
        val pattern = m.value
        val prefix = c.substring(0, m.range.first)
        val suffix = c.substring(m.range.last + 1)
        var value = v
        if (c.contains('%')) value *= 100.0
        // zarezi na kraju broja dele sa 1000
        var p = pattern
        while (p.endsWith(",")) { value /= 1000.0; p = p.dropLast(1) }
        val sym = DecimalFormatSymbols(locale)
        val exp = p.indexOf('E')
        val body = if (exp >= 0) p.substring(0, exp) else p
        val decimals = body.substringAfter('.', "").count { it == '0' || it == '#' || it == '?' }
        val minDec = body.substringAfter('.', "").count { it == '0' }
        val grouping = body.contains(',')
        val intZeros = body.substringBefore('.').count { it == '0' }
        val intPart = if (grouping) "#,##0" else "0".repeat(intZeros.coerceAtLeast(1))
        val decPart = if (decimals > 0) "." + "0".repeat(minDec) + "#".repeat(decimals - minDec) else ""
        val df = if (exp >= 0) DecimalFormat("0." + "0".repeat(decimals.coerceAtLeast(1)) + "E00", sym)
        else DecimalFormat(intPart + decPart, sym)
        var s = df.format(value)
        if (exp >= 0) s = s.replace("E", "E+").replace("E+-", "E-")
        return (prefix + s + suffix).trim()
    }

    private val MONTHS_SHORT = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    fun toDateTime(serial: Double, date1904: Boolean): LocalDateTime {
        val base = if (date1904) LocalDateTime.of(1904, 1, 1, 0, 0) else LocalDateTime.of(1899, 12, 30, 0, 0)
        var s = serial
        if (!date1904 && serial < 61) s += 1.0          // Excel-ova greška sa 29.2.1900
        val days = floor(s).toLong()
        val ms = ((s - days) * 86_400_000.0).roundToLong()
        return base.plusDays(days).plus(ms, ChronoUnit.MILLIS)
    }

    private fun date(v: Double, code: String, date1904: Boolean): String {
        val t = toDateTime(v, date1904)
        val ampm = code.contains("AM/PM", true) || code.contains("A/P", true)
        val c = code.replace("AM/PM", "\u0001", true).replace("A/P", "\u0002", true)
        val out = StringBuilder(); var i = 0; val lc = c.lowercase()
        var lastWasHour = false
        val monthNames = java.text.DateFormatSymbols(locale)
        while (i < c.length) {
            val ch = lc[i]
            var n = 1; while (i + n < c.length && lc[i + n] == ch) n++
            when (ch) {
                'y' -> out.append(if (n <= 2) "%02d".format(t.year % 100) else t.year.toString())
                'd' -> out.append(when (n) { 1 -> "${t.dayOfMonth}"; 2 -> "%02d".format(t.dayOfMonth)
                    3 -> monthNames.shortWeekdays[t.dayOfWeek.value % 7 + 1]; else -> monthNames.weekdays[t.dayOfWeek.value % 7 + 1] })
                'h' -> { val h = if (ampm) (t.hour + 11) % 12 + 1 else t.hour; out.append(if (n >= 2) "%02d".format(h) else "$h"); lastWasHour = true; i += n; continue }
                'm' -> {
                    val rest = lc.substring(i + n).trimStart(':', ' ', '.')
                    val minute = n <= 2 && (lastWasHour || rest.startsWith("s"))
                    if (minute) out.append(if (n == 2) "%02d".format(t.minute) else "${t.minute}")
                    else out.append(when (n) { 1 -> "${t.monthValue}"; 2 -> "%02d".format(t.monthValue)
                        3 -> monthNames.shortMonths[t.monthValue - 1].ifEmpty { MONTHS_SHORT[t.monthValue - 1] }
                        5 -> monthNames.months[t.monthValue - 1].take(1); else -> monthNames.months[t.monthValue - 1] })
                }
                's' -> out.append(if (n >= 2) "%02d".format(t.second) else "${t.second}")
                '\u0001' -> out.append(if (t.hour < 12) "AM" else "PM")
                '\u0002' -> out.append(if (t.hour < 12) "A" else "P")
                '0' -> { out.append((t.nano / 100_000_000).toString().take(n)) }
                else -> out.append(c[i].toString().repeat(n))
            }
            if (ch != 'h' && ch != ':' && ch != ' ') lastWasHour = false
            i += n
        }
        return out.toString()
    }

    /** Standardna paleta "indexed" boja (stari Excel). */
    val INDEXED = intArrayOf(
        0x000000, 0xFFFFFF, 0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00, 0xFF00FF, 0x00FFFF,
        0x000000, 0xFFFFFF, 0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00, 0xFF00FF, 0x00FFFF,
        0x800000, 0x008000, 0x000080, 0x808000, 0x800080, 0x008080, 0xC0C0C0, 0x808080,
        0x9999FF, 0x993366, 0xFFFFCC, 0xCCFFFF, 0x660066, 0xFF8080, 0x0066CC, 0xCCCCFF,
        0x000080, 0xFF00FF, 0xFFFF00, 0x00FFFF, 0x800080, 0x800000, 0x008080, 0x0000FF,
        0x00CCFF, 0xCCFFFF, 0xCCFFCC, 0xFFFF99, 0x99CCFF, 0xFF99CC, 0xCC99FF, 0xFFCC99,
        0x3366FF, 0x33CCCC, 0x99CC00, 0xFFCC00, 0xFF9900, 0xFF6600, 0x666699, 0x969696,
        0x003366, 0x339966, 0x003300, 0x333300, 0x993300, 0x993366, 0x333399, 0x333333,
    )
    fun indexed(i: Int): Int? = if (i in INDEXED.indices) (0xFF000000.toInt() or INDEXED[i]) else null
}
