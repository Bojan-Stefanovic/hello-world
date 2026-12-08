package com.docview.formats

import com.docview.model.Align
import com.docview.model.Deck
import com.docview.model.ListMark
import com.docview.model.Para
import com.docview.model.Run
import com.docview.model.Shape
import com.docview.model.Slide
import com.docview.model.VAnchor
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import java.io.File

/**
 * Stari PowerPoint (.ppt, 97–2003). Sopstveni čitač zapisa (POI HSLF koristi java.awt koji Android nema):
 * prati se direktorijum trajnih objekata do slajdova, iz crteža (Escher) se čitaju oblici, tekst i slike.
 */
object PptReader {
    private const val UNITS_PER_PT = 8f   // "master units": 576 po inču

    private class Rec(val type: Int, val inst: Int, val ver: Int, val start: Int, val len: Int) {
        val body get() = start + 8
        val end get() = start + 8 + len
        val container get() = ver == 0xF
    }

    private class Buf(val b: ByteArray) {
        fun u8(o: Int) = b[o].toInt() and 0xFF
        fun u16(o: Int) = u8(o) or (u8(o + 1) shl 8)
        fun s16(o: Int) = u16(o).toShort().toInt()
        fun s32(o: Int) = u16(o) or (u16(o + 2) shl 16)
        fun rec(o: Int): Rec? {
            if (o < 0 || o + 8 > b.size) return null
            val vi = u16(o)
            val len = s32(o + 4)
            if (len < 0 || o + 8 + len > b.size) return null
            return Rec(u16(o + 2), vi shr 4, vi and 0xF, o, len)
        }
        fun kids(r: Rec): List<Rec> {
            val out = ArrayList<Rec>(); var o = r.body
            while (o + 8 <= r.end) { val k = rec(o) ?: break; out += k; o = k.end }
            return out
        }
        fun find(r: Rec, type: Int): Rec? = kids(r).firstOrNull { it.type == type }
        fun deep(r: Rec, type: Int, out: MutableList<Rec> = ArrayList()): List<Rec> {
            for (k in kids(r)) { if (k.type == type) out += k; if (k.container) deep(k, type, out) }
            return out
        }
    }

    /** Tekst jednog tekstualnog polja: vrsta (TextHeaderAtom), znakovi i (ako postoji) stil. */
    private class TextRec(val kind: Int, val text: String, val style: Rec?)

    private class Ctx(val d: Buf, val pics: Buf?, val persist: Map<Int, Int>) {
        /** Identifikator matrice/beleški (iz SlideAtom) → trajni id. */
        val masterIds = HashMap<Int, Int>()
        val notesIds = HashMap<Int, Int>()
        val blips = ArrayList<Pair<Int, Rec?>>()  // (foDelay, ugrađen blip)
        val images = LinkedHashMap<String, ByteArray>()
        fun at(id: Int): Rec? = persist[id]?.let { d.rec(it) }
    }

    fun read(file: File): Deck {
        POIFSFileSystem(file, true).use { fs ->
            val root = fs.root
            if (!root.hasEntry("PowerPoint Document")) error("no PowerPoint Document")
            if (root.hasEntry("EncryptedSummary")) throw SecurityException("encrypted")
            val doc = Buf(root.createDocumentInputStream("PowerPoint Document").use { it.readBytes() })
            val pics = if (root.hasEntry("Pictures")) Buf(root.createDocumentInputStream("Pictures").use { it.readBytes() }) else null
            val currentEdit = if (root.hasEntry("Current User")) root.createDocumentInputStream("Current User").use { s ->
                val b = s.readBytes(); if (b.size >= 20) Buf(b).s32(16) else -1
            } else -1
            return parse(doc, pics, currentEdit)
        }
    }

