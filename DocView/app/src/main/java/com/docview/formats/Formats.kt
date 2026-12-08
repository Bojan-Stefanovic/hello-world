package com.docview.formats

import com.docview.model.Content
import com.docview.model.DocContent
import com.docview.model.ImageContent
import com.docview.model.PdfContent
import com.docview.model.SheetContent
import com.docview.model.SlidesContent
import com.docview.model.TextContent
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import java.io.File
import java.util.zip.ZipFile

/** Vrste fajlova koje aplikacija razlikuje (i boja/ikona u prikazu). */
enum class Kind(val family: Family) {
    PDF(Family.PDF),
    DOCX(Family.WORD), DOC(Family.WORD), ODT(Family.WORD), RTF(Family.WORD),
    XLSX(Family.SHEET), XLS(Family.SHEET), ODS(Family.SHEET), CSV(Family.SHEET), TSV(Family.SHEET),
    PPTX(Family.SLIDES), PPT(Family.SLIDES), ODP(Family.SLIDES),
    MD(Family.TEXT), TEXT(Family.TEXT), JSON(Family.TEXT), XML(Family.TEXT), CODE(Family.TEXT),
    IMAGE(Family.IMAGE),
    UNKNOWN(Family.OTHER),
}

enum class Family { PDF, WORD, SHEET, SLIDES, TEXT, IMAGE, OTHER }

class UnsupportedFormat(msg: String) : Exception(msg)
class EncryptedFile : Exception("encrypted")

object Formats {
    private val IMAGE_EXT = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif", "avif", "ico")
    private val CODE_EXT = setOf("log", "ini", "cfg", "conf", "yaml", "yml", "toml", "properties", "html", "htm", "css", "js", "ts", "kt", "java",
        "py", "c", "h", "cpp", "sh", "bat", "sql", "gradle", "srt", "vtt", "tex")
    private val TEXT_EXT = setOf("txt", "text", "nfo")

