package com.docview

import android.content.Context
import com.docview.formats.Kind
import org.json.JSONArray
import org.json.JSONObject

/** Nedavni fajl. [cache] je lokalna kopija (ako original više nije dostupan). */
data class Recent(
    val uri: String,
    val name: String,
    val kind: Kind,
    val size: Long,
    val opened: Long,
    val favorite: Boolean = false,
    val cache: String? = null,
)

/** Podešavanja i lista nedavnih fajlova (SharedPreferences). */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("docview", Context.MODE_PRIVATE)

    /** 0 = kao sistem, 1 = svetla, 2 = tamna. */
    var theme: Int
        get() = p.getInt("theme", 0)
        set(v) = p.edit().putInt("theme", v).apply()

    fun recents(): List<Recent> = runCatching {
        val a = JSONArray(p.getString("recents", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Recent(
                o.getString("uri"), o.getString("name"),
                runCatching { Kind.valueOf(o.getString("kind")) }.getOrDefault(Kind.UNKNOWN),
                o.optLong("size"), o.optLong("opened"), o.optBoolean("fav"), o.optString("cache").ifEmpty { null },
            )
        }
    }.getOrDefault(emptyList())

    fun saveRecents(list: List<Recent>) {
        val a = JSONArray()
        for (r in list.take(MAX_RECENTS)) a.put(JSONObject().apply {
            put("uri", r.uri); put("name", r.name); put("kind", r.kind.name); put("size", r.size); put("opened", r.opened)
            put("fav", r.favorite); r.cache?.let { put("cache", it) }
        })
        p.edit().putString("recents", a.toString()).apply()
    }

    companion object { const val MAX_RECENTS = 100 }
}