    private fun parse(d: Buf, pics: Buf?, currentEdit: Int): Deck {
        // Lanac izmena (UserEditAtom) → direktorijum (PersistDirectoryAtom): id → pomeraj.
        val persist = HashMap<Int, Int>()
        var edit = d.rec(currentEdit)?.takeIf { it.type == 4085 } ?: lastUserEdit(d)
        var docRef = -1; var guard = 0
        while (edit != null && guard++ < 100) {
            val o = edit.body
            if (docRef < 0) docRef = d.s32(o + 16)
            d.rec(d.s32(o + 12))?.takeIf { it.type == 6002 }?.let { pd ->
                var p = pd.body
                while (p + 4 <= pd.end) {
                    val h = d.s32(p); val id0 = h and 0xFFFFF; val n = (h ushr 20) and 0xFFF; p += 4
                    for (i in 0 until n) { if (p + 4 > pd.end) break; persist.putIfAbsent(id0 + i, d.s32(p)); p += 4 }
                }
            }
            val last = d.s32(o + 8)
            edit = if (last > 0) d.rec(last)?.takeIf { it.type == 4085 } else null
        }
        val ctx = Ctx(d, pics, persist)
        val document = ctx.at(docRef)?.takeIf { it.type == 1000 } ?: error("no document")

        var wPt = 720f; var hPt = 540f
        d.find(document, 1001)?.let { a -> wPt = d.s32(a.body) / UNITS_PER_PT; hPt = d.s32(a.body + 4) / UNITS_PER_PT }
        d.find(document, 1035)?.let { g -> d.deep(g, 0xF007).forEach { bse -> ctx.blips += d.s32(bse.body + 28) to (if (bse.len > 36) d.rec(bse.body + 36 + d.u8(bse.body + 33)) else null) } }

        for (l in d.kids(document).filter { it.type == 4080 && (it.inst == 1 || it.inst == 2) })
            for (a in d.kids(l)) if (a.type == 1011) (if (l.inst == 1) ctx.masterIds else ctx.notesIds)[d.s32(a.body + 12)] = d.s32(a.body)

        // SlideListWithText (instance 0): redosled slajdova i tekst mesta za tekst.
        val slides = ArrayList<Slide>()
        val list = d.kids(document).firstOrNull { it.type == 4080 && it.inst == 0 }
        var current: Int? = null; var texts = ArrayList<TextRec>()
        val order = ArrayList<Pair<Int, List<TextRec>>>()
        if (list != null) {
            var kind = 4; var text: String? = null
            fun flush() { text?.let { texts += TextRec(kind, it, null) }; text = null }
            for (r in d.kids(list)) when (r.type) {
                1011 -> { flush(); current?.let { order += it to texts }; current = d.s32(r.body); texts = ArrayList() }
                3999 -> { flush(); kind = d.s32(r.body) }
                4000 -> { flush(); text = utf16(d, r) }
                4008 -> { flush(); text = latin1(d, r) }
                4001 -> { text?.let { texts += TextRec(kind, it, r) }; text = null }
            }
            flush(); current?.let { order += it to texts }
        }
        for ((ref, slideTexts) in order) slides += runCatching { slide(ctx, ref, slideTexts, wPt, hPt) }.getOrElse { Slide(emptyList()) }
        return Deck(wPt, hPt, slides, ctx.images)
    }

    private fun lastUserEdit(d: Buf): Rec? {
        var o = 0; var last: Rec? = null
        while (true) { val r = d.rec(o) ?: break; if (r.type == 4085) last = r; o = r.end }
        return last
    }

    private fun utf16(d: Buf, r: Rec) = String(d.b, r.body, r.len, Charsets.UTF_16LE)
    private fun latin1(d: Buf, r: Rec) = String(d.b, r.body, r.len, Charsets.ISO_8859_1)

    // ---------------- slajd ----------------

    private class Scheme(val c: IntArray) { operator fun get(i: Int) = c.getOrElse(i) { 0xFF000000.toInt() } }

    private fun scheme(d: Buf, container: Rec?): Scheme? {
        val a = container?.let { c -> d.kids(c).firstOrNull { it.type == 2032 && it.inst == 1 } } ?: return null
        return Scheme(IntArray(8) { i -> val o = a.body + i * 4; (0xFF shl 24) or (d.u8(o) shl 16) or (d.u8(o + 1) shl 8) or d.u8(o + 2) })
    }

