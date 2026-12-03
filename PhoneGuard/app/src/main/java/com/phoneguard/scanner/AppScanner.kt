package com.phoneguard.scanner

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import androidx.core.app.NotificationManagerCompat
import com.phoneguard.util.Access
import java.security.MessageDigest

class AppScanner(private val context: Context) {

    private val pm = context.packageManager

    /** Paketi poznatih prodavnica aplikacija (osim Google Play). */
    private val otherStores = setOf(
        "com.amazon.venezia", "com.sec.android.app.samsungapps", "com.huawei.appmarket",
        "org.fdroid.fdroid", "com.xiaomi.market", "com.xiaomi.mipicks", "com.heytap.market",
        "com.oppo.market", "com.bbk.appstore", "com.vivo.appstore", "com.aurora.store",
        "com.oneplus.store", "com.lenovo.leos.appstore", "com.tencent.android.qqdownloader",
        "com.uptodown", "com.apkpure.aegon", "com.transsion.appstore",
    )
    private val playInstallers = setOf("com.android.vending", "com.google.android.feedback")

    fun scan(onProgress: (done: Int, total: Int, label: String) -> Unit = { _, _, _ -> }): List<AppInfo> {
        val packages = installedPackages()
        val launcherPkgs = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
        ).map { it.activityInfo.packageName }.toSet()

        val accessibilityPkgs = accessibilityPackages()
        val adminPkgs = context.getSystemService(DevicePolicyManager::class.java)
            ?.activeAdmins.orEmpty().map { it.packageName }.toSet()
        val notifPkgs = NotificationManagerCompat.getEnabledListenerPackages(context)
        val imePkgs = context.getSystemService(InputMethodManager::class.java)
            ?.enabledInputMethodList.orEmpty().map { it.packageName }.toSet()
        val defaultSms = try { Telephony.Sms.getDefaultSmsPackage(context) } catch (_: Throwable) { null }
        val traffic = if (Access.hasUsageAccess(context)) NetworkUsage.last7Days(context) else null

