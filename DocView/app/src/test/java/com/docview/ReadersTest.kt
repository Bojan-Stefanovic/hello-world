package com.docview

import com.docview.formats.Formats
import com.docview.formats.Kind
import com.docview.formats.TextDecode
import com.docview.formats.NumFmt
import com.docview.model.Content
import com.docview.model.DocContent
import com.docview.model.Para
import com.docview.model.SheetContent
import com.docview.model.SlidesContent
import com.docview.model.Table
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class ReadersTest {
    private fun fx(name: String) = File(javaClass.classLoader!!.getResource("fixtures/$name")!!.toURI())
    private fun open(name: String): Content { val f = fx(name); return Formats.read(f, Formats.detect(f, name), name) }
    private fun text(c: Content) = c.searchUnits().joinToString("\n")

    private fun checkDoc(name: String) {
        val c = open(name) as DocContent
        val all = text(c)
        assertTrue("$name: $all", all.contains("Izveštaj o radu"))
        assertTrue(name, all.contains("podebljan"))
        assertTrue(name, all.contains("šđčćž ŠĐČĆŽ"))
        val h = c.doc.blocks.filterIsInstance<Para>().first { it.plain().contains("Izveštaj") }
        assertEquals(name, 1, h.heading)
        val bold = c.doc.blocks.filterIsInstance<Para>().flatMap { it.runs }.first { it.text.contains("podebljan") }
        assertTrue(name, bold.bold)
        val lists = c.doc.blocks.filterIsInstance<Para>().filter { it.list != null }
        assertTrue("$name lists: $lists", lists.size >= 5)
        assertTrue("$name numbered", lists.any { it.list!!.marker == "2." })
        val t = c.doc.blocks.filterIsInstance<Table>().first()
        assertEquals(name, 3, t.rows.size)
        assertTrue(name, t.plain().contains("R2C3"))
    }

    @Test fun docx() = checkDoc("sample.docx")
    @Test fun doc() = checkDoc("sample.doc")
    @Test fun odt() = checkDoc("sample.odt")

    @Test fun rtf() {
        val all = text(open("sample.rtf"))
        assertTrue(all, all.contains("Izveštaj o radu") && all.contains("šđčćž ŠĐČĆŽ") && all.contains("R2C3"))
    }

    private fun checkSheet(name: String, formulas: Boolean) {
        NumFmt.locale = Locale.forLanguageTag("sr-Latn-RS")
        val c = open(name) as SheetContent
        val names = c.book.sheets.map { it.name }
        assertEquals(name, listOf("Prodaja", "Drugi"), names)
        val s = c.book.sheets[0]
        assertEquals(name, "Proizvod", s.cell(0, 0)?.text)
        assertTrue(name, s.cell(0, 0)?.style?.bold == true)
        assertEquals(name, 0xFF1A73E8.toInt(), s.cell(0, 0)?.style?.fill)
        assertEquals(name, "15.03.2024", s.cell(1, 3)?.text)
        assertEquals(name, "1.234.567", s.cell(3, 1)?.text)
        assertEquals(name, "2,25", s.cell(2, 2)?.text)
        assertEquals(name, "25,6%", s.cell(6, 0)?.text)
        assertEquals(name, "TRUE", s.cell(6, 1)?.text)
        if (formulas) assertEquals(name, "18,00", s.cell(1, 4)?.text)
        assertTrue(name, s.merges.any { it.r0 == 5 && it.c0 == 0 && it.c1 == 2 })
        assertEquals("Zdravo", c.book.sheets[1].cell(1, 1)?.text)
    }

    @Test fun xlsx() = checkSheet("sample.xlsx", false)
    @Test fun xls() = checkSheet("sample.xls", true)
    @Test fun ods() {
        NumFmt.locale = Locale.forLanguageTag("sr-Latn-RS")
        val c = open("sample.ods") as SheetContent
        val s = c.book.sheets[0]
        assertEquals(listOf("Prodaja", "Drugi"), c.book.sheets.map { it.name })
        assertEquals("Proizvod", s.cell(0, 0)?.text)
        assertTrue(s.cell(0, 0)?.style?.bold == true)
        assertEquals("15.03.2024", s.cell(1, 3)?.text)
        assertTrue(s.merges.any { it.r0 == 5 && it.c0 == 0 && it.c1 == 2 })
    }

    private fun checkSlides(name: String) {
        val c = open(name) as SlidesContent
        assertEquals(name, 3, c.deck.slides.size)
        val u = c.searchUnits()
        assertTrue("$name: $u", u[0].contains("Naslov prezentacije") && u[0].contains("Podnaslov"))
        assertTrue("$name: $u", u[1].contains("Prva tačka") && u[1].contains("Pod-tačka") && u[1].contains("Crveni okvir"))
        assertTrue("$name: $u", u[2].contains("Tabela"))
        val title = c.deck.slides[0].shapes.first { it.text.any { p -> p.plain().contains("Naslov prezentacije") } }
        assertTrue("$name title pos ${title.x} ${title.y} ${title.w}", title.w > 0.5f && title.y > 0.1f)
        val size = title.text.first().runs.first().sizePt ?: 0f
        assertTrue("$name size $size", size >= 30f)
        val red = c.deck.slides[1].shapes.first { it.text.any { p -> p.plain().contains("Crveni") } }
        assertEquals(name, 0xFFEA4335.toInt(), red.fill)
        val bullet = c.deck.slides[1].shapes.flatMap { it.text }.first { it.plain() == "Pod-tačka" }
        assertEquals(name, 1, bullet.list?.level)
        assertTrue(name + " notes=" + c.deck.slides[1].notes, c.deck.slides[1].notes.contains("Beleške"))
        assertTrue(name, c.deck.slides[2].shapes.any { it.table != null } || name.endsWith(".ppt"))
        assertTrue(name, c.deck.widthPt / c.deck.heightPt in 1.3f..1.4f)
    }

    @Test fun pptx() = checkSlides("sample.pptx")
    @Test fun ppt() = checkSlides("sample.ppt")
    @Test fun odp() = checkSlides("sample.odp")

    @Test fun markdown() {
        val c = open("sample.md") as DocContent
        val paras = c.doc.blocks.filterIsInstance<Para>()
        assertEquals(1, paras.first().heading)
        assertTrue(paras.flatMap { it.runs }.any { it.bold && it.text == "podebljanim" })
        assertTrue(paras.any { it.list?.level == 1 && it.plain() == "ugnježdeno" })
        assertTrue(paras.any { it.list?.marker == "2." })
        assertTrue(paras.any { it.list?.marker == "☑" })
        assertTrue(c.doc.blocks.any { it is Table })
    }

    @Test fun csv() {
        val c = open("sample.csv") as SheetContent
        val s = c.book.sheets[0]
        assertEquals("Petrović, Marko", s.cell(1, 0)?.text)
        assertEquals("Novi\nSad", s.cell(2, 1)?.text)
        assertTrue(s.cell(1, 2)!!.numeric)
    }

    @Test fun cp1250() {
        val t = TextDecode.read(fx("cp1250.txt")).first
        assertEquals("Čačak, Šabac, Đakovica, Žabalj, ćevapi", t)
    }

    @Test fun detect() {
        for ((f, k) in listOf("sample.docx" to Kind.DOCX, "sample.doc" to Kind.DOC, "sample.xls" to Kind.XLS, "sample.ppt" to Kind.PPT,
            "sample.odp" to Kind.ODP, "sample.pdf" to Kind.PDF, "sample.rtf" to Kind.RTF)) {
            assertEquals(f, k, Formats.detect(fx(f), "noname"))
        }
    }

    @Test fun numFmt() {
        val nf = NumFmt.apply { locale = Locale.US }
        assertEquals("1,234.50", NumFmt.format(1234.5, "#,##0.00"))
        assertEquals("(5.00)", NumFmt.format(-5.0, "#,##0.00;(#,##0.00)"))
        assertEquals("2024-03-15", NumFmt.format(45366.0, "yyyy-mm-dd"))
        assertEquals("1.5E+03", NumFmt.format(1500.0, "0.0E+00"))
        nf.locale = Locale.getDefault()
    }
}