    private fun slide(ctx: Ctx, ref: Int, texts: List<TextRec>, wPt: Float, hPt: Float): Slide {
        val d = ctx.d
        val sr = ctx.at(ref)?.takeIf { it.type == 1006 } ?: return Slide(emptyList())
        val atom = d.find(sr, 1007)
        val flags = atom?.let { d.u16(it.body + 20) } ?: 7
        val master = atom?.let { a -> val id = d.s32(a.body + 12); ctx.at(ctx.masterIds[id] ?: id) }?.takeIf { it.type == 1016 || it.type == 1006 }
        val sch = (if (flags and 2 == 0) scheme(d, sr) else null) ?: scheme(d, master) ?: Scheme(intArrayOf(-1, 0xFF000000.toInt(), 0xFF808080.toInt(), 0xFF000000.toInt(), 0xFFBBE0E3.toInt(), 0xFF333399.toInt(), 0xFF009999.toInt(), 0xFF99CC00.toInt()))
        val out = ArrayList<Shape>()
        val g = G(ctx, sch, wPt * UNITS_PER_PT, hPt * UNITS_PER_PT)

        val bgFrom = if (flags and 4 == 0) sr else master
        var background = g.background(bgFrom) ?: g.background(master) ?: sch[0]
        if (flags and 1 != 0 && master != null) g.drawing(master, emptyList(), decor = true, out)
        g.drawing(sr, texts, decor = false, out)

        val notes = atom?.let { a -> val id = d.s32(a.body + 16); ctx.notesIds[id]?.let { ctx.at(it) } }?.takeIf { it.type == 1008 }?.let { n ->
            d.find(n, 1036)?.let { pd -> d.deep(pd, 0xF00D).flatMap { tb -> textsOf(d, tb) }.filter { it.kind == 2 }.joinToString("\n") { it.text.replace('\r', '\n').replace('\u000b', '\n') } }
        } ?: ""
        if (background == -1) background = 0xFFFFFFFF.toInt()
        return Slide(out, background, notes.trim())
    }

    private fun textsOf(d: Buf, box: Rec): List<TextRec> {
        val out = ArrayList<TextRec>(); var kind = 4; var text: String? = null
        for (r in d.kids(box)) when (r.type) {
            3999 -> { text?.let { out += TextRec(kind, it, null) }; text = null; kind = d.s32(r.body) }
            4000 -> text = utf16(d, r)
            4008 -> text = latin1(d, r)
            4001 -> { text?.let { out += TextRec(kind, it, r) }; text = null }
        }
        text?.let { out += TextRec(kind, it, null) }
        return out
    }

    /** Crtanje: Escher stablo jednog slajda. */
    private class G(val ctx: Ctx, val sch: Scheme, val w: Float, val h: Float) {
        val d = ctx.d

        fun background(container: Rec?): Int? {
            val dg = container?.let { d.find(it, 1036) }?.let { d.deep(it, 0xF002).firstOrNull() } ?: return null
            val bgSp = d.kids(dg).firstOrNull { it.type == 0xF004 } ?: return null
            val o = opt(bgSp)
            if (o.filled == false) return null
            return o.fill
        }

        fun drawing(container: Rec, texts: List<TextRec>, decor: Boolean, out: MutableList<Shape>) {
            val dg = d.find(container, 1036)?.let { d.deep(it, 0xF002).firstOrNull() } ?: return
            val top = d.kids(dg).firstOrNull { it.type == 0xF003 } ?: return
            group(top, texts, decor, null, out)
        }

        /** Pravougaonik u master jedinicama (levo, gore, desno, dole). */
        class R(val l: Float, val t: Float, val r: Float, val b: Float)