        val result = ArrayList<AppInfo>(packages.size)
        packages.forEachIndexed { i, p ->
            if (p.packageName == context.packageName) return@forEachIndexed
            val ai = p.applicationInfo ?: return@forEachIndexed
            val label = try { ai.loadLabel(pm).toString() } catch (_: Throwable) { p.packageName }
            onProgress(i + 1, packages.size, label)
            result += buildInfo(
                p, ai, label, launcherPkgs, accessibilityPkgs, adminPkgs, notifPkgs, imePkgs,
                defaultSms, traffic,
            )
        }
        return result
    }

    private fun installedPackages(): List<PackageInfo> {
        val flags = PackageManager.GET_PERMISSIONS.toLong() or PackageManager.GET_SIGNING_CERTIFICATES.toLong()
        return if (Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(flags.toInt())
        }
    }

    private fun accessibilityPackages(): Set<String> {
        val out = HashSet<String>()
        context.getSystemService(AccessibilityManager::class.java)
            ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            ?.forEach { s -> s.resolveInfo?.serviceInfo?.packageName?.let(out::add) }
        // Rezerva: lista iz Settings.Secure (radi i kada je servis trenutno "ugašen")
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.split(':')?.mapNotNull { it.substringBefore('/').takeIf(String::isNotBlank) }?.let(out::addAll)
        return out
    }

    private fun buildInfo(
        p: PackageInfo,
        ai: ApplicationInfo,
        label: String,
        launcherPkgs: Set<String>,
        accessibilityPkgs: Set<String>,
        adminPkgs: Set<String>,
        notifPkgs: Set<String>,
        imePkgs: Set<String>,
        defaultSms: String?,
        traffic: Map<Int, NetworkUsage.Usage>?,
    ): AppInfo {
        val pkg = p.packageName
        val isSystem = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0
        val isUpdatedSystem = ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
        val installer = installerOf(pkg)
        val source = when {
            installer in playInstallers -> InstallSource.PLAY
            installer in otherStores -> InstallSource.OTHER_STORE
            isSystem -> InstallSource.SYSTEM
            else -> InstallSource.UNKNOWN
        }

        val requested = p.requestedPermissions.orEmpty()
        val flags = p.requestedPermissionsFlags ?: IntArray(0)
        val reqGroups = LinkedHashSet<String>()
        val grantedGroups = LinkedHashSet<String>()
        val grantedPerms = ArrayList<String>()
        requested.forEachIndexed { idx, perm ->
            val g = PermGroup.of(perm) ?: return@forEachIndexed
            reqGroups += g.name
            val granted = (flags.getOrNull(idx) ?: 0) and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0
            if (granted) {
                grantedGroups += g.name
                grantedPerms += perm.substringAfterLast('.')
            }
        }
        // MANAGE_EXTERNAL_STORAGE je appop, a ne runtime dozvola
        if ("android.permission.MANAGE_EXTERNAL_STORAGE" in requested &&
            Access.opAllowed(context, "android:manage_external_storage", ai.uid, pkg) == true
        ) {
            grantedGroups += PermGroup.STORAGE.name
            grantedPerms += "MANAGE_EXTERNAL_STORAGE"
        }

        fun opOrPerm(op: String, perm: String): Boolean {
            if (perm !in requested) return false
            return Access.opAllowed(context, op, ai.uid, pkg)
                ?: (pm.checkPermission(perm, pkg) == PackageManager.PERMISSION_GRANTED)
        }

        val (sha256, sha1) = certDigests(p)
        val usage = traffic?.get(ai.uid)

        return AppInfo(
            packageName = pkg,
            label = label,
            versionName = p.versionName ?: "",
            isSystem = isSystem,
            isUpdatedSystem = isUpdatedSystem,
            installer = installer,
            installSource = source,
            hasLauncherIcon = pkg in launcherPkgs,
            requestedGroups = reqGroups.toList(),
            grantedGroups = grantedGroups.toList(),
            grantedPermissions = grantedPerms,
            accessibility = pkg in accessibilityPkgs,
            deviceAdmin = pkg in adminPkgs,
            notificationListener = pkg in notifPkgs,
            overlay = opOrPerm("android:system_alert_window", "android.permission.SYSTEM_ALERT_WINDOW"),
            keyboard = pkg in imePkgs,
            usageAccess = opOrPerm("android:get_usage_stats", "android.permission.PACKAGE_USAGE_STATS"),
            defaultSms = pkg == defaultSms,
            canInstallUnknownApps = "android.permission.REQUEST_INSTALL_PACKAGES" in requested &&
                Access.opAllowed(context, "android:request_install_packages", ai.uid, pkg) == true,
            certSha256 = sha256,
            certSha1 = sha1,
            bgTrafficBytes = if (traffic == null) null else usage?.background ?: 0L,
            totalTrafficBytes = if (traffic == null) null else usage?.total ?: 0L,
            firstInstallTime = p.firstInstallTime,
            lastUpdateTime = p.lastUpdateTime,
            targetSdk = ai.targetSdkVersion,
        )
    }

    private fun installerOf(pkg: String): String? = try {
        if (Build.VERSION.SDK_INT >= 30) {
            val info = pm.getInstallSourceInfo(pkg)
            info.installingPackageName ?: info.initiatingPackageName
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(pkg)
        }
    } catch (_: Throwable) {
        null
    }

    private fun certDigests(p: PackageInfo): Pair<List<String>, List<String>> {
        val si = p.signingInfo ?: return emptyList<String>() to emptyList()
        val sigs = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        val sigList = sigs?.toList().orEmpty()
        fun hex(alg: String, b: ByteArray) =
            MessageDigest.getInstance(alg).digest(b).joinToString("") { "%02X".format(it) }
        return sigList.map { hex("SHA-256", it.toByteArray()) } to sigList.map { hex("SHA-1", it.toByteArray()) }
    }
}
