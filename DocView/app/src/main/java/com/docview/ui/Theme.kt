package com.docview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docview.formats.Family
import com.docview.formats.Kind

object Palette {
    val Blue = Color(0xFF1A73E8)
    val Pdf = Color(0xFFD93025)
    val Word = Color(0xFF1A73E8)
    val Sheet = Color(0xFF188038)
    val Slides = Color(0xFFE37400)
    val Text = Color(0xFF5F6368)
    val Image = Color(0xFF9334E6)
    val Code = Color(0xFF00897B)
    val Highlight = Color(0xFFFFE066)
    val Current = Color(0xFFFF9E40)
}

private val Light = lightColorScheme(
    primary = Palette.Blue, onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD), onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF00639B), secondaryContainer = Color(0xFFC2E7FF), onSecondaryContainer = Color(0xFF001D35),
    background = Color(0xFFF6F8FC), onBackground = Color(0xFF1F1F1F),
    surface = Color(0xFFF6F8FC), onSurface = Color(0xFF1F1F1F),
    surfaceVariant = Color(0xFFE1E5EA), onSurfaceVariant = Color(0xFF444746),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF8FAFD), surfaceContainer = Color(0xFFF0F4F9),
    surfaceContainerHigh = Color(0xFFE9EEF6), surfaceContainerHighest = Color(0xFFDDE3EA),
    outline = Color(0xFF747775), outlineVariant = Color(0xFFC4C7C5),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFA8C7FA), onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0), onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF7FCFFF), secondaryContainer = Color(0xFF004A77), onSecondaryContainer = Color(0xFFC2E7FF),
    background = Color(0xFF111318), onBackground = Color(0xFFE3E3E3),
    surface = Color(0xFF111318), onSurface = Color(0xFFE3E3E3),
    surfaceVariant = Color(0xFF444746), onSurfaceVariant = Color(0xFFC4C7C5),
    surfaceContainerLowest = Color(0xFF0E0F12), surfaceContainerLow = Color(0xFF1B1B1F), surfaceContainer = Color(0xFF1F2024),
    surfaceContainerHigh = Color(0xFF282A2F), surfaceContainerHighest = Color(0xFF33353A),
    outline = Color(0xFF8E918F), outlineVariant = Color(0xFF444746),
)

@Composable
fun DocViewTheme(dark: Boolean, content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = base.copy(
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        ),
        content = content,
    )
}

fun familyColor(f: Family): Color = when (f) {
    Family.PDF -> Palette.Pdf; Family.WORD -> Palette.Word; Family.SHEET -> Palette.Sheet; Family.SLIDES -> Palette.Slides
    Family.TEXT -> Palette.Text; Family.IMAGE -> Palette.Image; Family.OTHER -> Palette.Text
}

fun kindColor(k: Kind): Color = when (k) { Kind.CODE, Kind.JSON, Kind.XML -> Palette.Code; Kind.MD -> Color(0xFF3949AB); else -> familyColor(k.family) }

fun kindIcon(k: Kind): ImageVector = when (k.family) {
    Family.PDF -> Icons.Filled.PictureAsPdf
    Family.WORD -> Icons.Filled.Description
    Family.SHEET -> Icons.Filled.GridOn
    Family.SLIDES -> Icons.Filled.Slideshow
    Family.IMAGE -> Icons.Filled.Image
    Family.TEXT -> if (k == Kind.CODE || k == Kind.JSON || k == Kind.XML) Icons.Filled.Code else Icons.Filled.Article
    Family.OTHER -> Icons.AutoMirrored.Filled.InsertDriveFile
}

fun kindLabel(k: Kind): String = when (k) {
    Kind.PDF -> "PDF"; Kind.DOCX -> "DOCX"; Kind.DOC -> "DOC"; Kind.ODT -> "ODT"; Kind.RTF -> "RTF"
    Kind.XLSX -> "XLSX"; Kind.XLS -> "XLS"; Kind.ODS -> "ODS"; Kind.CSV -> "CSV"; Kind.TSV -> "TSV"
    Kind.PPTX -> "PPTX"; Kind.PPT -> "PPT"; Kind.ODP -> "ODP"
    Kind.MD -> "MD"; Kind.TEXT -> "TXT"; Kind.JSON -> "JSON"; Kind.XML -> "XML"; Kind.CODE -> "CODE"
    Kind.IMAGE -> "IMG"; Kind.UNKNOWN -> "?"
}

fun kindMime(k: Kind, name: String = ""): String = when (k) {
    Kind.PDF -> "application/pdf"
    Kind.DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    Kind.DOC -> "application/msword"
    Kind.ODT -> "application/vnd.oasis.opendocument.text"
    Kind.RTF -> "application/rtf"
    Kind.XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    Kind.XLS -> "application/vnd.ms-excel"
    Kind.ODS -> "application/vnd.oasis.opendocument.spreadsheet"
    Kind.CSV -> "text/csv"; Kind.TSV -> "text/tab-separated-values"
    Kind.PPTX -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    Kind.PPT -> "application/vnd.ms-powerpoint"
    Kind.ODP -> "application/vnd.oasis.opendocument.presentation"
    Kind.MD -> "text/markdown"; Kind.JSON -> "application/json"; Kind.XML -> "text/xml"
    Kind.TEXT, Kind.CODE -> "text/plain"
    Kind.IMAGE -> when (name.substringAfterLast('.').lowercase()) { "png" -> "image/png"; "gif" -> "image/gif"; "webp" -> "image/webp"; "bmp" -> "image/bmp"; "heic", "heif" -> "image/heif"; else -> "image/jpeg" }
    Kind.UNKNOWN -> "application/octet-stream"
}

/** Obojena značka vrste fajla (kao u Google Drive-u). */
@Composable
fun TypeBadge(kind: Kind, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.25f)).background(kindColor(kind)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(kindIcon(kind), null, tint = Color.White, modifier = Modifier.size(size * 0.58f))
    }
}

@Composable
fun KindChip(kind: Kind, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(kindColor(kind).copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Text(
            kindLabel(kind), color = kindColor(kind), style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}
