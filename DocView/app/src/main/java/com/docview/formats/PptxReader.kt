package com.docview.formats

import com.docview.model.Align
import com.docview.model.Deck
import com.docview.model.ListMark
import com.docview.model.Para
import com.docview.model.Run
import com.docview.model.Shape
import com.docview.model.Slide
import com.docview.model.Table
import com.docview.model.TableCell
import com.docview.model.VAnchor
import java.util.zip.ZipFile

/**
 * PowerPoint 2007+ (.pptx, .ppsx, .potx). Oblici, slike, tabele i grupe; mesta za tekst (placeholder) nasleđuju
 * položaj i stil iz rasporeda (layout) i matrice (master); boje iz teme.
 */
object PptxReader {
    private const val EMU = 12700f

    private class Part(val path: String, val root: XNode, val rels: Map<String, Pair<String, String>>) {
        fun rel(typeSuffix: String) = rels.values.firstOrNull { it.second.endsWith(typeSuffix) }?.first
        val tree get() = root.path("cSld", "spTree")
    }

    private class Master(val part: Part, val theme: Map<String, Int>, val clrMap: Map<String, String>)

    private class Ctx(val zip: ZipFile, val w: Float, val h: Float, val defaultText: XNode?) {
        val images = LinkedHashMap<String, ByteArray>()
        val parts = HashMap<String, Part?>()
        val masters = HashMap<String, Master>()
        fun part(path: String?): Part? = path?.let { p -> parts.getOrPut(p) { zip.xml(p)?.let { Part(p, it, zip.rels(p)) } } }
    }

    /** Sve što treba za jedan slajd. */
    private class S(val ctx: Ctx, val slide: Part, val layout: Part?, val master: Master?)

    /** Preslikavanje koordinata grupe u koordinate slajda (EMU). */
    private data class Tf(val ox: Float = 0f, val oy: Float = 0f, val sx: Float = 1f, val sy: Float = 1f)

    fun read(zip: ZipFile): Deck {
        val presPath = "ppt/presentation.xml"
        val pres = zip.xml(presPath) ?: error("presentation.xml")
        val rels = zip.rels(presPath)
        val sz = pres.child("sldSz")
        val cx = sz?.attr("cx")?.toFloatOrNull() ?: 9144000f
        val cy = sz?.attr("cy")?.toFloatOrNull() ?: 6858000f
        val ctx = Ctx(zip, cx, cy, pres.child("defaultTextStyle"))
        val slides = pres.child("sldIdLst")?.kids("sldId").orEmpty().mapNotNull { id ->
            val part = ctx.part(rels[id.attr("r:id")]?.first) ?: return@mapNotNull null
            runCatching { slide(part, ctx) }.getOrElse { Slide(emptyList()) }
        }
        return Deck(cx / EMU, cy / EMU, slides, ctx.images)
    }

    private fun master(p: Part, ctx: Ctx): Master = ctx.masters.getOrPut(p.path) {
        val theme = HashMap<String, Int>()
        ctx.part(p.rel("/theme"))?.root?.find("clrScheme")?.firstOrNull()?.elements()?.forEach { c ->
            val e = c.elements().firstOrNull()
            (hexColor(if (e?.name == "srgbClr") e.attr("val") else e?.attr("lastClr")))?.let { theme[c.name] = it }
        }
        Master(p, theme, p.root.child("clrMap")?.attrs ?: emptyMap())
    }

    private fun slide(part: Part, ctx: Ctx): Slide {
        val layout = ctx.part(part.rel("/slideLayout"))
        val masterPart = ctx.part(layout?.rel("/slideMaster"))
        val s = S(ctx, part, layout, masterPart?.let { master(it, ctx) })
        val out = ArrayList<Shape>()

        val bg = background(part, s) ?: background(layout, s) ?: background(masterPart, s)
        bg?.second?.let { out += Shape(0f, 0f, 1f, 1f, image = it) }

        val showMaster = part.root.attr("showMasterSp") != "0"
        if (showMaster && layout?.root?.attr("showMasterSp") != "0" && masterPart != null) tree(masterPart.tree, masterPart, s, Tf(), true, out)
        if (showMaster && layout != null) tree(layout.tree, layout, s, Tf(), true, out)
        tree(part.tree, part, s, Tf(), false, out)

        val notes = ctx.part(part.rel("/notesSlide"))?.let { n ->
            n.tree?.find("sp")?.firstOrNull { it.path("nvSpPr", "nvPr", "ph")?.attr("type") == "body" }
                ?.child("txBody")?.kids("p")?.joinToString("\n") { it.text() }?.trim()
        } ?: ""
        return Slide(out, bg?.first ?: s.master?.let { scheme("bg1", s) } ?: WHITE, notes)
    }

