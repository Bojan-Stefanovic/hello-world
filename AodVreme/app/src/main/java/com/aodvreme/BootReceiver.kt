package com.aodvreme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Store.settings.value.enabled) {
            try { AodService.start(context) } catch (_: Exception) {}
        }
    }
}