        private fun group(gr: Rec, texts: List<TextRec>, decor: Boolean, map: ((R) -> R)?, out: MutableList<Shape>) {
            val kids = d.kids(gr)
            var childMap = map
            kids.firstOrNull()?.takeIf { it.type == 0xF004 }?.let { gsp ->
                val fspgr = d.find(gsp, 0xF009)
                val anchor = anchor(gsp)?.let { a -> map?.invoke(a) ?: a }
                if (fspgr != null && anchor != null) {
                    val src = R(d.s32(fspgr.body).toFloat(), d.s32(fspgr.body + 4).toFloat(), d.s32(fspgr.body + 8).toFloat(), d.s32(fspgr.body + 12).toFloat())
                    val sx = if (src.r != src.l) (anchor.r - anchor.l) / (src.r - src.l) else 1f
                    val sy = if (src.b != src.t) (anchor.b - anchor.t) / (src.b - src.t) else 1f
                    childMap = { c -> R(anchor.l + (c.l - src.l) * sx, anchor.t + (c.t - src.t) * sy, anchor.l + (c.r - src.l) * sx, anchor.t + (c.b - src.t) * sy) }
                }
            }
            for ((i, k) in kids.withIndex()) {
                if (i == 0 && k.type == 0xF004 && d.find(k, 0xF009) != null) continue
                runCatching {
                    when (k.type) {
                        0xF003 -> group(k, texts, decor, childMap, out)
                        0xF004 -> shape(k, texts, decor, childMap, out)
                    }
                }
            }
        }

        private fun anchor(sp: Rec): R? {
            d.find(sp, 0xF010)?.let { a ->
                return if (a.len >= 16) R(d.s32(a.body + 4).toFloat(), d.s32(a.body).toFloat(), d.s32(a.body + 8).toFloat(), d.s32(a.body + 12).toFloat())
                else R(d.s16(a.body + 2).toFloat(), d.s16(a.body).toFloat(), d.s16(a.body + 4).toFloat(), d.s16(a.body + 6).toFloat())
            }
            d.find(sp, 0xF00F)?.let { a -> return R(d.s32(a.body).toFloat(), d.s32(a.body + 4).toFloat(), d.s32(a.body + 8).toFloat(), d.s32(a.body + 12).toFloat()) }
            return null
        }

        class Opt(val fill: Int?, val filled: Boolean?, val line: Int?, val lined: Boolean?, val pib: Int?, val rotation: Float)

        private fun color(v: Int): Int? {
            val flags = (v ushr 24) and 0xFF
            if (flags and 0x10 != 0) return null
            return if (flags and 0x08 != 0) sch[v and 0xFF]
            else (0xFF shl 24) or ((v and 0xFF) shl 16) or (((v shr 8) and 0xFF) shl 8) or ((v shr 16) and 0xFF)
        }

        fun opt(sp: Rec): Opt {
            var fill: Int? = null; var filled: Boolean? = null; var line: Int? = null; var lined: Boolean? = null; var pib: Int? = null; var rot = 0f
            d.kids(sp).filter { it.type == 0xF00B }.forEach { o ->
                for (i in 0 until o.inst) {
                    val p = o.body + i * 6; if (p + 6 > o.end) break
                    val id = d.u16(p) and 0x3FFF; val v = d.s32(p + 2)
                    when (id) {
                        0x0004 -> rot = (v shr 16) + (v and 0xFFFF) / 65536f
                        0x0104 -> pib = v
                        0x0181 -> fill = color(v)
                        0x01BF -> if (v and 0x100000 != 0) filled = v and 0x10 != 0
                        0x01C0 -> line = color(v)
                        0x01FF -> if (v and 0x80000 != 0) lined = v and 0x08 != 0
                    }
                }
            }
            return Opt(fill, filled, line, lined, pib, rot)
        }

