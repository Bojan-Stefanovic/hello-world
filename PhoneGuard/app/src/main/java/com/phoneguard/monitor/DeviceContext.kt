package com.phoneguard.monitor

import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager

/** Stanje uređaja u trenutku kada se senzor uključi. */
data class DeviceSnapshot(
    val screenOff: Boolean,
    val locked: Boolean,
    val foregroundPackage: String?,
    val foregroundLabel: String?,
    val launcherInForeground: Boolean,
)

object DeviceContext {
    fun snapshot(context: Context): DeviceSnapshot {
        val screenOff = !context.getSystemService(PowerManager::class.java).isInteractive
        val locked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val fg = foregroundPackage(context)
        val launchers = launcherPackages(context)
        val label = fg?.let {
            try {
                context.packageManager.getApplicationInfo(it, 0).loadLabel(context.packageManager).toString()
            } catch (_: Exception) { null }
        }
        return DeviceSnapshot(screenOff, locked, fg, label, fg != null && fg in launchers)
    }

    /** Poslednja aplikacija koja je došla u prvi plan (UsageStatsManager; traži Usage pristup). */
    fun foregroundPackage(context: Context): String? = try {
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val end = System.currentTimeMillis()
        val events = usm.queryEvents(end - 6 * 3600_000L, end)
        val e = UsageEvents.Event()
        var last: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) last = e.packageName
        }
        last
    } catch (_: Exception) { null }

    fun launcherPackages(context: Context): Set<String> =
        context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY
        ).map { it.activityInfo.packageName }.toSet()
}