    // ---------------- boje ----------------

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    private fun scheme(name: String?, s: S): Int? {
        name ?: return null
        val m = s.master ?: return null
        val key = when (name) {
            "bg1", "tx1", "bg2", "tx2" -> m.clrMap[name] ?: mapOf("bg1" to "lt1", "tx1" to "dk1", "bg2" to "lt2", "tx2" to "dk2")[name]
            else -> name
        }
        return m.theme[key]
    }

    /** Element boje (srgbClr, schemeClr, ...) sa izmenama (lumMod, lumOff, tint, shade). */
    private fun clr(e: XNode?, s: S, ph: Int? = null): Int? {
        e ?: return null
        val base = when (e.name) {
            "srgbClr" -> hexColor(e.attr("val"))
            "sysClr" -> hexColor(e.attr("lastClr")) ?: if (e.attr("val") == "window") WHITE else BLACK
            "schemeClr" -> if (e.attr("val") == "phClr") ph else scheme(e.attr("val"), s)
            "prstClr" -> preset(e.attr("val"))
            "scrgbClr" -> {
                fun p(n: String) = ((e.attr(n)?.toFloatOrNull() ?: 0f) / 100000f * 255f).toInt().coerceIn(0, 255)
                (0xFF shl 24) or (p("r") shl 16) or (p("g") shl 8) or p("b")
            }
            else -> null
        } ?: return null
        var c: Int = base
        var mod = 1f; var off = 0f
        for (m in e.elements()) {
            val v = (m.attr("val")?.toFloatOrNull() ?: continue) / 100000f
            when (m.name) {
                "lumMod" -> mod = v
                "lumOff" -> off = v
                "tint" -> c = tint(c, (1.0 - v))
                "shade" -> c = tint(c, -(1.0 - v))
            }
        }
        if (mod != 1f || off != 0f) c = lum(c, mod, off)
        return c
    }

    private fun preset(n: String?): Int? = when (n) {
        "black" -> BLACK; "white" -> WHITE; "red" -> 0xFFFF0000.toInt(); "green" -> 0xFF008000.toInt()
        "blue" -> 0xFF0000FF.toInt(); "yellow" -> 0xFFFFFF00.toInt(); "gray", "grey" -> 0xFF808080.toInt()
        "orange" -> 0xFFFFA500.toInt(); "darkBlue" -> 0xFF00008B.toInt(); "darkRed" -> 0xFF8B0000.toInt()
        else -> null
    }

    /** Osvetljenje u HSL prostoru (kao PowerPoint). */
    fun lum(c: Int, mod: Float, off: Float): Int {
        val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
        val max = maxOf(r, g, b); val min = minOf(r, g, b)
        var h = 0f; var sat = 0f; var l = (max + min) / 2
        if (max != min) {
            val d = max - min
            sat = if (l > 0.5f) d / (2 - max - min) else d / (max + min)
            h = when (max) { r -> (g - b) / d + (if (g < b) 6 else 0); g -> (b - r) / d + 2; else -> (r - g) / d + 4 } / 6
        }
        l = (l * mod + off).coerceIn(0f, 1f)
        fun hue(p: Float, q: Float, t0: Float): Float {
            var t = t0; if (t < 0) t += 1; if (t > 1) t -= 1
            return when { t < 1f / 6 -> p + (q - p) * 6 * t; t < 0.5f -> q; t < 2f / 3 -> p + (q - p) * (2f / 3 - t) * 6; else -> p }
        }
        val (rr, gg, bb) = if (sat == 0f) Triple(l, l, l) else {
            val q = if (l < 0.5f) l * (1 + sat) else l + sat - l * sat; val p = 2 * l - q
            Triple(hue(p, q, h + 1f / 3), hue(p, q, h), hue(p, q, h - 1f / 3))
        }
        return (0xFF shl 24) or ((rr * 255).toInt().coerceIn(0, 255) shl 16) or ((gg * 255).toInt().coerceIn(0, 255) shl 8) or (bb * 255).toInt().coerceIn(0, 255)
    }

