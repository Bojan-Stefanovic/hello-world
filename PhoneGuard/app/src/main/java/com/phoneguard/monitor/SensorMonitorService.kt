package com.phoneguard.monitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.phoneguard.MainActivity
import com.phoneguard.PhoneGuardApp
import com.phoneguard.R
import com.phoneguard.data.SensorEvent
import com.phoneguard.data.SensorType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.text.DateFormat
import java.util.Date

/**
 * Foreground servis koji prati kada BILO KOJA aplikacija uključi kameru ili mikrofon.
 * Sam PhoneGuard nikada ne koristi kameru niti mikrofon.
 */
class SensorMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private val dao get() = (application as PhoneGuardApp).container.db.events()

    /** cameraId -> id otvorenog događaja u bazi */
    private val openCamera = HashMap<String, Long>()
    private var openMic: Long? = null
    private var pendingMicStart = false
    private var micEndedWhilePending = false

    private val cameraCallback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraUnavailable(cameraId: String) {
            if (openCamera.containsKey(cameraId)) return
            openCamera[cameraId] = -1 // rezervisano dok se upis ne završi
            startEvent(SensorType.CAMERA, "Kamera $cameraId") { id ->
                if (openCamera[cameraId] == -1L) openCamera[cameraId] = id
                else scope.launch { dao.close(id, System.currentTimeMillis()) } // već ugašena
            }
        }

        override fun onCameraAvailable(cameraId: String) {
            val id = openCamera.remove(cameraId) ?: return
            endEvent(id)
        }
    }

    private val audioCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            onMicState(configs.isNotEmpty(), configs.size)
        }
    }

    override fun onCreate() {
        super.onCreate()
        running.value = true
        createChannels(this)
        ServiceCompat.startForeground(
            this, ONGOING_ID, ongoingNotification(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        runBlocking(Dispatchers.IO) { dao.closeDangling() }
        thread = HandlerThread("sensor-monitor").also { it.start() }
        handler = Handler(thread.looper)
        getSystemService(CameraManager::class.java).registerAvailabilityCallback(cameraCallback, handler)
        val am = getSystemService(AudioManager::class.java)
        am.registerAudioRecordingCallback(audioCallback, handler)
        handler.post { onMicState(am.activeRecordingConfigurations.isNotEmpty(), am.activeRecordingConfigurations.size) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        running.value = false
        try { getSystemService(CameraManager::class.java).unregisterAvailabilityCallback(cameraCallback) } catch (_: Exception) {}
        try { getSystemService(AudioManager::class.java).unregisterAudioRecordingCallback(audioCallback) } catch (_: Exception) {}
        val now = System.currentTimeMillis()
        val toClose = openCamera.values.filter { it > 0 } + listOfNotNull(openMic?.takeIf { it > 0 })
        runBlocking(Dispatchers.IO) { toClose.forEach { dao.close(it, now) } }
        thread.quitSafely()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun onMicState(active: Boolean, count: Int) {
        if (active && openMic == null && !pendingMicStart) {
            pendingMicStart = true
            startEvent(SensorType.MICROPHONE, "Aktivnih snimanja: $count") { id ->
                pendingMicStart = false
                if (micEndedWhilePending) {
                    micEndedWhilePending = false
                    endEvent(id)
                } else openMic = id
            }
        } else if (!active) {
            if (pendingMicStart) micEndedWhilePending = true
            val id = openMic
            openMic = null
            if (id != null) endEvent(id)
        }
    }

    private fun startEvent(type: SensorType, detail: String, onId: (Long) -> Unit) {
        val start = System.currentTimeMillis()
        val snap = DeviceContext.snapshot(this)
        val suspicious = snap.screenOff || snap.locked || snap.launcherInForeground
        val ev = SensorEvent(
            sensor = type, detail = detail, startTime = start, endTime = null,
            screenOff = snap.screenOff, locked = snap.locked,
            foregroundPackage = snap.foregroundPackage, foregroundLabel = snap.foregroundLabel,
            launcherInForeground = snap.launcherInForeground, suspicious = suspicious,
        )
        scope.launch {
            val id = dao.insert(ev)
            handler.post { onId(id) }
        }
        if (suspicious) alert(type, snap, start)
    }

    private fun endEvent(id: Long) {
        if (id <= 0) return
        val end = System.currentTimeMillis()
        scope.launch { dao.close(id, end) }
    }

    private fun alert(type: SensorType, snap: DeviceSnapshot, time: Long) {
        val why = when {
            snap.screenOff -> "ekran je bio ugašen"
            snap.locked -> "telefon je bio zaključan"
            else -> "u prvom planu je bio početni ekran"
        }
        val text = "${type.label} je uključen(a) u ${DateFormat.getTimeInstance().format(Date(time))}, a $why. " +
            "Poslednja aplikacija u prvom planu: ${snap.foregroundLabel ?: snap.foregroundPackage ?: "nepoznato"}."
        val n = NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("⚠ ${type.label} aktivan(a) bez vaše radnje")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openAppIntent("monitor"))
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(this).notify((time % 100000).toInt() + 100, n) } catch (_: SecurityException) {}
    }

    private fun ongoingNotification(): Notification =
        NotificationCompat.Builder(this, CH_MONITOR)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("PhoneGuard prati kameru i mikrofon")
            .setContentText("Dobićete upozorenje ako se uključe dok je ekran ugašen.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent("monitor"))
            .build()

    private fun openAppIntent(route: String) = PendingIntent.getActivity(
        this, route.hashCode(),
        Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CH_MONITOR = "monitor"
        const val CH_ALERT = "alerts"
        private const val ONGOING_ID = 1
        val running = MutableStateFlow(false)

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, SensorMonitorService::class.java))

        fun stop(context: Context) = context.stopService(Intent(context, SensorMonitorService::class.java))

        fun createChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CH_MONITOR, "Praćenje (stalno obaveštenje)", NotificationManager.IMPORTANCE_LOW)
            )
            nm.createNotificationChannel(
                NotificationChannel(CH_ALERT, "Upozorenja kamera/mikrofon", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Upozorenje kada se kamera ili mikrofon uključe dok je ekran ugašen"
                }
            )
        }
    }
}