        private fun shape(sp: Rec, texts: List<TextRec>, decor: Boolean, map: ((R) -> R)?, out: MutableList<Shape>) {
            val fsp = d.find(sp, 0xF00A) ?: return
            val shapeFlags = d.s32(fsp.body + 4)
            if (shapeFlags and 0x400 != 0) return  // pozadina
            val type = fsp.inst
            val client = d.find(sp, 0xF011)
            val placeholder = client?.let { c -> d.deep(c, 3011).firstOrNull() }
            if (decor && placeholder != null) return
            val a0 = anchor(sp) ?: return
            val a = map?.invoke(a0) ?: a0
            val o = opt(sp)

            val box = d.find(sp, 0xF00D)
            val boxTexts = box?.let { b ->
                d.find(b, 3998)?.let { ref -> listOfNotNull(texts.getOrNull(d.s32(ref.body))) } ?: textsOf(d, b)
            }.orEmpty()
            val paras = boxTexts.flatMap { paragraphs(it) }
            val hasText = paras.any { it.plain().isNotBlank() }

            val image = o.pib?.let { blip(it) }
            val fill = if (o.filled == false || type == 202 || image != null) null else o.fill
            val line = if (o.lined == false || type == 202 || o.line == null) null else o.line
            if (image == null && fill == null && line == null && !hasText) return
            val kind = boxTexts.firstOrNull()?.kind
            out += Shape(
                a.l / w, a.t / h, (a.r - a.l) / w, (a.b - a.t) / h,
                fill = fill, line = line, ellipse = type == 3,
                text = if (hasText) paras else emptyList(),
                anchor = if (kind == 0 || kind == 6) VAnchor.CENTER else VAnchor.TOP,
                image = image, rotation = o.rotation,
            )
        }

        private fun blip(pib: Int): String? {
            val (off, embedded) = ctx.blips.getOrNull(pib - 1) ?: return null
            val key = "ppt-blip-$pib"
            if (key in ctx.images) return key
            val (buf, r) = if (embedded != null) d to embedded else ctx.pics?.let { p -> p.rec(off)?.let { p to it } } ?: return null
            val uids = when (r.inst) { 0x46B, 0x6E3, 0x6E1, 0x7A9, 0x6E5 -> 2; else -> 1 }
            val start = r.body + 16 * uids + 1
            if (start >= r.end) return null
            var bytes = buf.b.copyOfRange(start, r.end)
            when (r.type) {
                0xF01D, 0xF02A, 0xF01E -> {}
                0xF01F -> bytes = bmp(bytes)
                else -> return null   // EMF/WMF/PICT/TIFF se ne prikazuju
            }
            ctx.images[key] = bytes
            return key
        }

        /** DIB → BMP: dodaje se zaglavlje fajla. */
        private fun bmp(dib: ByteArray): ByteArray {
            val b = Buf(dib)
            val hdr = b.s32(0); val bits = b.u16(14); val colors = b.s32(32).let { if (it == 0 && bits <= 8) 1 shl bits else it }
            val dataOff = 14 + hdr + colors * 4
            val total = 14 + dib.size
            val h = byteArrayOf('B'.code.toByte(), 'M'.code.toByte(), total.toByte(), (total shr 8).toByte(), (total shr 16).toByte(), (total shr 24).toByte(), 0, 0, 0, 0,
                dataOff.toByte(), (dataOff shr 8).toByte(), (dataOff shr 16).toByte(), (dataOff shr 24).toByte())
            return h + dib
        }

        // ---------------- tekst i stil ----------------

        private class PRun(val count: Int, val level: Int, val bullet: Boolean?, val bulletChar: Char?, val align: Int?)
        private class CRun(val count: Int, val bold: Boolean?, val italic: Boolean?, val underline: Boolean?, val size: Int?, val color: Int?)