    private class Fill(val color: Int?, val image: String?)

    /** Popuna iz spPr/bgPr/tcPr: null = nije zadata; Fill(null, null) = bez popune. */
    private fun fill(pr: XNode?, part: Part, s: S): Fill? {
        pr ?: return null
        pr.child("noFill")?.let { return Fill(null, null) }
        pr.child("solidFill")?.let { return Fill(clr(it.elements().firstOrNull(), s), null) }
        pr.child("gradFill")?.let { g ->
            val stops = g.child("gsLst")?.kids("gs").orEmpty()
            return Fill(clr(stops.getOrNull(stops.size / 2)?.elements()?.firstOrNull() ?: stops.firstOrNull()?.elements()?.firstOrNull(), s), null)
        }
        pr.child("blipFill")?.let { return Fill(null, image(it, part, s)) }
        pr.child("pattFill")?.let { return Fill(clr(it.child("fgClr")?.elements()?.firstOrNull(), s), null) }
        return null
    }

    private fun image(blipFill: XNode?, part: Part, s: S): String? {
        val id = blipFill?.child("blip")?.attr("r:embed") ?: return null
        val path = part.rels[id]?.first ?: return null
        val ext = path.substringAfterLast('.').lowercase()
        if (ext in setOf("emf", "wmf", "tif", "tiff")) return null
        if (path !in s.ctx.images) s.ctx.zip.bytes(path)?.let { s.ctx.images[path] = it } ?: return null
        return path
    }

    private fun background(p: Part?, s: S): Pair<Int?, String?>? {
        val bg = p?.root?.path("cSld", "bg") ?: return null
        bg.child("bgPr")?.let { pr -> fill(pr, p, s)?.let { return it.color to it.image } }
        bg.child("bgRef")?.let { r -> return clr(r.elements().firstOrNull(), s) to null }
        return null
    }

    // ---------------- oblici ----------------

    private fun tree(t: XNode?, part: Part, s: S, tf: Tf, decorOnly: Boolean, out: MutableList<Shape>) {
        t ?: return
        for (n in t.elements()) runCatching {
            when (n.name) {
                "sp", "cxnSp", "pic" -> shape(n, part, s, tf, decorOnly, out)
                "grpSp" -> {
                    if (n.path("nvGrpSpPr", "cNvPr")?.attr("hidden") == "1") return@runCatching
                    val x = n.path("grpSpPr", "xfrm")
                    val g = if (x == null) tf else {
                        val (ox, oy) = pt(x.child("off"), "x", "y"); val (ex, ey) = pt(x.child("ext"), "cx", "cy")
                        val (cx, cy) = pt(x.child("chOff"), "x", "y"); val (cex, cey) = pt(x.child("chExt"), "cx", "cy")
                        val kx = if (cex > 0) ex / cex else 1f; val ky = if (cey > 0) ey / cey else 1f
                        Tf(tf.ox + tf.sx * (ox - cx * kx), tf.oy + tf.sy * (oy - cy * ky), tf.sx * kx, tf.sy * ky)
                    }
                    tree(n, part, s, g, decorOnly, out)
                }
                "graphicFrame" -> if (!decorOnly || n.path("nvGraphicFramePr", "nvPr", "ph") == null) frame(n, part, s, tf, out)
                "AlternateContent" -> {
                    val choice = n.child("Fallback") ?: n.child("Choice")
                    tree(choice, part, s, tf, decorOnly, out)
                }
            }
        }
    }

