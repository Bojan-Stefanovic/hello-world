package com.phoneguard.ioc

import android.content.Context
import android.net.Uri
import java.io.File

/** Jedan unos iz Echap "stalkerware-indicators" ioc.yaml baze. */
data class IocEntry(
    val name: String,
    val type: String,
    val packages: List<String>,
    val certificates: List<String>,
)

data class IocMatch(val entry: IocEntry, val matchedBy: String)

/**
 * Lokalna IOC baza. Inicijalni snimak je u assets/ioc.yaml; korisnik može ručno
 * učitati noviju verziju (SAF), koja se čuva u filesDir/ioc.yaml.
 */
class IocDatabase(private val context: Context) {

    @Volatile private var entries: List<IocEntry> = emptyList()
    @Volatile private var byPackage: Map<String, IocEntry> = emptyMap()
    @Volatile private var byCert: Map<String, IocEntry> = emptyMap()
    @Volatile var source: String = "—"; private set

    val size: Int get() = entries.size
    val packageCount: Int get() = byPackage.size
    val certCount: Int get() = byCert.size

    private val userFile get() = File(context.filesDir, "ioc.yaml")

    @Synchronized
    fun load() {
        val (text, src) = if (userFile.exists()) {
            userFile.readText() to "Učitana iz fajla (${java.text.DateFormat.getDateInstance().format(userFile.lastModified())})"
        } else {
            context.assets.open("ioc.yaml").bufferedReader().use { it.readText() } to "Ugrađeni snimak"
        }
        index(parse(text))
        source = src
    }

    /** Učitava novu bazu iz fajla koji je korisnik izabrao. Vraća broj unosa ili baca izuzetak. */
    @Synchronized
    fun importFrom(uri: Uri): Int {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: error("Fajl nije moguće pročitati")
        val parsed = parse(text)
        require(parsed.isNotEmpty() && parsed.any { it.packages.isNotEmpty() }) {
            "Fajl ne liči na ioc.yaml (nema unosa sa paketima)"
        }
        userFile.writeText(text)
        load()
        return parsed.size
    }

    @Synchronized
    fun resetToBundled() {
        userFile.delete()
        load()
    }

    fun match(packageName: String, certSha1: List<String>, certSha256: List<String>): IocMatch? {
        byPackage[packageName]?.let { return IocMatch(it, "naziv paketa $packageName") }
        for (c in certSha1 + certSha256) {
            byCert[c.uppercase()]?.let { return IocMatch(it, "sertifikat za potpisivanje $c") }
        }
        return null
    }

    private fun index(list: List<IocEntry>) {
        val p = HashMap<String, IocEntry>()
        val c = HashMap<String, IocEntry>()
        for (e in list) {
            e.packages.forEach { p[it] = e }
            e.certificates.forEach { c[it.uppercase().replace(":", "")] = e }
        }
        entries = list; byPackage = p; byCert = c
    }

    companion object {
        /**
         * Minimalni parser za strukturu ioc.yaml (lista objekata sa skalarima i listama stringova).
         * Bez spoljne YAML biblioteke.
         */
        fun parse(text: String): List<IocEntry> {
            val out = ArrayList<IocEntry>()
            var name: String? = null
            var type = ""
            var packages = ArrayList<String>()
            var certs = ArrayList<String>()
            var currentKey: String? = null

            fun flush() {
                name?.let { out += IocEntry(it, type, packages, certs) }
                name = null; type = ""; packages = ArrayList(); certs = ArrayList(); currentKey = null
            }

            fun clean(v: String) = v.substringBefore(" #").trim().trim('"', '\'')

            for (raw in text.lineSequence()) {
                if (raw.isBlank() || raw.trimStart().startsWith("#")) continue
                val indent = raw.length - raw.trimStart().length
                val line = raw.trim()
                if (indent == 0 && line.startsWith("- ")) {
                    flush()
                    val kv = line.removePrefix("- ")
                    if (kv.startsWith("name:")) name = clean(kv.removePrefix("name:"))
                    continue
                }
                if (line.startsWith("- ")) {
                    val v = clean(line.removePrefix("- "))
                    when (currentKey) {
                        "packages" -> if (v.isNotEmpty()) packages += v
                        "certificates" -> if (v.isNotEmpty()) certs += v
                    }
                    continue
                }
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim()
                    val value = clean(line.substring(idx + 1))
                    currentKey = key
                    when (key) {
                        "name" -> if (name == null) name = value
                        "type" -> type = value
                    }
                }
            }
            flush()
            return out
        }
    }
}
