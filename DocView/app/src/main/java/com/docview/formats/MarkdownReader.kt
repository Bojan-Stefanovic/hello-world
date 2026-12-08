package com.docview.formats

import com.docview.model.Align
import com.docview.model.Block
import com.docview.model.CodeBlock
import com.docview.model.Doc
import com.docview.model.ListMark
import com.docview.model.Para
import com.docview.model.Rule
import com.docview.model.Run
import com.docview.model.Table
import com.docview.model.TableCell
import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser
import org.commonmark.ext.gfm.tables.TableCell as MdCell

/** Markdown (CommonMark + GFM tabele i precrtano) u model dokumenta. */
object MarkdownReader {
    private val parser = Parser.builder().extensions(listOf(TablesExtension.create(), StrikethroughExtension.create())).build()

    fun read(text: String): Doc {
        val root = parser.parse(text)
        val out = ArrayList<Block>()
        blocks(root, 0, 0, out)
        return Doc(out)
    }

    private fun kids(n: Node) = generateSequence(n.firstChild) { it.next }

    private fun blocks(parent: Node, quote: Int, level: Int, out: MutableList<Block>) {
        for (n in kids(parent)) block(n, quote, level, out)
    }

    private fun block(n: Node, quote: Int, level: Int, out: MutableList<Block>) {
        when (n) {
            is Heading -> out += Para(inline(n), heading = n.level.coerceIn(1, 6), quote = quote)
            is Paragraph -> out += Para(inline(n), quote = quote, indentPt = 24f * level)
            is BlockQuote -> blocks(n, quote + 1, level, out)
            is BulletList, is OrderedList -> list(n, quote, level, out)
            is FencedCodeBlock -> out += CodeBlock(n.literal.trimEnd('\n'), n.info?.takeIf { it.isNotBlank() })
            is IndentedCodeBlock -> out += CodeBlock(n.literal.trimEnd('\n'))
            is HtmlBlock -> {
                val t = n.literal.replace(Regex("<[^>]+>"), "").trim()
                if (t.isNotEmpty()) out += Para(listOf(Run(t)), quote = quote)
            }
            is ThematicBreak -> out += Rule
            is TableBlock -> out += table(n)
            else -> blocks(n, quote, level, out)
        }
    }

    private fun list(n: Node, quote: Int, level: Int, out: MutableList<Block>) {
        if (n is OrderedList) {
            var i = n.markerStartNumber ?: 1
            val delim = n.markerDelimiter ?: "."
            for (item in kids(n)) listItem(item, quote, level, out, "${i++}$delim")
        } else for (item in kids(n)) listItem(item, quote, level, out, listOf("•", "◦", "▪")[level % 3])
    }

    private fun listItem(item: Node, quote: Int, level: Int, out: MutableList<Block>, marker: String) {
        var first = true
        for (n in kids(item)) {
            if (first && n is Paragraph) {
                var runs = inline(n)
                var mk = marker
                val t = runs.firstOrNull()?.text
                // Lista zadataka: "[ ] " / "[x] "
                if (t != null && (t.startsWith("[ ] ") || t.startsWith("[x] ") || t.startsWith("[X] "))) {
                    mk = if (t[1] == ' ') "☐" else "☑"
                    runs = listOf(runs.first().copy(text = t.substring(4))) + runs.drop(1)
                }
                out += Para(runs, quote = quote, list = ListMark(level, mk))
            } else block(n, quote, level + 1, out)
            first = false
        }
        if (first) out += Para(emptyList(), quote = quote, list = ListMark(level, marker))
    }

    private fun table(t: TableBlock): Table {
        val rows = ArrayList<List<TableCell>>()
        for (sec in kids(t)) {
            val header = sec is TableHead
            if (sec !is TableHead && sec !is TableBody) continue
            for (r in kids(sec)) if (r is TableRow) rows += kids(r).filterIsInstance<MdCell>().map { c ->
                val align = when (c.alignment) { MdCell.Alignment.CENTER -> Align.CENTER; MdCell.Alignment.RIGHT -> Align.END; else -> Align.START }
                TableCell(listOf(Para(inline(c), align = align)), header = header)
            }.toList()
        }
        return Table(rows)
    }

    private data class F(val bold: Boolean = false, val italic: Boolean = false, val strike: Boolean = false, val link: String? = null)

    private fun inline(n: Node): List<Run> {
        val out = ArrayList<Run>()
        fun walk(p: Node, f: F) {
            for (k in kids(p)) when (k) {
                is Text -> out += Run(k.literal, f.bold, f.italic, strike = f.strike, link = f.link, underline = f.link != null, color = if (f.link != null) 0xFF1A5FB4.toInt() else null)
                is Code -> out += Run(k.literal, f.bold, f.italic, code = true, link = f.link)
                is Emphasis -> walk(k, f.copy(italic = true))
                is StrongEmphasis -> walk(k, f.copy(bold = true))
                is Strikethrough -> walk(k, f.copy(strike = true))
                is Link -> walk(k, f.copy(link = k.destination))
                is Image -> {
                    val alt = buildString { kids(k).forEach { if (it is Text) append(it.literal) } }
                    out += Run("[🖼 ${alt.ifBlank { k.destination.substringAfterLast('/') }}]", italic = true, color = 0xFF6B7280.toInt())
                }
                is SoftLineBreak -> out += Run(" ")
                is HardLineBreak -> out += Run("\n")
                is HtmlInline -> if (k.literal.equals("<br>", true) || k.literal.equals("<br/>", true) || k.literal.equals("<br />", true)) out += Run("\n")
                else -> walk(k, f)
            }
        }
        walk(n, F())
        return out
    }
}
