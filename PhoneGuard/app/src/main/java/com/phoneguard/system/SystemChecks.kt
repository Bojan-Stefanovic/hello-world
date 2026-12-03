package com.phoneguard.system

import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate

enum class Severity(val label: String) { OK("U redu"), INFO("Info"), WARNING("Upozorenje"), DANGER("Opasno") }

data class CheckResult(
    val id: String,
    val title: String,
    val severity: Severity,
    val summary: String,
    val details: List<String> = emptyList(),
    /** Settings akcija koja vodi na odgovarajući ekran (ako postoji). */
    val settingsAction: String? = null,
)

class SystemChecks(private val context: Context) {

    fun runAll(unknownSourceApps: List<String>): List<CheckResult> = listOf(
        vpn(), userCertificates(), developerOptions(), usbDebugging(),
        unknownSources(unknownSourceApps), root(), screenLock(),
    )

    private fun vpn(): CheckResult {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val active = cm.allNetworks.any {
            cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
        return if (active) CheckResult(
            "vpn", "Aktivan VPN", Severity.WARNING,
            "VPN je trenutno aktivan. Ako ga niste vi uključili, sav saobraćaj može da ide preko tuđeg servera.",
            settingsAction = Settings.ACTION_VPN_SETTINGS,
        ) else CheckResult("vpn", "VPN", Severity.OK, "Nema aktivnog VPN-a.")
    }

    private fun userCertificates(): CheckResult {
        val details = ArrayList<String>()
        try {
            val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
            for (alias in ks.aliases()) {
                if (!alias.startsWith("user:")) continue
                val c = ks.getCertificate(alias) as? X509Certificate
                details += c?.subjectX500Principal?.name ?: alias
            }
        } catch (e: Exception) {
            return CheckResult("ca", "Korisnički CA sertifikati", Severity.INFO, "Provera nije uspela: ${e.message}")
        }
        return if (details.isNotEmpty()) CheckResult(
            "ca", "Korisnički CA sertifikati", Severity.DANGER,
            "Instalirano ${details.size} korisničkih CA sertifikata. Oni mogu omogućiti presretanje šifrovanog (HTTPS) saobraćaja. Ako ih niste vi instalirali (npr. za posao), uklonite ih.",
            details, Settings.ACTION_SECURITY_SETTINGS,
        ) else CheckResult("ca", "Korisnički CA sertifikati", Severity.OK, "Nema korisnički instaliranih CA sertifikata.")
    }

    private fun developerOptions(): CheckResult {
        val on = Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        return if (on) CheckResult(
            "dev", "Opcije za programere", Severity.WARNING,
            "Opcije za programere su uključene. Ako ih ne koristite, isključite ih.",
            settingsAction = Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
        ) else CheckResult("dev", "Opcije za programere", Severity.OK, "Isključene.")
    }

    private fun usbDebugging(): CheckResult {
        val on = Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        return if (on) CheckResult(
            "adb", "USB otklanjanje grešaka (ADB)", Severity.DANGER,
            "USB debugging je uključen – neko sa fizičkim pristupom i računarom može instalirati aplikacije bez vašeg znanja.",
            settingsAction = Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
        ) else CheckResult("adb", "USB otklanjanje grešaka (ADB)", Severity.OK, "Isključeno.")
    }

    private fun unknownSources(apps: List<String>): CheckResult =
        if (apps.isNotEmpty()) CheckResult(
            "unknown", "Instalacija iz nepoznatih izvora", Severity.WARNING,
            "${apps.size} aplikacija sme da instalira druge aplikacije (APK). Ostavite to samo onima kojima verujete.",
            apps, Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        ) else CheckResult(
            "unknown", "Instalacija iz nepoznatih izvora", Severity.OK,
            "Nijedna aplikacija nema dozvolu (ili skeniranje još nije pokrenuto).",
        )

    private fun root(): CheckResult {
        val findings = ArrayList<String>()
        val suPaths = listOf(
            "/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/su", "/vendor/bin/su",
            "/data/local/su", "/data/local/bin/su", "/data/local/xbin/su", "/system/sd/xbin/su",
            "/system/bin/failsafe/su", "/su/bin/su", "/system/app/Superuser.apk", "/data/adb/magisk",
        )
        suPaths.filter { File(it).exists() }.forEach { findings += "Pronađen: $it" }
        if (Build.TAGS?.contains("test-keys") == true) findings += "Sistem je potpisan test ključevima (test-keys)"
        val rootPkgs = listOf(
            "com.topjohnwu.magisk", "eu.chainfire.supersu", "com.koushikdutta.superuser",
            "com.noshufou.android.su", "me.weishu.kernelsu", "com.kingroot.kinguser",
        )
        for (p in rootPkgs) {
            try { context.packageManager.getPackageInfo(p, 0); findings += "Instalirana root aplikacija: $p" }
            catch (_: PackageManager.NameNotFoundException) {}
        }
        prop("ro.debuggable")?.let { if (it == "1") findings += "ro.debuggable=1" }
        return if (findings.isNotEmpty()) CheckResult(
            "root", "Root", Severity.DANGER,
            "Pronađeni su tragovi root pristupa. Na rootovanom telefonu špijunski softver može da zaobiđe sve zaštite.",
            findings,
        ) else CheckResult("root", "Root", Severity.OK, "Nisu pronađeni tragovi root pristupa (osnovna provera).")
    }

    private fun screenLock(): CheckResult {
        val secure = context.getSystemService(KeyguardManager::class.java).isDeviceSecure
        return if (secure) CheckResult("lock", "Zaključavanje ekrana", Severity.OK, "PIN/šablon/lozinka je podešen.")
        else CheckResult(
            "lock", "Zaključavanje ekrana", Severity.WARNING,
            "Telefon nema PIN/lozinku. Svako sa fizičkim pristupom može instalirati špijunsku aplikaciju.",
            settingsAction = Settings.ACTION_SECURITY_SETTINGS,
        )
    }

    private fun prop(name: String): String? = try {
        Runtime.getRuntime().exec(arrayOf("getprop", name)).inputStream.bufferedReader().use { it.readLine()?.trim() }
    } catch (_: Exception) { null }
}
