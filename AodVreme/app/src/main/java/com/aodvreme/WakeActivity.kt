package com.aodvreme

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/** Prozirna aktivnost: pali ekran i odmah se zatvara, pa ostaje Samsungov zaključani ekran (power dugme na AOD-u). */
class WakeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        Handler(Looper.getMainLooper()).postDelayed({ finish() }, 400)
    }

    @Suppress("DEPRECATION")
    override fun finish() {
        super.finish()
        overridePendingTransition(0, 0)
    }
}
