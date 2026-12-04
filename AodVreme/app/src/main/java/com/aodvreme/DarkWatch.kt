package com.aodvreme

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

/**
 * Dok je ekran ugašen zbog mraka (AUTO režim), proverava da li se upalilo svetlo.
 *  - Ako telefon ima "wake-up" senzor svetla, reaguje odmah.
 *  - Inače proverava povremeno (svakih ~2 min, u dubokom mirovanju Android dozvoljava ređe, do ~9 min).
 */
class DarkWatch(private val context: Context, private val onLight: () -> Unit) : SensorEventListener {

    private val sensors = context.getSystemService(SensorManager::class.java)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var active = false
    private var wakeSensor: Sensor? = null
    private var sampling = false
    private var wakeLock: PowerManager.WakeLock? = null

    private val pi by lazy {
        PendingIntent.getBroadcast(
            context, 7, Intent(context, DarkCheckReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun brightLux() = Store.settings.value.darkLux * 2 + 2

    fun start() {
        if (active) return
        active = true
        wakeSensor = sensors.getDefaultSensor(Sensor.TYPE_LIGHT, true)
        wakeSensor?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        schedule()
    }

    fun stop() {
        if (!active) return
        active = false
        sensors.unregisterListener(this)
        alarms.cancel(pi)
        endSample()
    }

    private fun schedule() {
        if (!active) return
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 2 * 60_000L, pi)
    }

    /** Kratko očitavanje senzora svetla (poziva ga alarm). */
    fun sample() {
        if (!active || sampling) return
        sampling = true
        wakeLock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aodvreme:dark").apply { acquire(5_000) }
        val light = sensors.getDefaultSensor(Sensor.TYPE_LIGHT)
        if (light == null) { endSample(); schedule(); return }
        sensors.registerListener(this, light, SensorManager.SENSOR_DELAY_FASTEST)
        main.postDelayed({ if (sampling) { endSample(); schedule() } }, 2_500)
    }

    private fun endSample() {
        if (sampling) {
            sampling = false
            sensors.unregisterListener(this)
            wakeSensor?.let { if (active) sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        }
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (!active) return
        if (e.values[0] > brightLux()) {
            stop()
            onLight()
        } else if (sampling) {
            endSample(); schedule()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}

class DarkCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = AodService.checkDarkNow()
}