    private fun pt(n: XNode?, a: String, b: String) = (n?.attr(a)?.toFloatOrNull() ?: 0f) to (n?.attr(b)?.toFloatOrNull() ?: 0f)

    private fun phType(ph: XNode) = ph.attr("type") ?: "body"
    private fun phGroup(t: String) = when (t) { "ctrTitle", "title" -> "title"; "subTitle", "obj", "body" -> "body"; else -> t }

    private fun findPh(p: Part?, ph: XNode, byIdx: Boolean): XNode? {
        val all = p?.tree?.elements().orEmpty().filter { it.name == "sp" || it.name == "pic" }
        fun phOf(x: XNode) = (x.child("nvSpPr") ?: x.child("nvPicPr"))?.path("nvPr", "ph")
        val idx = ph.attr("idx"); val type = phType(ph)
        if (byIdx && idx != null) all.firstOrNull { phOf(it)?.attr("idx") == idx }?.let { return it }
        return all.firstOrNull { x -> phOf(x)?.let { phType(it) == type } == true }
            ?: all.firstOrNull { x -> phOf(x)?.let { phGroup(phType(it)) == phGroup(type) } == true }
    }

    private fun shape(n: XNode, part: Part, s: S, tf: Tf, decorOnly: Boolean, out: MutableList<Shape>) {
        val nv = n.child("nvSpPr") ?: n.child("nvCxnSpPr") ?: n.child("nvPicPr")
        if (nv?.child("cNvPr")?.attr("hidden") == "1") return
        val ph = nv?.path("nvPr", "ph")
        if (decorOnly && ph != null) return

        // Lanac nasleđivanja: oblik na slajdu → isti placeholder u rasporedu → u matrici.
        val layoutPh = if (ph != null && part === s.slide) findPh(s.layout, ph, true) else null
        val masterPh = if (ph != null && part !== s.master?.part) {
            val key = layoutPh?.path("nvSpPr", "nvPr", "ph") ?: ph
            findPh(s.master?.part, key, false)
        } else null
        val chain = listOfNotNull(n, layoutPh, masterPh)

        val xfrm = chain.firstNotNullOfOrNull { it.path("spPr", "xfrm")?.takeIf { x -> x.child("off") != null } } ?: return
        val (x0, y0) = pt(xfrm.child("off"), "x", "y"); val (w0, h0) = pt(xfrm.child("ext"), "cx", "cy")
        val x = tf.ox + tf.sx * x0; val y = tf.oy + tf.sy * y0; val w = w0 * tf.sx; val h = h0 * tf.sy
        val rot = (xfrm.attr("rot")?.toFloatOrNull() ?: 0f) / 60000f

        val style = n.child("style")
        val spPr = n.child("spPr")
        val f = chain.firstNotNullOfOrNull { fill(it.child("spPr"), part, s) }
        val styleFill = style?.child("fillRef")?.takeIf { (it.attr("idx")?.toIntOrNull() ?: 0) > 0 }?.let { clr(it.elements().firstOrNull(), s) }
        val fillColor = if (f != null) f.color else styleFill
        val ln = spPr?.child("ln")
        val line = when {
            ln?.child("noFill") != null -> null
            ln?.child("solidFill") != null -> clr(ln.child("solidFill")?.elements()?.firstOrNull(), s)
            else -> style?.child("lnRef")?.takeIf { (it.attr("idx")?.toIntOrNull() ?: 0) > 0 }?.let { clr(it.elements().firstOrNull(), s) }
        }
        val geom = spPr?.path("prstGeom")?.attr("prst")
        val img = if (n.name == "pic") image(n.child("blipFill"), part, s) else f?.image

        val body = n.child("txBody")
        val anchor = chain.firstNotNullOfOrNull { it.path("txBody", "bodyPr")?.attr("anchor") }
        val scale = body?.path("bodyPr", "normAutofit")?.attr("fontScale")?.toFloatOrNull()?.div(100000f) ?: 1f
        val base: XNode? = if (ph == null) s.ctx.defaultText else {
            val styles = s.master?.part?.root?.child("txStyles")
            when (phGroup(phType(ph))) { "title" -> styles?.child("titleStyle"); "body" -> styles?.child("bodyStyle"); else -> styles?.child("otherStyle") }
        }
        val lstStyles = listOfNotNull(body?.child("lstStyle"), layoutPh?.path("txBody", "lstStyle"), masterPh?.path("txBody", "lstStyle"), base)
        val fontColor = style?.child("fontRef")?.let { clr(it.elements().firstOrNull(), s) }
        val paras = if (body != null) paragraphs(body, lstStyles, part, s, scale, fontColor) else emptyList()
        val hasText = paras.any { it.plain().isNotBlank() }

        if (img == null && fillColor == null && line == null && !hasText) return
        out += Shape(
            x / s.ctx.w, y / s.ctx.h, w / s.ctx.w, h / s.ctx.h,
            fill = fillColor, line = line,
            ellipse = geom == "ellipse" || geom == "circle",
            text = if (hasText) paras else emptyList(),
            anchor = when (anchor) { "ctr" -> VAnchor.CENTER; "b" -> VAnchor.BOTTOM; else -> VAnchor.TOP },
            image = img, rotation = rot,
        )
    }