    /** Prema imenu (proširenju) i MIME tipu, bez čitanja sadržaja. */
    fun byName(name: String, mime: String? = null): Kind {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "pdf" -> Kind.PDF
            "docx", "docm", "dotx", "dotm" -> Kind.DOCX
            "doc", "dot" -> Kind.DOC
            "odt", "ott", "fodt" -> Kind.ODT
            "rtf" -> Kind.RTF
            "xlsx", "xlsm", "xltx", "xltm" -> Kind.XLSX
            "xls", "xlt" -> Kind.XLS
            "ods", "ots" -> Kind.ODS
            "csv" -> Kind.CSV
            "tsv", "tab" -> Kind.TSV
            "pptx", "pptm", "ppsx", "ppsm", "potx" -> Kind.PPTX
            "ppt", "pps", "pot" -> Kind.PPT
            "odp", "otp" -> Kind.ODP
            "md", "markdown", "mdown", "mkd" -> Kind.MD
            "json", "geojson" -> Kind.JSON
            "xml", "svg", "plist", "xsd", "xsl" -> Kind.XML
            in TEXT_EXT -> Kind.TEXT
            in CODE_EXT -> Kind.CODE
            in IMAGE_EXT -> Kind.IMAGE
            else -> byMime(mime)
        }
    }

    fun byMime(mime: String?): Kind = when {
        mime == null -> Kind.UNKNOWN
        mime == "application/pdf" -> Kind.PDF
        mime.contains("wordprocessingml") -> Kind.DOCX
        mime == "application/msword" -> Kind.DOC
        mime.contains("opendocument.text") -> Kind.ODT
        mime.contains("rtf") -> Kind.RTF
        mime.contains("spreadsheetml") -> Kind.XLSX
        mime == "application/vnd.ms-excel" -> Kind.XLS
        mime.contains("opendocument.spreadsheet") -> Kind.ODS
        mime.contains("csv") || mime == "text/comma-separated-values" -> Kind.CSV
        mime.contains("tab-separated") -> Kind.TSV
        mime.contains("presentationml") -> Kind.PPTX
        mime == "application/vnd.ms-powerpoint" -> Kind.PPT
        mime.contains("opendocument.presentation") -> Kind.ODP
        mime.contains("markdown") -> Kind.MD
        mime.contains("json") -> Kind.JSON
        mime.contains("xml") -> Kind.XML
        mime.startsWith("image/") -> Kind.IMAGE
        mime.startsWith("text/") -> Kind.TEXT
        else -> Kind.UNKNOWN
    }

    /** Prema sadržaju (magični bajtovi), sa imenom kao pomoći. */
    fun detect(file: File, name: String, mime: String? = null): Kind {
        val guess = byName(name, mime)
        val head = ByteArray(16)
        val n = file.inputStream().use { it.read(head) }
        if (n <= 0) return guess
        fun starts(vararg b: Int) = n >= b.size && b.indices.all { head[it] == b[it].toByte() }
        return when {
            starts(0x25, 0x50, 0x44, 0x46) -> Kind.PDF
            starts(0x50, 0x4B, 0x03, 0x04) -> zipKind(file) ?: guess
            starts(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1) -> oleKind(file) ?: guess
            starts(0x7B, 0x5C, 0x72, 0x74, 0x66) -> Kind.RTF
            starts(0x89, 0x50, 0x4E, 0x47) || starts(0xFF, 0xD8, 0xFF) || starts(0x47, 0x49, 0x46, 0x38) || starts(0x42, 0x4D) ||
                (starts(0x52, 0x49, 0x46, 0x46) && n >= 12 && String(head, 8, 4, Charsets.ISO_8859_1) == "WEBP") -> Kind.IMAGE
            n >= 12 && String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp" && guess == Kind.IMAGE -> Kind.IMAGE
            guess != Kind.UNKNOWN -> guess
            looksText(file) -> Kind.TEXT
            else -> Kind.UNKNOWN
        }
    }

    private fun zipKind(file: File): Kind? = runCatching {
        ZipFile(file).use { z ->
            when {
                z.has("word/document.xml") -> Kind.DOCX
                z.has("xl/workbook.xml") -> Kind.XLSX
                z.has("ppt/presentation.xml") -> Kind.PPTX
                z.has("mimetype") -> {
                    val m = z.bytes("mimetype")?.toString(Charsets.US_ASCII)?.trim() ?: ""
                    when {
                        m.contains("opendocument.text") -> Kind.ODT
                        m.contains("opendocument.spreadsheet") -> Kind.ODS
                        m.contains("opendocument.presentation") -> Kind.ODP
                        else -> null
                    }
                }
                else -> {
                    // Neki programi pišu glavni deo pod drugim imenom: gledaj [Content_Types].xml.
                    val ct = z.bytes("[Content_Types].xml")?.toString(Charsets.UTF_8) ?: ""
                    when {
                        ct.contains("wordprocessingml") -> Kind.DOCX
                        ct.contains("spreadsheetml") -> Kind.XLSX
                        ct.contains("presentationml") -> Kind.PPTX
                        else -> null
                    }
                }
            }
        }
    }.getOrNull()

    private fun oleKind(file: File): Kind? = runCatching {
        POIFSFileSystem(file, true).use { fs ->
            val r = fs.root
            when {
                r.hasEntry("EncryptionInfo") || r.hasEntry("EncryptedPackage") -> throw EncryptedFile()
                r.hasEntry("WordDocument") -> Kind.DOC
                r.hasEntry("Workbook") || r.hasEntry("Book") -> Kind.XLS
                r.hasEntry("PowerPoint Document") -> Kind.PPT
                else -> null
            }
        }
    }.getOrElse { if (it is EncryptedFile) throw it else null }

    private fun looksText(file: File): Boolean {
        val b = ByteArray(4096)
        val n = file.inputStream().use { it.read(b) }
        if (n <= 0) return true
        var bad = 0
        for (i in 0 until n) { val v = b[i].toInt() and 0xFF; if (v < 0x09 || (v in 0x0E..0x1F && v != 0x1B)) bad++ }
        return bad * 100 < n
    }

    /** Čita fajl u model. Baca [UnsupportedFormat] ili [EncryptedFile] kad ne može. */
    fun read(file: File, kind: Kind, name: String): Content = when (kind) {
        Kind.PDF -> PdfContent(file)
        Kind.IMAGE -> ImageContent(file)
        Kind.DOCX -> ZipFile(file).use { DocContent(DocxReader.read(it), paged = true) }
        Kind.XLSX -> ZipFile(file).use { SheetContent(XlsxReader.read(it)) }
        Kind.PPTX -> ZipFile(file).use { SlidesContent(PptxReader.read(it)) }
        Kind.ODT -> ZipFile(file).use { DocContent(OdfReader.readText(it), paged = true) }
        Kind.ODS -> ZipFile(file).use { SheetContent(OdfReader.readSheets(it)) }
        Kind.ODP -> ZipFile(file).use { SlidesContent(OdfReader.readSlides(it)) }
        Kind.DOC -> DocContent(DocReader.read(file), paged = true)
        Kind.XLS -> SheetContent(XlsReader.read(file))
        Kind.PPT -> SlidesContent(PptReader.read(file))
        Kind.RTF -> DocContent(RtfReader.read(file.readBytes()), paged = true)
        Kind.MD -> DocContent(MarkdownReader.read(TextDecode.read(file).first), paged = false)
        Kind.CSV, Kind.TSV -> SheetContent(CsvReader.parse(TextDecode.read(file).first, name.substringBeforeLast('.'), kind == Kind.TSV))
        Kind.JSON -> TextContent(TextDecode.prettyJson(TextDecode.read(file).first).lines(), mono = true)
        Kind.XML, Kind.CODE -> TextContent(TextDecode.read(file).first.lines(), mono = true)
        Kind.TEXT -> TextContent(TextDecode.read(file).first.lines(), mono = false)
        Kind.UNKNOWN -> throw UnsupportedFormat(name)
    }
}
