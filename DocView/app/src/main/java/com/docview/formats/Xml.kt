package com.docview.formats

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory

/**
 * Mali XML stablo: čvor sa imenom (bez prefiksa), atributima i decom; tekst je dete sa imenom "#text"
 * (redosled teksta i elemenata se čuva). Atributi su pod lokalnim imenom; atributi iz prostora
 * "relationships" su pod "r:ime" (npr. r:id, r:embed), a xlink pod "xlink:ime".
 */
class XNode(val name: String, val attrs: Map<String, String>) {
    val children = ArrayList<XNode>(2)
    var value: String = ""      // samo za "#text"

    fun attr(n: String): String? = attrs[n]
    fun child(n: String): XNode? = children.firstOrNull { it.name == n }
    fun kids(n: String): List<XNode> = children.filter { it.name == n }
    fun elements(): List<XNode> = children.filter { it.name != TEXT }
    fun path(vararg names: String): XNode? { var c: XNode? = this; for (n in names) c = c?.child(n); return c }

    /** Svi potomci sa datim imenom (dubinski, redom). */
    fun find(n: String): List<XNode> { val out = ArrayList<XNode>(); collect(n, out); return out }
    private fun collect(n: String, out: MutableList<XNode>) { for (c in children) { if (c.name == n) out += c; c.collect(n, out) } }

    /** Ceo tekst ispod čvora. */
    fun text(): String = if (name == TEXT) value else buildString { appendText(this) }
    private fun appendText(sb: StringBuilder) { for (c in children) if (c.name == TEXT) sb.append(c.value) else c.appendText(sb) }

    companion object { const val TEXT = "#text" }
}

object Xml {
    private const val REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val XLINK_NS = "http://www.w3.org/1999/xlink"

    fun factory(): SAXParserFactory = SAXParserFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
    }

    fun attrKey(uri: String?, local: String, qName: String): String = when (uri) {
        REL_NS -> "r:$local"
        XLINK_NS -> "xlink:$local"
        else -> local.ifEmpty { qName.substringAfter(':') }
    }

    fun parse(input: InputStream): XNode {
        val root = XNode("#root", emptyMap())
        val stack = ArrayList<XNode>().apply { add(root) }
        val handler = object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String, qName: String, a: Attributes) {
                val m = HashMap<String, String>(a.length * 2)
                for (i in 0 until a.length) m[attrKey(a.getURI(i), a.getLocalName(i), a.getQName(i))] = a.getValue(i)
                val n = XNode(localName.ifEmpty { qName.substringAfter(':') }, m)
                stack.last().children += n; stack += n
            }
            override fun endElement(uri: String?, localName: String?, qName: String?) { stack.removeAt(stack.size - 1) }
            override fun characters(ch: CharArray, start: Int, length: Int) {
                val top = stack.last(); val last = top.children.lastOrNull()
                if (last != null && last.name == XNode.TEXT) last.value += String(ch, start, length)
                else top.children += XNode(XNode.TEXT, emptyMap()).also { it.value = String(ch, start, length) }
            }
        }
        factory().newSAXParser().parse(InputSource(input), handler)
        return root.elements().firstOrNull() ?: root
    }

    /** SAX nad jednim delom ZIP-a (za velike tabele, bez pravljenja stabla). */
    fun sax(zip: ZipFile, entry: String, handler: DefaultHandler) {
        val e = zip.getEntry(entry) ?: return
        zip.getInputStream(e).use { factory().newSAXParser().parse(InputSource(it), handler) }
    }
}

/** Pomoćne funkcije za ZIP pakete (OOXML, ODF). */
fun ZipFile.has(name: String) = getEntry(name) != null
fun ZipFile.xml(name: String): XNode? = getEntry(name)?.let { e -> getInputStream(e).use { Xml.parse(it) } }
fun ZipFile.bytes(name: String): ByteArray? = getEntry(name)?.let { e -> getInputStream(e).use { it.readBytes() } }

/** Putanja relativna na fajl unutar paketa ("word/document.xml" + "media/a.png" → "word/media/a.png"). */
fun resolvePath(base: String, target: String): String {
    if (target.startsWith("/")) return target.removePrefix("/")
    val parts = base.substringBeforeLast('/', "").split('/').filter { it.isNotEmpty() }.toMutableList()
    for (p in target.split('/')) when (p) {
        ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.size - 1)
        ".", "" -> {}
        else -> parts += p
    }
    return parts.joinToString("/")
}

/** OOXML veze: "word/document.xml" → mapa Id → (puna putanja, tip). */
fun ZipFile.rels(part: String): Map<String, Pair<String, String>> {
    val relsPath = part.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" } + "_rels/" + part.substringAfterLast('/') + ".rels"
    val root = xml(relsPath) ?: return emptyMap()
    return root.kids("Relationship").associate { r ->
        val target = r.attr("Target") ?: ""
        val external = r.attr("TargetMode") == "External"
        (r.attr("Id") ?: "") to ((if (external) target else resolvePath(part, target)) to (r.attr("Type") ?: ""))
    }
}

/** Boja iz heks zapisa ("FF0000", "#FF0000", "FFFF0000") u ARGB, ili null. */
fun hexColor(s: String?): Int? {
    val h = s?.removePrefix("#")?.trim() ?: return null
    return when (h.length) {
        6 -> h.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }
        8 -> h.toLongOrNull(16)?.let { (it or 0xFF000000).toInt() }   // ARGB iz Excela; alfa se ignoriše
        else -> null
    }
}

/** Primeni Office "tint"/osvetljenje (-1..1) na boju. */
fun tint(color: Int, t: Double): Int {
    if (t == 0.0) return color
    fun ch(v: Int) = if (t < 0) (v * (1 + t)).toInt() else (v + (255 - v) * t).toInt()
    val r = ch(color shr 16 and 0xFF); val g = ch(color shr 8 and 0xFF); val b = ch(color and 0xFF)
    return (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
}
