package com.phoneguard.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.phoneguard.data.Prefs

/** Ponovo pokreće praćenje posle restarta telefona, ako ga je korisnik uključio. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Prefs(context).monitorEnabled) {
            try { SensorMonitorService.start(context) } catch (_: Exception) {}
        }
    }
}