    private fun frame(n: XNode, part: Part, s: S, tf: Tf, out: MutableList<Shape>) {
        val tbl = n.path("graphic", "graphicData", "tbl") ?: return
        val xfrm = n.child("xfrm") ?: return
        val (x0, y0) = pt(xfrm.child("off"), "x", "y"); val (w0, h0) = pt(xfrm.child("ext"), "cx", "cy")
        val firstRow = tbl.child("tblPr")?.attr("firstRow") == "1"
        val levels = listOfNotNull(s.ctx.defaultText)
        val rows = tbl.kids("tr").mapIndexed { ri, tr ->
            tr.kids("tc").filter { it.attr("hMerge") != "1" }.map { tc ->
                val paras = if (tc.attr("vMerge") == "1") emptyList() else tc.child("txBody")?.let { paragraphs(it, levels, part, s, 1f, null) }.orEmpty()
                TableCell(paras, tc.attr("gridSpan")?.toIntOrNull() ?: 1, fill(tc.child("tcPr"), part, s)?.color, header = firstRow && ri == 0)
            }
        }
        out += Shape((tf.ox + tf.sx * x0) / s.ctx.w, (tf.oy + tf.sy * y0) / s.ctx.h, w0 * tf.sx / s.ctx.w, h0 * tf.sy / s.ctx.h, table = Table(rows))
    }

    // ---------------- tekst ----------------

