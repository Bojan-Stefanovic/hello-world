package com.aodvreme

import android.app.Notification
import android.content.Context
import android.graphics.drawable.Icon
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow

data class NotifIcon(val pkg: String, val icon: Icon?)

/** Prati aktivna obaveštenja da bi AOD prikazao ikonice (kao Samsung AOD). Ništa ne čuva i ne šalje. */
class NotifListener : NotificationListenerService() {
    override fun onListenerConnected() = refresh()
    override fun onListenerDisconnected() { active.value = emptyList() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        val list = try { activeNotifications?.toList().orEmpty() } catch (_: Exception) { emptyList() }
        active.value = list
            .filter { it.isClearable && it.packageName != packageName }
            .filter { it.notification.visibility != Notification.VISIBILITY_SECRET }
            .distinctBy { it.packageName }
            .map { NotifIcon(it.packageName, it.notification.smallIcon) }
    }

    companion object {
        val active = MutableStateFlow<List<NotifIcon>>(emptyList())
        fun granted(ctx: Context) = ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx)
    }
}
