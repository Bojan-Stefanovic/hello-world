package com.docview.model

import java.io.File

/*
 * Zajednički model sadržaja. Svaki čitač formata pretvara fajl u jedan od ovih oblika, a prikaz crta samo model.
 * Kad se kasnije doda uređivanje, menja se model i upisuje nazad u fajl (pisač po formatu), bez diranja prikaza.
 */

/** Šta je otvoreno. */
sealed interface Content {
    /** Tekst za pretragu, po jedinicama (blok, red tabele, slajd, red teksta). */
    fun searchUnits(): List<String>
}

// ---------------- Tekstualni dokumenti (Word, ODT, RTF, Markdown) ----------------

enum class Align { START, CENTER, END, JUSTIFY }

data class Run(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val color: Int? = null,          // ARGB
    val sizePt: Float? = null,
    val link: String? = null,
    val code: Boolean = false,
    val highlight: Int? = null,      // ARGB
    val baseline: Int = 0,           // 1 eksponent, -1 indeks
)

/** Oznaka stavke liste: nivo (0..) i tekst oznake ("•", "1.", "a)"). */
data class ListMark(val level: Int, val marker: String)

sealed interface Block { fun plain(): String }

data class Para(
    val runs: List<Run>,
    val heading: Int = 0,            // 0 obican pasus, 1..6 naslov, 7 = naslov dokumenta (Title)
    val align: Align = Align.START,
    val list: ListMark? = null,
    val quote: Int = 0,              // dubina citata
    val indentPt: Float = 0f,
) : Block {
    override fun plain() = runs.joinToString("") { it.text }
}

data class TableCell(val blocks: List<Block>, val colSpan: Int = 1, val fill: Int? = null, val header: Boolean = false)
data class Table(val rows: List<List<TableCell>>) : Block {
    override fun plain() = rows.joinToString("\n") { r -> r.joinToString("\t") { c -> c.blocks.joinToString(" ") { it.plain() } } }
}

/** Slika: ključ u mapi slika dokumenta, i (ako se zna) veličina u tačkama. */
data class Picture(val key: String, val widthPt: Float? = null, val heightPt: Float? = null) : Block {
    override fun plain() = ""
}

data class CodeBlock(val text: String, val lang: String? = null) : Block { override fun plain() = text }
data object Rule : Block { override fun plain() = "" }
data object PageBreak : Block { override fun plain() = "" }

class Doc(val blocks: List<Block>, val images: Map<String, ByteArray> = emptyMap())

class DocContent(val doc: Doc, val paged: Boolean) : Content {
    override fun searchUnits() = doc.blocks.map { it.plain() }
}

// ---------------- Tabele (Excel, ODS, CSV) ----------------

data class CellStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val color: Int? = null,
    val fill: Int? = null,
    val align: Align? = null,        // null = automatski (brojevi desno)
    val sizePt: Float? = null,
    val wrap: Boolean = false,
)

data class SheetCell(val text: String, val numeric: Boolean = false, val style: CellStyle? = null)

data class Merge(val r0: Int, val c0: Int, val r1: Int, val c1: Int)

class Sheet(
    val name: String,
    /** red → (kolona → ćelija), indeksi od 0 */
    val rows: Map<Int, Map<Int, SheetCell>>,
    val colWidths: Map<Int, Float> = emptyMap(),   // širina u "znakovima" (Excel jedinica)
    val rowHeights: Map<Int, Float> = emptyMap(),  // visina u tačkama
    val merges: List<Merge> = emptyList(),
    val truncated: Boolean = false,                // prevelika tabela: prikazan samo početak
) {
    val maxRow = (rows.keys.maxOrNull() ?: -1)
    val maxCol = (rows.values.maxOfOrNull { r -> r.keys.maxOrNull() ?: -1 } ?: -1)
    fun cell(r: Int, c: Int) = rows[r]?.get(c)
}

class Workbook(val sheets: List<Sheet>)

class SheetContent(val book: Workbook) : Content {
    /** Jedinica pretrage = jedna ćelija; ključ se dobija preko [cellUnits]. */
    val cellUnits: List<Triple<Int, Int, Int>> by lazy {
        val out = ArrayList<Triple<Int, Int, Int>>()
        book.sheets.forEachIndexed { si, s ->
            for (r in s.rows.keys.sorted()) for (c in s.rows.getValue(r).keys.sorted()) out += Triple(si, r, c)
        }
        out
    }
    override fun searchUnits() = cellUnits.map { (s, r, c) -> book.sheets[s].cell(r, c)?.text ?: "" }
}

// ---------------- Prezentacije (PowerPoint, ODP) ----------------

enum class VAnchor { TOP, CENTER, BOTTOM }

/** Oblik na slajdu; položaj i veličina su udeo širine/visine slajda (0..1). */
data class Shape(
    val x: Float, val y: Float, val w: Float, val h: Float,
    val fill: Int? = null,
    val line: Int? = null,
    val ellipse: Boolean = false,
    val text: List<Para> = emptyList(),
    val anchor: VAnchor = VAnchor.TOP,
    val image: String? = null,
    val table: Table? = null,
    val rotation: Float = 0f,
)

class Slide(val shapes: List<Shape>, val background: Int? = null, val notes: String = "")

/** Veličina slajda u tačkama (širina, visina) i slajdovi. */
class Deck(val widthPt: Float, val heightPt: Float, val slides: List<Slide>, val images: Map<String, ByteArray> = emptyMap())

class SlidesContent(val deck: Deck) : Content {
    override fun searchUnits() = deck.slides.map { s ->
        s.shapes.joinToString("\n") { sh -> sh.text.joinToString("\n") { it.plain() } + (sh.table?.plain() ?: "") }
    }
}

// ---------------- Ostalo ----------------

class PdfContent(val file: File) : Content {
    override fun searchUnits() = emptyList<String>()
}

class TextContent(val lines: List<String>, val mono: Boolean) : Content {
    override fun searchUnits() = lines
}

class ImageContent(val file: File) : Content {
    override fun searchUnits() = emptyList<String>()
}