    private fun paragraphs(body: XNode, lstStyles: List<XNode>, part: Part, s: S, scale: Float, fontColor: Int?): List<Para> {
        val counters = IntArray(10)
        val out = ArrayList<Para>()
        for (p in body.kids("p")) {
            val pPr = p.child("pPr")
            val lvl = (pPr?.attr("lvl")?.toIntOrNull() ?: 0).coerceIn(0, 8)
            val chain = listOf(pPr) + lstStyles.map { it.child("lvl${lvl + 1}pPr") }
            fun defR(a: String) = chain.firstNotNullOfOrNull { it?.child("defRPr")?.attr(a) }
            // Redosled: sam pasus i stil liste ovog oblika → boja iz stila oblika (fontRef) → nasleđeno (raspored, matrica, podrazumevano).
            fun chainColor(nodes: List<XNode?>) = nodes.firstNotNullOfOrNull { it?.child("defRPr")?.child("solidFill")?.let { f -> clr(f.elements().firstOrNull(), s) } }
            val own = if (lstStyles.firstOrNull() === body.child("lstStyle")) 2 else 1
            val defColor = chainColor(chain.take(own)) ?: fontColor ?: chainColor(chain.drop(own)) ?: scheme("tx1", s) ?: BLACK
            val defSize = defR("sz")?.toFloatOrNull()?.div(100f) ?: 18f
            val runs = ArrayList<Run>()
            for (e in p.elements()) when (e.name) {
                "r", "fld" -> {
                    val rPr = e.child("rPr")
                    fun a(n: String) = rPr?.attr(n) ?: defR(n)
                    val link = rPr?.child("hlinkClick")?.attr("r:id")?.let { part.rels[it]?.first }
                    val color = rPr?.child("solidFill")?.let { clr(it.elements().firstOrNull(), s) }
                        ?: if (link != null) scheme("hlink", s) ?: defColor else defColor
                    val text = e.child("t")?.text() ?: ""
                    if (text.isEmpty()) continue
                    val caps = a("cap") == "all"
                    runs += Run(
                        if (caps) text.uppercase() else text,
                        bold = a("b") == "1" || a("b") == "true", italic = a("i") == "1" || a("i") == "true",
                        underline = a("u")?.let { it != "none" } == true || link != null,
                        strike = a("strike")?.let { it != "noStrike" } == true,
                        color = color, sizePt = ((a("sz")?.toFloatOrNull()?.div(100f)) ?: defSize) * scale,
                        link = link,
                        highlight = rPr?.child("highlight")?.let { clr(it.elements().firstOrNull(), s) },
                        baseline = (a("baseline")?.toIntOrNull() ?: 0).let { if (it > 0) 1 else if (it < 0) -1 else 0 },
                    )
                }
                "br" -> runs += Run("\n", sizePt = defSize * scale)
            }
            val text = runs.joinToString("") { it.text }
            val bu = chain.firstOrNull { it != null && (it.child("buNone") != null || it.child("buChar") != null || it.child("buAutoNum") != null || it.child("buBlip") != null) }
            for (i in lvl + 1 until counters.size) counters[i] = 0
            val mark = when {
                text.isBlank() || bu == null || bu.child("buNone") != null -> null
                bu.child("buChar") != null -> ListMark(lvl, bu.child("buChar")?.attr("char")?.let(::bulletChar) ?: "•")
                bu.child("buAutoNum") != null -> {
                    val an = bu.child("buAutoNum")!!
                    if (counters[lvl] == 0) counters[lvl] = (an.attr("startAt")?.toIntOrNull() ?: 1) - 1
                    counters[lvl]++
                    ListMark(lvl, autoNum(counters[lvl], an.attr("type") ?: "arabicPeriod"))
                }
                else -> ListMark(lvl, "•")
            }
            if (mark == null || bu?.child("buAutoNum") == null) counters[lvl] = 0
            val marL = chain.firstNotNullOfOrNull { it?.attr("marL")?.toFloatOrNull() }
            out += Para(
                runs,
                align = when (chain.firstNotNullOfOrNull { it?.attr("algn") }) { "ctr" -> Align.CENTER; "r" -> Align.END; "just", "dist" -> Align.JUSTIFY; else -> Align.START },
                list = mark,
                indentPt = if (mark == null) (marL ?: 0f) / EMU else 0f,
            )
        }
        return out
    }

    /** Simboli iz Wingdings fonta koje PowerPoint često koristi za oznake. */
    private fun bulletChar(c: String): String = when (c) {
        "§" -> "▪"; "Ø" -> "➢"; "ü" -> "✓"; "q" -> "❑"; "v" -> "❖"; "Ü" -> "➔"; "n" -> "■"; "l" -> "●"; "o" -> "○"; "" -> "•"
        else -> if (c.firstOrNull()?.let { it.code in 0xF000..0xF0FF } == true) "•" else c
    }

    fun autoNum(n: Int, type: String): String {
        val body = when {
            type.startsWith("alphaLc") -> letters(n).lowercase()
            type.startsWith("alphaUc") -> letters(n)
            type.startsWith("romanLc") -> DocxReader.roman(n).lowercase()
            type.startsWith("romanUc") -> DocxReader.roman(n)
            else -> n.toString()
        }
        return when {
            type.endsWith("ParenBoth") -> "($body)"
            type.endsWith("ParenR") -> "$body)"
            type.endsWith("Plain") -> body
            else -> "$body."
        }
    }

    private fun letters(n: Int): String { var x = n; val sb = StringBuilder(); while (x > 0) { x--; sb.insert(0, 'A' + x % 26); x /= 26 }; return sb.toString() }
}
