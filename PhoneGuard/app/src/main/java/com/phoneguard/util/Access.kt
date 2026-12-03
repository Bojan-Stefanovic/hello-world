package com.phoneguard.util

import android.app.AppOpsManager
import android.content.Context
import android.os.Process

object Access {
    /** Da li je appop dozvoljen za dati uid/paket. null = nije moguće utvrditi / podrazumevano. */
    fun opAllowed(context: Context, op: String, uid: Int, pkg: String): Boolean? = try {
        val aom = context.getSystemService(AppOpsManager::class.java)
        when (aom.unsafeCheckOpNoThrow(op, uid, pkg)) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_DEFAULT -> null
            else -> false
        }
    } catch (_: Throwable) {
        null
    }

    fun hasUsageAccess(context: Context): Boolean =
        opAllowed(context, "android:get_usage_stats", Process.myUid(), context.packageName)
            ?: (context.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED)

    fun hasNotificationPermission(context: Context): Boolean =
        androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
}
