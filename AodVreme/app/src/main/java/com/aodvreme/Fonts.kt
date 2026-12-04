package com.aodvreme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.io.File

data class FontPreset(val key: String, val label: String, val family: String, val style: Int = Typeface.NORMAL)

object Fonts {
    /** Raste pri svakom uvozu fonta, da bi se prikaz osvežio. */
    var version by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    val presets = listOf(
        FontPreset("thin", "Tanak", "sans-serif-thin"),
        FontPreset("light", "Lagan", "sans-serif-light"),
        FontPreset("regular", "Sistemski", "sans-serif"),
        FontPreset("medium", "Srednji", "sans-serif-medium"),
        FontPreset("bold", "Debeo", "sans-serif", Typeface.BOLD),
        FontPreset("condensed-light", "Uski lagan", "sans-serif-condensed-light"),
        FontPreset("condensed", "Uski", "sans-serif-condensed"),
        FontPreset("serif", "Serif", "serif"),
        FontPreset("mono", "Mono", "monospace"),
        FontPreset("cursive", "Rukopis", "cursive"),
        FontPreset("smallcaps", "Kapitalke", "sans-serif-smallcaps"),
    )

    private fun customFile(ctx: Context) = File(ctx.filesDir, "custom_font")

    fun hasCustom(ctx: Context) = customFile(ctx).exists()

    /** Kopira TTF/OTF koji je korisnik izabrao; baca izuzetak ako fajl nije font. */
    fun importCustom(ctx: Context, uri: Uri) {
        val tmp = File(ctx.cacheDir, "font_import")
        ctx.contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            ?: error("Fajl nije moguće pročitati")
        val tf = Typeface.createFromFile(tmp)
        require(tf != Typeface.DEFAULT) { "Fajl nije ispravan font (TTF/OTF)" }
        tmp.copyTo(customFile(ctx), overwrite = true)
        tmp.delete()
        version++
    }

    fun typeface(ctx: Context, key: String): Typeface {
        if (key == "custom") {
            val f = customFile(ctx)
            if (f.exists()) try { return Typeface.createFromFile(f) } catch (_: Exception) {}
        }
        val p = presets.firstOrNull { it.key == key } ?: presets.first()
        return Typeface.create(p.family, p.style)
    }
}