        private fun style(r: Rec?, len: Int): Pair<List<PRun>, List<CRun>> {
            r ?: return emptyList<PRun>() to emptyList()
            val ps = ArrayList<PRun>(); val cs = ArrayList<CRun>()
            var p = r.body; var covered = 0
            try {
                while (covered < len + 1 && p + 10 <= r.end) {
                    val count = d.s32(p); val lvl = d.u16(p + 4); val m = d.s32(p + 6); p += 10
                    var bullet: Boolean? = null; var ch: Char? = null; var align: Int? = null
                    if (m and 0xF != 0) { val f = d.u16(p); if (m and 1 != 0) bullet = f and 1 != 0; p += 2 }
                    if (m and 0x80 != 0) { ch = d.u16(p).toChar(); p += 2 }
                    if (m and 0x10 != 0) p += 2
                    if (m and 0x40 != 0) p += 2
                    if (m and 0x20 != 0) p += 4
                    if (m and 0x800 != 0) { align = d.u16(p); p += 2 }
                    if (m and 0x1000 != 0) p += 2
                    if (m and 0x2000 != 0) p += 2
                    if (m and 0x4000 != 0) p += 2
                    if (m and 0x100 != 0) p += 2
                    if (m and 0x400 != 0) p += 2
                    if (m and 0x8000 != 0) p += 2
                    if (m and 0x100000 != 0) { val n = d.u16(p); p += 2 + n * 4 }
                    if (m and 0x10000 != 0) p += 2
                    if (m and 0xE0000 != 0) p += 2
                    if (m and 0x200000 != 0) p += 2
                    ps += PRun(count, lvl, bullet, ch, align); covered += count
                }
                covered = 0
                while (covered < len + 1 && p + 8 <= r.end) {
                    val count = d.s32(p); val m = d.s32(p + 4); p += 8
                    var bold: Boolean? = null; var italic: Boolean? = null; var under: Boolean? = null; var size: Int? = null; var color: Int? = null
                    if (m and 0xFFFF != 0) { val f = d.u16(p); if (m and 1 != 0) bold = f and 1 != 0; if (m and 2 != 0) italic = f and 2 != 0; if (m and 4 != 0) under = f and 4 != 0; p += 2 }
                    if (m and 0x10000 != 0) p += 2
                    if (m and 0x200000 != 0) p += 2
                    if (m and 0x400000 != 0) p += 2
                    if (m and 0x800000 != 0) p += 2
                    if (m and 0x20000 != 0) { size = d.u16(p); p += 2 }
                    if (m and 0x40000 != 0) {
                        val v = d.s32(p); p += 4
                        val idx = (v ushr 24) and 0xFF
                        color = if (idx == 0xFE) (0xFF shl 24) or ((v and 0xFF) shl 16) or (((v shr 8) and 0xFF) shl 8) or ((v shr 16) and 0xFF) else if (idx < 8) sch[idx] else null
                    }
                    if (m and 0x80000 != 0) p += 2
                    cs += CRun(count, bold, italic, under, size, color); covered += count
                }
            } catch (_: Exception) {}
            return ps to cs
        }

        fun paragraphs(t: TextRec): List<Para> {
            val text = t.text
            val (ps, cs) = style(t.style, text.length)
            val title = t.kind == 0 || t.kind == 6
            val body = t.kind == 1 || t.kind == 7 || t.kind == 8
            val defColor = if (title) sch[3] else sch[1]
            // Raspodela stila po znakovima.
            fun <T> at(runs: List<T>, count: (T) -> Int, pos: Int): T? { var c = 0; for (r in runs) { c += count(r); if (pos < c) return r }; return runs.lastOrNull() }
            val out = ArrayList<Para>()
            var start = 0
            for (line in text.split('\r')) {
                val pr = at(ps, { it.count }, start)
                val lvl = (pr?.level ?: 0).coerceIn(0, 4)
                val runs = ArrayList<Run>()
                var i = 0
                while (i < line.length) {
                    val cr = at(cs, { it.count }, start + i)
                    var j = i + 1
                    while (j < line.length && at(cs, { it.count }, start + j) === cr) j++
                    val size = cr?.size?.toFloat() ?: if (title) 40f else if (body) (28f - lvl * 4f).coerceAtLeast(14f) else 18f
                    runs += Run(line.substring(i, j).replace('\u000b', '\n'), bold = cr?.bold ?: false, italic = cr?.italic ?: false,
                        underline = cr?.underline ?: false, color = cr?.color ?: defColor, sizePt = size)
                    i = j
                }
                val bullet = pr?.bullet ?: body
                val ch = pr?.bulletChar?.takeIf { it.code > 32 }?.let { c -> if (c.code in 0xF000..0xF0FF || c.code < 0x2000 && !c.isLetterOrDigit() && c != '-' ) "•" else c.toString() } ?: "•"
                out += Para(
                    runs,
                    align = when (pr?.align) { 1 -> Align.CENTER; 2 -> Align.END; 3 -> Align.JUSTIFY; else -> if (t.kind == 6 || t.kind == 5) Align.CENTER else Align.START },
                    list = if (bullet && line.isNotBlank()) ListMark(lvl, ch) else null,
                )
                start += line.length + 1
            }
            return out
        }
    }
}
