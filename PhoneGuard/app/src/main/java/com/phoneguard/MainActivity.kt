package com.phoneguard

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.phoneguard.ui.PhoneGuardRoot
import com.phoneguard.ui.theme.PhoneGuardTheme

class MainActivity : ComponentActivity() {
    private val startRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        startRoute.value = intent?.getStringExtra(EXTRA_ROUTE)
        setContent {
            PhoneGuardTheme {
                PhoneGuardRoot(startRoute.value) { startRoute.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        startRoute.value = intent.getStringExtra(EXTRA_ROUTE)
    }

    companion object { const val EXTRA_ROUTE = "route" }
}
