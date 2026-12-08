package com.docview.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.docview.AppViewModel
import com.docview.Phase
import com.docview.R
import com.docview.Viewer
import com.docview.formats.Kind
import com.docview.model.DocContent
import com.docview.model.ImageContent
import com.docview.model.PdfContent
import com.docview.model.SheetContent
import com.docview.model.SlidesContent
import com.docview.model.TextContent
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(v: Viewer, vm: AppViewModel) {
    val ctx = LocalContext.current
    val search = remember(v.uri) { SearchState() }
    var pdfPages by remember(v.uri) { mutableIntStateOf(0) }
    var info by remember { mutableStateOf(false) }
    val content = (v.phase as? Phase.Ready)?.content
    val searchable = content != null && content !is PdfContent && content !is ImageContent

    Scaffold(
        topBar = {
            if (search.active) SearchBar(search)
            else TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.close() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TypeBadge(v.kind, 30.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(v.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            summary(v, pdfPages)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                        }
                    }
                },
                actions = {
                    if (searchable) IconButton(onClick = { search.active = true }) { Icon(Icons.Filled.Search, stringResource(R.string.search)) }
                    if (v.file != null) IconButton(onClick = { share(ctx, v) }) { Icon(Icons.Filled.Share, stringResource(R.string.share)) }
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, null) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (v.file != null) DropdownMenuItem(text = { Text(stringResource(R.string.open_with)) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
                                onClick = { menu = false; openWith(ctx, v) })
                            if (v.kind == Kind.PDF && v.file != null) DropdownMenuItem(text = { Text(stringResource(R.string.print)) }, leadingIcon = { Icon(Icons.Filled.Print, null) },
                                onClick = { menu = false; print(ctx, v.file, v.name) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.info)) }, leadingIcon = { Icon(Icons.Filled.Info, null) }, onClick = { menu = false; info = true })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            when (val p = v.phase) {
                Phase.Loading -> LoadingView(v)
                is Phase.Failed -> ErrorView(stringResource(p.message), p.detail, v, onBack = { vm.close() })
                is Phase.Ready -> when (val c = p.content) {
                    is DocContent -> DocumentView(c, search)
                    is SheetContent -> SheetView(c, search)
                    is SlidesContent -> SlidesView(c, search)
                    is PdfContent -> PdfView(c.file, onPages = { pdfPages = it }, onError = { e ->
                        ErrorView(stringResource(AppViewModel.errorText(e)), e.message, v, onBack = { vm.close() })
                    })
                    is TextContent -> TextView(c, search)
                    is ImageContent -> ImageView(c.file)
                }
            }
        }
    }
    if (info) InfoDialog(v, pdfPages) { info = false }
}

@Composable
private fun summary(v: Viewer, pdfPages: Int): String? = when (val c = (v.phase as? Phase.Ready)?.content) {
    is PdfContent -> if (pdfPages > 0) pluralStringResource(R.plurals.pages, pdfPages, pdfPages) else kindLabel(v.kind)
    is SheetContent -> pluralStringResource(R.plurals.sheets, c.book.sheets.size, c.book.sheets.size)
    is SlidesContent -> pluralStringResource(R.plurals.slides, c.deck.slides.size, c.deck.slides.size)
    is TextContent -> pluralStringResource(R.plurals.lines, c.lines.size, c.lines.size)
    is DocContent -> kindLabel(v.kind) + (if (v.size > 0) " · " + Formatter.formatShortFileSize(LocalContext.current, v.size) else "")
    else -> kindLabel(v.kind)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(s: SearchState) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TopAppBar(
        navigationIcon = { IconButton(onClick = { s.close() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.close)) } },
        title = {
            TextField(
                value = s.query, onValueChange = { s.query = it },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { s.next() }),
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                suffix = {
                    if (s.query.isNotEmpty() && !s.busy) Text(
                        if (s.hits.isEmpty()) stringResource(R.string.no_matches) else stringResource(R.string.matches, s.index + 1, s.hits.size),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        actions = {
            IconButton(onClick = { s.prev() }, enabled = s.hits.isNotEmpty()) { Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.prev)) }
            IconButton(onClick = { s.next() }, enabled = s.hits.isNotEmpty()) { Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.next)) }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    )
}

@Composable
private fun LoadingView(v: Viewer) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        TypeBadge(v.kind, 64.dp)
        Spacer(Modifier.height(20.dp))
        Text(v.name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(Modifier.widthIn(max = 220.dp).fillMaxWidth().clip(CircleShape), color = kindColor(v.kind))
        Spacer(Modifier.height(10.dp))
        Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ErrorView(message: String, detail: String?, v: Viewer, onBack: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(88.dp).clip(CircleShape).background(MaterialTheme.colorScheme.errorContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ErrorOutline, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.error_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!detail.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.back)) }
            if (v.file != null) FilledTonalButton(onClick = { openWith(ctx, v) }) { Text(stringResource(R.string.open_with)) }
        }
    }
}

@Composable
private fun InfoDialog(v: Viewer, pdfPages: Int, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val rows = buildList {
        add(stringResource(R.string.info_name) to v.name)
        add(stringResource(R.string.info_type) to kindLabel(v.kind))
        if (v.size > 0) add(stringResource(R.string.info_size) to Formatter.formatFileSize(ctx, v.size))
        summary(v, pdfPages)?.takeIf { v.kind.family != com.docview.formats.Family.WORD }?.let { add(stringResource(R.string.info_content) to it) }
        add(stringResource(R.string.info_location) to Uri.decode(v.uri.toString()))
        add(stringResource(R.string.info_opened) to DateUtils.formatDateTime(ctx, v.opened, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { TypeBadge(v.kind, 40.dp) },
        title = { Text(stringResource(R.string.info)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { (k, value) ->
                    Column {
                        Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

@Composable
fun CenterProgress() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

// ---------------- radnje ----------------

private fun shareUri(ctx: Context, f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)

fun share(ctx: Context, v: Viewer) {
    val f = v.file ?: return
    val send = Intent(Intent.ACTION_SEND).apply {
        type = kindMime(v.kind, v.name)
        putExtra(Intent.EXTRA_STREAM, shareUri(ctx, f))
        putExtra(Intent.EXTRA_SUBJECT, v.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(send, v.name))
}

fun openWith(ctx: Context, v: Viewer) {
    val f = v.file ?: return
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(shareUri(ctx, f), kindMime(v.kind, v.name))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(view, ctx.getString(R.string.open_with)).apply {
        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(ctx, com.docview.MainActivity::class.java)))
    }
    runCatching { ctx.startActivity(chooser) }.onFailure { Toast.makeText(ctx, R.string.no_app, Toast.LENGTH_SHORT).show() }
}

fun print(ctx: Context, file: File, name: String) {
    val pm = ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager
    pm.print(name, object : PrintDocumentAdapter() {
        override fun onLayout(old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal, cb: LayoutResultCallback, extras: Bundle?) {
            if (cancel.isCanceled) { cb.onLayoutCancelled(); return }
            cb.onLayoutFinished(PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
        }
        override fun onWrite(pages: Array<out PageRange>, dest: ParcelFileDescriptor, cancel: CancellationSignal, cb: WriteResultCallback) {
            runCatching { file.inputStream().use { i -> FileOutputStream(dest.fileDescriptor).use { o -> i.copyTo(o) } } }
                .onSuccess { cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
                .onFailure { cb.onWriteFailed(it.message) }
        }
    }, null)
}
