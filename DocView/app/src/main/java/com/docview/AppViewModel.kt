package com.docview

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.docview.formats.EncryptedFile
import com.docview.formats.Formats
import com.docview.formats.Kind
import com.docview.formats.NumFmt
import com.docview.formats.UnsupportedFormat
import com.docview.model.Content
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException

sealed interface Phase {
    data object Loading : Phase
    class Ready(val content: Content) : Phase
    class Failed(@StringRes val message: Int, val detail: String?) : Phase
}

/** Otvoren fajl. */
data class Viewer(val uri: Uri, val name: String, val kind: Kind, val file: File?, val size: Long, val phase: Phase, val opened: Long = System.currentTimeMillis())

class AppViewModel(private val app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    val recents = mutableStateListOf<Recent>().apply { addAll(store.recents()) }
    var theme by mutableIntStateOf(store.theme)
        private set
    var viewer by mutableStateOf<Viewer?>(null)
        private set
    private var job: Job? = null

    fun changeTheme(t: Int) { theme = t; store.theme = t }

    fun open(uri: Uri, nameHint: String? = null) {
        job?.cancel()
        val known = recents.firstOrNull { it.uri == uri.toString() }
        val guessName = nameHint ?: known?.name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "…"
        viewer = Viewer(uri, guessName, known?.kind ?: Formats.byName(guessName), null, known?.size ?: 0, Phase.Loading)
        job = viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val fetched = try { Loader.fetch(app, uri, nameHint ?: known?.name) } catch (e: Exception) {
                        val cached = known?.cache?.let(::File)?.takeIf { it.exists() } ?: throw e
                        Loader.Fetched(cached, known.name, cached.length(), null)
                    }
                    NumFmt.locale = app.resources.configuration.locales[0]
                    val kind = Formats.detect(fetched.file, fetched.name, fetched.mime)
                    val content = Formats.read(fetched.file, kind, fetched.name)
                    Triple(fetched, kind, content)
                }
            }
            res.onSuccess { (f, kind, content) ->
                viewer = Viewer(uri, f.name, kind, f.file, f.size, Phase.Ready(content))
                remember(Recent(uri.toString(), f.name, kind, f.size, System.currentTimeMillis(), known?.favorite ?: false, f.file.absolutePath))
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) return@onFailure
                viewer = viewer?.copy(phase = Phase.Failed(errorText(e), e.javaClass.simpleName + (e.message?.let { ": $it" } ?: "")))
            }
        }
    }

    /** Fajl koji je već kod nas (npr. tekst poslat preko "Podeli"). */
    fun openLocal(file: File) = open(Uri.fromFile(file), file.name)

    fun close() { job?.cancel(); viewer = null }

    private fun remember(r: Recent) {
        recents.removeAll { it.uri == r.uri }
        recents.add(0, r)
        while (recents.size > Store.MAX_RECENTS) recents.removeAt(recents.size - 1)
        store.saveRecents(recents)
    }

    fun toggleFavorite(r: Recent) {
        val i = recents.indexOfFirst { it.uri == r.uri }
        if (i >= 0) { recents[i] = recents[i].copy(favorite = !recents[i].favorite); store.saveRecents(recents) }
    }

    fun remove(r: Recent) { recents.removeAll { it.uri == r.uri }; store.saveRecents(recents) }

    fun clearRecents() { recents.removeAll { !it.favorite }; store.saveRecents(recents) }

    companion object {
        @StringRes fun errorText(e: Throwable): Int = when {
            e is OutOfMemoryError -> R.string.err_memory
            e is EncryptedFile || e.javaClass.name.contains("Encrypted") || e.message?.contains("password", true) == true || e.message == "encrypted" -> R.string.err_encrypted
            e is UnsupportedFormat -> R.string.err_unsupported
            e is FileNotFoundException || (e is SecurityException && e.message?.contains("ermission") == true) -> R.string.err_missing
            else -> R.string.err_damaged
        }
    }
}
