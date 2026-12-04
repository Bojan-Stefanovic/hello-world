package com.aodvreme

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Sluša gašenje ekrana i tada prikazuje AodActivity (sat + vreme) preko zaključanog ekrana.
 * Prognozu osvežava na svakih 30 minuta.
 */
class AodService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private lateinit var darkWatch: DarkWatch

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> onScreenOff()
                Intent.ACTION_SCREEN_ON -> {
                    darkWatch.stop()
                    if (!AodState.visible) { AodState.suppressed = false; AodState.darkOff = false }
                }
                Intent.ACTION_USER_PRESENT -> {
                    AodState.suppressed = false
                    AodState.dismiss.value++
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        darkWatch = DarkWatch(this) {
            // Upalilo se svetlo: vrati AOD
            AodState.darkOff = false
            AodState.suppressed = false
            if (shouldShow()) launch(AodActivity::class.java)
        }
        ServiceCompat.startForeground(
            this, NOTIF_ID, notification(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        ContextCompat.registerReceiver(
            this, receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch {
            while (isActive) {
                Store.refreshIfStale(30 * 60_000L)
                delay(5 * 60_000L)
            }
        }
        scope.launch {
            Store.weather.combine(Store.settings) { _, _ -> }.collect {
                try { NotificationManagerCompat.from(this@AodService).notify(NOTIF_ID, notification()) } catch (_: SecurityException) {}
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        darkWatch.stop()
        instance = null
        unregisterReceiver(receiver)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun onScreenOff() {
        if (AodState.darkOff) {
            // AUTO režim: ekran ugašen zbog mraka – čekaj svetlo
            darkWatch.start()
            return
        }
        val powerOnAod = AodState.visible ||
            android.os.SystemClock.elapsedRealtime() - AodState.powerPressedAt < 1500
        if (powerOnAod) {
            // Power dugme dok je AOD prikazan
            if (Store.settings.value.powerAction == com.aodvreme.Settings.ACTION_OFF) {
                AodState.suppressed = true          // ugasi skroz do sledećeg paljenja
            } else {
                // Kao Samsung: power na AOD-u pali zaključani ekran
                main.postDelayed({ launch(WakeActivity::class.java) }, 300)
            }
            return
        }
        main.postDelayed({
            if (AodState.suppressed || AodState.visible || !shouldShow()) return@postDelayed
            launch(AodActivity::class.java)
        }, 400)
    }

    private fun launch(cls: Class<*>) {
        if (!Settings.canDrawOverlays(this)) return
        try {
            startActivity(Intent(this, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        } catch (_: Exception) {}
    }

    private fun shouldShow(): Boolean {
        val s = Store.settings.value
        if (!s.enabled) return false
        // Ne preko poziva (senzor blizine gasi ekran tokom razgovora)
        val mode = getSystemService(AudioManager::class.java).mode
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE) return false
        if (s.minBatteryPct > 0) {
            val bm = getSystemService(BatteryManager::class.java)
            if (!bm.isCharging && bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) < s.minBatteryPct) return false
        }
        return true
    }

    private fun notification() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_notif)
        .setContentTitle("AOD Vreme je aktivan")
        .setContentText(Store.weather.value?.let { w ->
            "${Math.round(w.tempC)}° ${Weather.describe(w.code, w.isDay).second} · ${Store.settings.value.placeName}"
        } ?: "Čekam prognozu…")
        .setOngoing(true)
        .setSilent(true)
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setContentIntent(
            PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        )
        .build()

    companion object {
        private const val CHANNEL = "aod"
        private const val NOTIF_ID = 1
        @Volatile var instance: AodService? = null
        fun checkDarkNow() { instance?.darkWatch?.sample() }

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, AodService::class.java))

        fun stop(context: Context) = context.stopService(Intent(context, AodService::class.java))

        fun createChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "AOD servis", NotificationManager.IMPORTANCE_MIN)
            )
        }
    }
}
