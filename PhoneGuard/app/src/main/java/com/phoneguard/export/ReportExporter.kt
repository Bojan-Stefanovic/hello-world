package com.phoneguard.export

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import com.phoneguard.data.AppResult
import com.phoneguard.data.SensorEvent
import com.phoneguard.risk.RiskLevel
import com.phoneguard.system.CheckResult
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pravi izveštaj (JSON/TXT) u cache folderu i vraća Intent za deljenje. Ništa se ne šalje automatski. */
object ReportExporter {
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    private fun t(ms: Long?) = ms?.let { fmt.format(Date(it)) } ?: "-"

    fun json(apps: List<AppResult>, checks: List<CheckResult>, events: List<SensorEvent>, lastScan: Long): String {
        val root = JSONObject()
            .put("generator", "PhoneGuard")
            .put("generatedAt", t(System.currentTimeMillis()))
            .put("lastScan", t(lastScan))
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        root.put("summary", JSONObject().apply {
            RiskLevel.entries.forEach { l -> put(l.name, apps.count { it.level == l }) }
            put("total", apps.size)
        })
        root.put("apps", JSONArray(apps.map { r ->
            val i = r.info
            JSONObject()
                .put("package", i.packageName).put("label", i.label).put("version", i.versionName)
                .put("score", r.score).put("level", r.level.name).put("ioc", r.iocName ?: JSONObject.NULL)
                .put("reasons", JSONArray(r.reasons.map { "${it.text} (+${it.points})" }))
                .put("system", i.isSystem).put("installSource", i.installSource.name).put("installer", i.installer ?: JSONObject.NULL)
                .put("launcherIcon", i.hasLauncherIcon)
                .put("grantedPermissions", JSONArray(i.grantedPermissions))
                .put("accessibility", i.accessibility).put("deviceAdmin", i.deviceAdmin)
                .put("notificationListener", i.notificationListener).put("overlay", i.overlay)
                .put("keyboard", i.keyboard).put("usageAccess", i.usageAccess).put("defaultSms", i.defaultSms)
                .put("canInstallApps", i.canInstallUnknownApps)
                .put("certSha256", JSONArray(i.certSha256))
                .put("bgTrafficBytes7d", i.bgTrafficBytes ?: JSONObject.NULL)
                .put("firstInstall", t(i.firstInstallTime)).put("lastUpdate", t(i.lastUpdateTime))
        }))
        root.put("systemChecks", JSONArray(checks.map {
            JSONObject().put("id", it.id).put("title", it.title).put("severity", it.severity.name)
                .put("summary", it.summary).put("details", JSONArray(it.details))
        }))
        root.put("sensorEvents", JSONArray(events.map {
            JSONObject().put("sensor", it.sensor.name).put("start", t(it.startTime)).put("end", t(it.endTime))
                .put("screenOff", it.screenOff).put("locked", it.locked)
                .put("foreground", it.foregroundPackage ?: JSONObject.NULL)
                .put("launcherInForeground", it.launcherInForeground).put("suspicious", it.suspicious)
        }))
        return root.toString(2)
    }

    fun txt(apps: List<AppResult>, checks: List<CheckResult>, events: List<SensorEvent>, lastScan: Long): String = buildString {
        appendLine("PHONEGUARD IZVEŠTAJ")
        appendLine("Napravljen: ${t(System.currentTimeMillis())}   Poslednje skeniranje: ${t(lastScan)}")
        appendLine("Uređaj: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        appendLine()
        appendLine("REZIME: " + RiskLevel.entries.joinToString(", ") { l -> "${l.label}: ${apps.count { it.level == l }}" } +
            ", ukupno: ${apps.size}")
        appendLine()
        appendLine("=== APLIKACIJE ZA PAŽNJU ===")
        val flagged = apps.filter { it.level != RiskLevel.SAFE }
        if (flagged.isEmpty()) appendLine("Nema.")
        flagged.forEach { r ->
            appendLine("[${r.level.label} ${r.score}/100] ${r.info.label} (${r.info.packageName})")
            appendLine("   Izvor: ${r.info.installSource.label}${r.info.installer?.let { " – $it" } ?: ""}")
            r.reasons.forEach { appendLine("   - ${it.text}") }
            appendLine()
        }
        appendLine("=== PROVERE SISTEMA ===")
        checks.forEach { c ->
            appendLine("[${c.severity.label}] ${c.title}: ${c.summary}")
            c.details.forEach { appendLine("     · $it") }
        }
        appendLine()
        appendLine("=== DOGAĐAJI KAMERA / MIKROFON (${events.size}) ===")
        events.forEach { e ->
            val flags = listOfNotNull("EKRAN UGAŠEN".takeIf { e.screenOff }, "ZAKLJUČAN".takeIf { e.locked },
                "POČETNI EKRAN".takeIf { e.launcherInForeground }).joinToString(", ")
            appendLine("${if (e.suspicious) "⚠ " else "  "}${e.sensor.label}: ${t(e.startTime)} – ${t(e.endTime)}  " +
                "prvi plan: ${e.foregroundLabel ?: e.foregroundPackage ?: "?"} $flags")
        }
        appendLine()
        appendLine("=== SVE SKENIRANE APLIKACIJE ===")
        apps.forEach { appendLine("${it.score.toString().padStart(3)}  ${it.level.label.padEnd(16)} ${it.info.packageName}") }
    }

    fun share(context: Context, content: String, ext: String): Intent {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val file = File(dir, "phoneguard-$stamp.$ext").apply { writeText(content) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(if (ext == "json") "application/json" else "text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "PhoneGuard izveštaj $stamp")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "Podeli izveštaj").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
