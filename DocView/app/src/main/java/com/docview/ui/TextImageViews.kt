package com.docview.ui

import android.graphics.ImageDecoder
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.docview.R
import com.docview.model.TextContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun TextView(c: TextContent, search: SearchState) {
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var wrap by rememberSaveable { mutableStateOf(!c.mono) }
    val list = rememberLazyListState()
    SearchRunner(search) { c.lines }
    LaunchedEffect(search.current) { search.current?.let { list.animateScrollToItem(it.unit, -150) } }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val paper = if (dark) Color(0xFF1E1F23) else Color.White
    val ink = if (dark) Color(0xFFE3E3E3) else Color(0xFF202124)
    val gutterInk = if (dark) Color(0xFF6F7378) else Color(0xFF9AA0A6)
    val style = TextStyle(fontFamily = if (c.mono) FontFamily.Monospace else FontFamily.Default, fontSize = ((if (c.mono) 13f else 15f) * zoom).sp, lineHeight = ((if (c.mono) 19f else 22f) * zoom).sp, color = ink)
    val digits = c.lines.size.toString().length
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val charW = remember(style) { measurer.measure("0", style).size.width.toFloat() }
    val gutterW = with(density) { (charW * digits).toDp() + 12.dp }
    val longest = remember(c) { c.lines.maxOfOrNull { it.length } ?: 0 }

    BoxWithConstraints(Modifier.fillMaxSize().background(paper).pinch({ z, _ -> zoom = (zoom * z).coerceIn(0.5f, 3f) })) {
        val contentW = with(density) { (charW * longest.coerceAtMost(4000)).toDp() } + gutterW + 32.dp
        val noWrap = !wrap && contentW > maxWidth
        val inner = Modifier.let { if (noWrap) it.width(contentW) else it.fillMaxWidth() }
        Box(Modifier.fillMaxSize().let { if (noWrap) it.horizontalScroll(rememberScrollState()) else it }) {
            LazyColumn(state = list, modifier = inner.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
                items(c.lines.size) { i ->
                    val cur = search.current?.takeIf { it.unit == i }?.nth
                    val line = c.lines[i]
                    val t = remember(line, search.highlight, cur) { AnnotatedString(line.replace("\t", "    ")).withHits(search.highlight, cur) }
                    Row(Modifier.fillMaxWidth().padding(end = 16.dp)) {
                        if (c.mono) Text("${i + 1}", style = style.copy(color = gutterInk, textAlign = TextAlign.End), modifier = Modifier.width(gutterW).padding(end = 8.dp))
                        else Spacer(Modifier.width(16.dp))
                        Text(t, style = style, softWrap = !noWrap)
                    }
                }
            }
        }
        SmallFloatingActionButton(onClick = { wrap = !wrap }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            containerColor = if (wrap) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest) {
            Icon(Icons.AutoMirrored.Filled.WrapText, stringResource(R.string.wrap))
        }
    }
}

@Composable
fun ImageView(file: File) {
    val img by produceState<Result<ImageBitmap>?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { dec, info, _ ->
                    val m = maxOf(info.size.width, info.size.height)
                    if (m > 4096) dec.setTargetSampleSize((m + 4095) / 4096)
                    dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }.asImageBitmap()
            }
        }
    }
    val r = img ?: return CenterProgress()
    val bmp = r.getOrNull()
    if (bmp == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.err_damaged), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(32.dp)) }
        return
    }
    val z = remember { ZoomState() }
    Box(Modifier.fillMaxSize().background(Color(0xFF101114)).zoomable(z, 8f), contentAlignment = Alignment.Center) {
        Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    }
}
