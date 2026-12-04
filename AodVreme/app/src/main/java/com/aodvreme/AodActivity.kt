package com.aodvreme

import android.app.KeyguardManager
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * AOD ekran. Ponašanje po uzoru na Samsung AOD:
 *  - dodir: pojačava osvetljenje (u režimu "dodirni za prikaz" prikazuje sadržaj)
 *  - dvostruki dodir: zaključani ekran (ili traženje otključavanja, po podešavanju)
 *  - dodir na zonu otiska: AOD odmah nestaje, ostaje zaključani ekran sa aktivnim senzorom
 *  - podizanje telefona: pojačava osvetljenje; u džepu (senzor blizine) prikaz se gasi
 */
class AodActivity : ComponentActivity(), SensorEventListener {

    private val handler = Handler(Looper.getMainLooper())
    private var startDismiss = 0
    private lateinit var sensors: SensorManager

    // Stanje koje čita Compose
    private var boostedUntil by mutableLongStateOf(0L)
    private var near by mutableStateOf(false)
    private var lux by mutableFloatStateOf(-1f)
    /** AUTO režim: u mraku (posle 3 s ispod praga). */
    private var dark by mutableStateOf(false)
    /** Punjač i procenat (živo, preko ACTION_BATTERY_CHANGED); u demo režimu simulirano. */
    private var plugged by mutableStateOf(false)
    private var level by mutableStateOf(0)
    private var demo = false
    private val batteryReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) {
            if (demo) return
            plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (lv >= 0) level = lv * 100 / sc.coerceAtLeast(1)
        }
    }
    private val director = ChargeDirector()
    private var darkSince = 0L
    private val checkDark = Runnable {
        if (darkSince > 0 && SystemClock.elapsedRealtime() - darkSince >= DARK_DELAY_MS) dark = true
    }

    // Detekcija podizanja
    private var gravity: FloatArray? = null
    private var refGravity: FloatArray? = null
    private var lastLift = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            screenBrightness = Store.settings.value.dimPct / 100f
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        sensors = getSystemService(SensorManager::class.java)
        demo = intent?.getBooleanExtra(EXTRA_DEMO, false) == true
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (demo) lifecycleScope.launch {
            // Demo: priključen punjač, procenat raste od 8% do 100%, pa otkačen
            plugged = true; level = 8
            delay(5000)
            while (level < 100) { level = (level + 1).coerceAtMost(100); delay(280) }
            delay(6000)
            plugged = false
        }
        startDismiss = AodState.dismiss.value

        val timeout = Store.settings.value.timeoutMin
        if (timeout > 0) handler.postDelayed({
            AodState.suppressed = true   // ne pali ponovo dok korisnik sam ne upali ekran
            finishQuietly()
        }, timeout * 60_000L)

        // Osvetljenost prati stanje (dodir/podizanje, senzor svetla, džep)
        lifecycleScope.launch {
            snapshotFlow { listOf(boostedUntil, near, lux, dark, plugged) }.collect { applyBrightness() }
        }
        lifecycleScope.launch { Store.settings.collect { applyBrightness() } }

        setContent {
            val s by Store.settings.collectAsStateWithLifecycle()
            val weather by Store.weather.collectAsStateWithLifecycle()
            val notifs by NotifListener.active.collectAsStateWithLifecycle()
            val dismiss by AodState.dismiss.collectAsStateWithLifecycle()
            var now by remember { mutableStateOf(LocalDateTime.now()) }
            var device by remember { mutableStateOf(deviceInfo()) }
            var shift by remember { mutableStateOf(0 to 0) }
            var tick by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

            LaunchedEffect(dismiss) { if (dismiss != startDismiss) finishQuietly() }
            LaunchedEffect(Unit) {
                while (true) {
                    now = LocalDateTime.now()
                    device = deviceInfo()
                    // Blago pomeranje svakog minuta (zaštita AMOLED ekrana)
                    shift = if (Store.settings.value.burnIn) Random.nextInt(-8, 9) to Random.nextInt(-14, 15) else 0 to 0
                    delay(1000L * (60 - now.second).coerceAtLeast(1))
                }
            }
            // Kraj pojačanja: vrati osvetljenje / sakrij sadržaj
            LaunchedEffect(boostedUntil) {
                val left = boostedUntil - SystemClock.elapsedRealtime()
                if (left > 0) { delay(left); tick = SystemClock.elapsedRealtime() }
            }
            val boosted = boostedUntil > maxOf(tick, SystemClock.elapsedRealtime() - 1)
            val animOn = s.chargeAnim && plugged
            var frame by remember { mutableLongStateOf(0L) }
            LaunchedEffect(animOn, s.chargeAnim) {
                while (true) {
                    val now = SystemClock.elapsedRealtime()
                    director.update(now, s.chargeAnim && plugged, level)
                    frame = now
                    if (!director.active && !(s.chargeAnim && plugged)) break
                    delay(ChargeDirector.FRAME_MS)
                }
            }
            val visible = !(s.pocketMode && near) && when (s.mode) {
                Settings.MODE_TAP -> boosted
                Settings.MODE_AUTO -> !dark || boosted || animOn
                else -> true
            }

            Box(
                Modifier.fillMaxSize().background(Color.Black)
                    .pointerInput(s.fpZone, s.fpX, s.fpY, s.fpSize) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (s.fpZone && inFpZone(down.position, s)) {
                                down.consume()
                                openLockScreen()   // odmah, dok je prst još na senzoru
                            }
                        }
                    }
                    .pointerInput(s.doubleTap) {
                        detectTapGestures(
                            onTap = { boost() },
                            onDoubleTap = {
                                when (s.doubleTap) {
                                    Settings.ACTION_LOCK -> openLockScreen()
                                    Settings.ACTION_BOUNCER -> requestUnlock()
                                    else -> boost()
                                }
                            },
                        )
                    },
            ) {
                AodCanvas(
                    s = s, weather = weather, notifs = notifs, now = now,
                    is24h = DateFormat.is24HourFormat(this@AodActivity), device = device,
                    contentVisible = visible, shiftDp = shift,
                )
                if (director.active && !(s.pocketMode && near)) {
                    FighterLayer(director.shot(frame), s, frame)
                }
            }
        }
    }

    private fun androidx.compose.ui.input.pointer.PointerInputScope.inFpZone(p: Offset, s: Settings): Boolean {
        val cx = s.fpX * size.width
        val cy = s.fpY * size.height
        val r = s.fpSize.toFloat() * density * 0.75f   // malo veća zona od ikonice
        return hypot(p.x - cx, p.y - cy) <= r
    }

    private fun boost() {
        boostedUntil = SystemClock.elapsedRealtime() + Store.settings.value.activeSec * 1000L
    }

    private fun applyBrightness() {
        val s = Store.settings.value
        val base = if (s.autoBrightness && lux >= 0) autoBrightness(s.dimPct, lux) else s.dimPct.toFloat()
        val boosted = boostedUntil > SystemClock.elapsedRealtime()
        // Dok se puni sa animacijom, ne gasi se ni u mraku – samo ostaje prigušeno.
        val darkNow = s.mode == Settings.MODE_AUTO && dark && !boosted && !(s.chargeAnim && plugged)
        // U mraku: crn ekran, a gašenje prepuštamo sistemskom isteku ekrana (ne držimo ga upaljenim).
        if (darkNow) {
            AodState.darkOff = true
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            AodState.darkOff = false
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val pct = when {
            darkNow -> 1f
            s.pocketMode && near -> 1f
            boosted -> maxOf(base, s.activePct.toFloat())
            else -> base
        }
        window.attributes = window.attributes.apply { screenBrightness = (pct / 100f).coerceIn(0.01f, 1f) }
    }

    /** Osnovna osvetljenost prema svetlu u prostoriji: pola u mraku, ×1 oko 50 lx, do ×3 na jakom svetlu. */
    private fun autoBrightness(dim: Int, lux: Float): Float {
        val factor = when {
            lux <= 2f -> 0.5f
            lux >= 2000f -> 3f
            lux < 50f -> 0.5f + 0.5f * (ln(lux / 2f) / ln(25f))
            else -> 1f + 2f * (ln(lux / 50f) / ln(40f))
        }
        return (dim * factor).coerceIn(1f, 60f)
    }

    // ---------- Senzori ----------

    override fun onResume() {
        super.onResume()
        AodState.visible = true
        val s = Store.settings.value
        if (s.liftToWake) sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        if (s.pocketMode) sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        if (s.autoBrightness || s.mode == Settings.MODE_AUTO) sensors.getDefaultSensor(Sensor.TYPE_LIGHT)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    override fun onPause() {
        sensors.unregisterListener(this)
        super.onPause()
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_PROXIMITY -> near = e.values[0] < e.sensor.maximumRange.coerceAtMost(5f)
            Sensor.TYPE_LIGHT -> { lux = e.values[0]; onLux(lux) }
            Sensor.TYPE_ACCELEROMETER -> onAccel(e.values)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    /** Mrak = ispod praga 3 s; svetlo = iznad dvostrukog praga (histereza, da ne treperi). */
    private fun onLux(v: Float) {
        val s = Store.settings.value
        if (s.mode != Settings.MODE_AUTO) { dark = false; darkSince = 0; return }
        if (v < s.darkLux) {
            if (darkSince == 0L) {
                darkSince = SystemClock.elapsedRealtime()
                handler.postDelayed(checkDark, DARK_DELAY_MS)
            }
        } else if (v > s.darkLux * 2 + 2) {
            darkSince = 0
            handler.removeCallbacks(checkDark)
            dark = false
        }
    }

    /** Podizanje = gravitacija promeni pravac za >30° u odnosu na sporo praćeni "mirni" položaj. */
    private fun onAccel(v: FloatArray) {
        val g = gravity?.let { old -> FloatArray(3) { old[it] * 0.8f + v[it] * 0.2f } } ?: v.copyOf()
        gravity = g
        val ref = refGravity ?: g.copyOf().also { refGravity = it }
        val angle = angleDeg(ref, g)
        val now = SystemClock.elapsedRealtime()
        if (angle > 30f && now - lastLift > 2500 && !near) {
            lastLift = now
            refGravity = g.copyOf()
            boost()
        } else {
            refGravity = FloatArray(3) { ref[it] * 0.97f + g[it] * 0.03f }
        }
    }

    private fun angleDeg(a: FloatArray, b: FloatArray): Float {
        val dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
        val na = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])
        val nb = sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2])
        if (na < 1e-3f || nb < 1e-3f) return 0f
        return Math.toDegrees(acos((dot / (na * nb)).coerceIn(-1f, 1f).toDouble())).toFloat()
    }

    // ---------- Otključavanje ----------

    /** Zatvara AOD bez animacije: ispod je Samsungov zaključani ekran sa aktivnim otiskom/licem. */
    private fun openLockScreen() {
        if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) { finishQuietly(); return }
        finishQuietly()
    }

    /** Traži otključavanje odmah (PIN/šablon/otisak panel). */
    private fun requestUnlock() {
        val km = getSystemService(KeyguardManager::class.java)
        if (!km.isKeyguardLocked) { finishQuietly(); return }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { finishQuietly() }
        })
    }

    @Suppress("DEPRECATION")
    private fun finishQuietly() {
        if (isFinishing) return
        finish()
        overridePendingTransition(0, 0)
    }

    override fun onStop() {
        super.onStop()
        AodState.visible = false
        if (!getSystemService(PowerManager::class.java).isInteractive && !AodState.darkOff) {
            AodState.powerPressedAt = SystemClock.elapsedRealtime()
        }
        if (!isChangingConfigurations) finishQuietly()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        AodState.visible = false
        if (getSystemService(PowerManager::class.java).isInteractive) AodState.darkOff = false
        super.onDestroy()
    }

    companion object {
        private const val DARK_DELAY_MS = 3000L
        const val EXTRA_DEMO = "demo"
    }

    private fun deviceInfo(): DeviceInfo {
        val bm = getSystemService(BatteryManager::class.java)
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val status = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return if (demo) DeviceInfo(level, plugged) else DeviceInfo(pct, charging)
    }
}
