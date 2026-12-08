package com.docview

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.security.MessageDigest

/** Kopira fajl iz drugog izvora (content://) u keš aplikacije, da bi čitači radili nad običnim fajlom. */
object Loader {
    private const val CACHE_LIMIT = 400L * 1024 * 1024

    class Fetched(val file: File, val name: String, val size: Long, val mime: String?)

    fun displayName(ctx: Context, uri: Uri): Pair<String?, Long?> {
        if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.lastPathSegment to uri.path?.let { File(it).length() }
        return runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { c.getString(it) }
                    val s = c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { c.getLong(it) }
                    n to s
                } else null
            }
        }.getOrNull() ?: (uri.lastPathSegment?.substringAfterLast('/') to null)
    }

    fun dirFor(ctx: Context, key: String): File {
        val h = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
        return File(ctx.cacheDir, "open/$h")
    }

    fun safeName(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").take(150).ifBlank { "file" }

    /** Baca izuzetak ako izvor nije dostupan. */
    fun fetch(ctx: Context, uri: Uri, nameHint: String?): Fetched {
        val (n, size) = displayName(ctx, uri)
        val name = safeName(n ?: nameHint ?: "file")
        val mime = runCatching { ctx.contentResolver.getType(uri) }.getOrNull()
        val dir = dirFor(ctx, uri.toString())
        dir.mkdirs()
        dir.listFiles()?.forEach { if (it.name != name) it.delete() }
        val out = File(dir, name)
        val tmp = File(dir, ".$name.part")
        (ctx.contentResolver.openInputStream(uri) ?: error("no stream")).use { input -> tmp.outputStream().use { input.copyTo(it, 256 * 1024) } }
        if (!tmp.renameTo(out)) { tmp.copyTo(out, true); tmp.delete() }
        dir.setLastModified(System.currentTimeMillis())
        trim(ctx, keep = dir)
        return Fetched(out, name, size ?: out.length(), mime)
    }

    /** Briše najstarije kopije kad keš pređe granicu. */
    private fun trim(ctx: Context, keep: File) {
        val dirs = File(ctx.cacheDir, "open").listFiles()?.filter { it.isDirectory && it != keep && it.name != "share" }?.sortedBy { it.lastModified() } ?: return
        var total = dirs.sumOf { d -> d.walk().filter { it.isFile }.sumOf { it.length() } }
        for (d in dirs) { if (total <= CACHE_LIMIT) break; total -= d.walk().filter { it.isFile }.sumOf { it.length() }; d.deleteRecursively() }
    }
}
