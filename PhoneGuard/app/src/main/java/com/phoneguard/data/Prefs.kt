package com.phoneguard.data

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("phoneguard", Context.MODE_PRIVATE)
    var monitorEnabled: Boolean
        get() = sp.getBoolean("monitor", false)
        set(v) = sp.edit().putBoolean("monitor", v).apply()
    var lastScan: Long
        get() = sp.getLong("lastScan", 0)
        set(v) = sp.edit().putLong("lastScan", v).apply()
}
