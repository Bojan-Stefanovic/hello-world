package com.aodvreme

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Sličice lika za animaciju punjenja (assets/fighter/<sekvenca>_<broj>.png).
 * Sve su iste veličine, lik je poravnat po stopalima, pozadina je providna.
 * U memoriji se drži samo nekoliko poslednje korišćenih sekvenci.
 */
object Sprites {
    const val W = 256
    const val H = 260

    /** Broj sličica u svakoj sekvenci. */
    val COUNT = mapOf(
        "arrive" to 5, "idle" to 4, "depart" to 5, "base" to 3,
        "t_gold" to 4, "gold" to 4, "t_gold2" to 4, "gold2" to 4, "t_gold3" to 4, "gold3" to 4,
        "t_blue" to 4, "blue" to 4, "t_silver" to 4, "silver" to 4,
    )

    private val cache = LruCache<String, ImageBitmap>(24)

    fun frame(ctx: Context, seq: String, index: Int): ImageBitmap? {
        val key = "${seq}_$index"
        cache.get(key)?.let { return it }
        val bmp = runCatching {
            ctx.assets.open("fighter/$key.png").use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return null
        return bmp.asImageBitmap().also { cache.put(key, it) }
    }
}
