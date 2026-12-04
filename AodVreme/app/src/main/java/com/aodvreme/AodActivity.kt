package com.aodvreme

import android.app.KeyguardManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import kotlin.random.Random

/** Crni ekran sa satom i vremenom, prikazan preko zaključanog ekrana. */
class AodActivity : ComponentActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private var startDismiss = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            screenBrightness = (Store.settings.value.brightnessPct / 100f).coerceIn(0.01f, 1f)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        startDismiss = AodState.dismiss.value

        val timeout = Store.settings.value.timeoutMin
        if (timeout > 0) handler.postDelayed({
            AodState.suppressed = true   // ne pali ponovo dok korisnik sam ne upali ekran
            finish()
        }, timeout * 60_000L)

        setContent {
            val weather by Store.weather.collectAsStateWithLifecycle()
            val settings by Store.settings.collectAsStateWithLifecycle()
            val dismiss by AodState.dismiss.collectAsStateWithLifecycle()
            var now by remember { mutableStateOf(LocalDateTime.now()) }
            var battery by remember { mutableIntStateOf(batteryPct()) }
            var shift by remember { mutableStateOf(0 to 0) }

            LaunchedEffect(dismiss) { if (dismiss != startDismiss) finish() }
            LaunchedEffect(Unit) {
                while (true) {
                    now = LocalDateTime.now()
                    battery = batteryPct()
                    // Pomeranje sadržaja svakog minuta (zaštita AMOLED ekrana od "burn-in")
                    if (now.second < 2 || shift == (0 to 0)) shift = Random.nextInt(-30, 31) to Random.nextInt(-60, 61)
                    delay(1000L * (60 - now.second).coerceAtLeast(1))
                }
            }

            Box(
                Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { unlock() }, onTap = { unlock() })
                },
                contentAlignment = Alignment.TopCenter,
            ) {
                AodContent(
                    now = now, is24h = DateFormat.is24HourFormat(this@AodActivity),
                    weather = weather, place = settings.placeName, batteryPct = battery,
                    modifier = Modifier.offset(shift.first.dp, (180 + shift.second).dp),
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AodState.visible = true
    }

    override fun onStop() {
        super.onStop()
        AodState.visible = false
        if (!getSystemService(PowerManager::class.java).isInteractive) AodState.suppressed = true
        if (!isChangingConfigurations) finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        AodState.visible = false
        super.onDestroy()
    }

    /** Dodir: zatraži otključavanje (otisak/lice/PIN); posle uspeha zatvori AOD. */
    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        if (!km.isKeyguardLocked) { finish(); return }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { finish() }
        })
    }

    private fun batteryPct() =
        getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
}
