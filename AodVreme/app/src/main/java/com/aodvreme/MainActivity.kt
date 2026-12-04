package com.aodvreme

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings as SysSettings
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.hypot
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val scheme = if (Build.VERSION.SDK_INT >= 31) {
                if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
            } else if (dark) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize()) { SettingsScreen() }
            }
        }
    }
}

private data class Perms(val overlay: Boolean, val notifications: Boolean, val battery: Boolean, val notifAccess: Boolean)

private val palette = listOf(
    0xFFFFFFFF, 0xFFFFF3E0, 0xFFBDBDBD, 0xFF757575, 0xFF90CAF9, 0xFF4FC3F7, 0xFF80CBC4,
    0xFFA5D6A7, 0xFFFFF59D, 0xFFFFCC80, 0xFFFF8A65, 0xFFEF9A9A, 0xFFF48FB1, 0xFFCE93D8,
)

/** Veličina celog ekrana u px (AOD se prikazuje preko celog ekrana). */
private fun screenSize(ctx: Context): IntSize = if (Build.VERSION.SDK_INT >= 30) {
    ctx.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds.let { IntSize(it.width(), it.height()) }
} else ctx.resources.displayMetrics.let { IntSize(it.widthPixels, it.heightPixels) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by Store.settings.collectAsStateWithLifecycle()
    val weather by Store.weather.collectAsStateWithLifecycle()
    val notifs by NotifListener.active.collectAsStateWithLifecycle()
    val error by Store.error.collectAsStateWithLifecycle()

    fun readPerms() = Perms(
        overlay = SysSettings.canDrawOverlays(ctx),
        notifications = androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled(),
        battery = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName),
        notifAccess = NotifListener.granted(ctx),
    )
    var perms by remember { mutableStateOf(readPerms()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { perms = readPerms() }

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) { Fonts.importCustom(ctx, uri) }
                Store.update { it.copy(fontKey = "custom") }
                Store.setError(null)
            } catch (e: Exception) { Store.setError("Font nije učitan: ${e.message}") }
        }
    }

    Column(Modifier.safeDrawingPadding().fillMaxSize()) {
        // ---------------- Pregled (fiksiran gore) ----------------
        Preview(s, weather, notifs)

        // ---------------- Podešavanja ----------------
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            EnableCard(s, perms) { perms = readPerms() }

            Section("Prikaz") {
                Label("Režim")
                Chips(
                    listOf(Settings.MODE_AUTO to "Auto (gasi u mraku)", Settings.MODE_ALWAYS to "Uvek prikaži", Settings.MODE_TAP to "Dodirni za prikaz"),
                    s.mode,
                ) { v -> Store.update { it.copy(mode = v) } }
                if (s.mode == Settings.MODE_AUTO) DarkSettings(s)
                Label("Sat")
                Chips(listOf(Settings.STYLE_H to "12:34", Settings.STYLE_V to "12 / 34 (uspravno)"), s.clockStyle) { v -> Store.update { it.copy(clockStyle = v) } }
                Label("Font")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Fonts.presets.forEach { p ->
                        val fam = remember(p.key) { FontFamily(Fonts.typeface(ctx, p.key)) }
                        FilterChip(s.fontKey == p.key, { Store.update { it.copy(fontKey = p.key) } },
                            { Text(p.label, fontFamily = fam, fontSize = 15.sp) })
                    }
                    if (Fonts.version >= 0 && Fonts.hasCustom(ctx)) {
                        FilterChip(s.fontKey == "custom", { Store.update { it.copy(fontKey = "custom") } }, { Text("Moj font") })
                    }
                }
                OutlinedButton(onClick = { fontPicker.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-otf", "application/octet-stream", "*/*")) }) {
                    Text("Učitaj font iz fajla (TTF/OTF)")
                }
                SliderRow("Veličina sata", s.clockSize, 40..180, "sp") { v -> Store.update { it.copy(clockSize = v) } }
                SliderRow("Veličina teksta", s.textSize, 10..30, "sp") { v -> Store.update { it.copy(textSize = v) } }
                SliderRow("Vodoravno", (s.posX * 100).roundToInt(), 0..100, "%") { v -> Store.update { it.copy(posX = v / 100f) } }
                SliderRow("Uspravno", (s.posY * 100).roundToInt(), 0..100, "%") { v -> Store.update { it.copy(posY = v / 100f) } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { Store.update { it.copy(posX = 0.5f) } }) { Text("Centriraj") }
                    TextButton(onClick = { Store.update { it.copy(posX = 0.5f, posY = 0.30f) } }) { Text("Vrati poziciju") }
                }
                Label("Boja sata")
                ColorRow(s.clockColor) { c -> Store.update { it.copy(clockColor = c) } }
                Label("Boja teksta")
                ColorRow(s.textColor) { c -> Store.update { it.copy(textColor = c) } }
                Label("Šta se prikazuje")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Toggle("Datum", s.showDate) { v -> Store.update { it.copy(showDate = v) } }
                    Toggle("Vreme (prognoza)", s.showWeather) { v -> Store.update { it.copy(showWeather = v) } }
                    Toggle("Max / min", s.showMinMax) { v -> Store.update { it.copy(showMinMax = v) } }
                    Toggle("Grad", s.showPlace) { v -> Store.update { it.copy(showPlace = v) } }
                    Toggle("Obaveštenja", s.showNotifications) { v -> Store.update { it.copy(showNotifications = v) } }
                    Toggle("Baterija", s.showBattery) { v -> Store.update { it.copy(showBattery = v) } }
                }
                SwitchRow("Blago pomeranje svakog minuta", "Štiti AMOLED ekran od trajnog traga.", s.burnIn) { v -> Store.update { it.copy(burnIn = v) } }
            }

            Section("Osvetljenost") {
                SwitchRow("Automatska", "Prilagođava se svetlu u prostoriji (senzor svetla).", s.autoBrightness) { v -> Store.update { it.copy(autoBrightness = v) } }
                SliderRow("Osnovna", s.dimPct, 1..40, "%") { v -> Store.update { it.copy(dimPct = v) } }
                SliderRow("Pojačana (dodir / podizanje)", s.activePct, 5..100, "%") { v -> Store.update { it.copy(activePct = v) } }
                SliderRow("Trajanje pojačanja", s.activeSec, 3..30, "s") { v -> Store.update { it.copy(activeSec = v) } }
            }

            Section("Pokreti i dugmad") {
                SwitchRow("Podigni za buđenje", "Kad podignete telefon, osvetljenje se pojača.", s.liftToWake) { v -> Store.update { it.copy(liftToWake = v) } }
                SwitchRow("Zaštita u džepu", "Kad je senzor blizine pokriven, prikaz se gasi.", s.pocketMode) { v -> Store.update { it.copy(pocketMode = v) } }
                Label("Jedan dodir: pojačava osvetljenje (ne otvara otključavanje).")
                Label("Dvostruki dodir")
                Chips(listOf(Settings.ACTION_LOCK to "Zaključani ekran", Settings.ACTION_BOUNCER to "PIN/šablon odmah", Settings.ACTION_NONE to "Ništa"), s.doubleTap) { v -> Store.update { it.copy(doubleTap = v) } }
                Label("Power dugme dok je AOD prikazan")
                Chips(listOf(Settings.ACTION_LOCK to "Zaključani ekran (kao Samsung)", Settings.ACTION_OFF to "Ugasi ekran skroz"), s.powerAction) { v -> Store.update { it.copy(powerAction = v) } }
            }

            Section("Otisak prsta") {
                SwitchRow("Zona senzora", "Dodir na ovu zonu odmah sklanja AOD – ispod je zaključani ekran sa aktivnim senzorom.", s.fpZone) { v -> Store.update { it.copy(fpZone = v) } }
                if (s.fpZone) {
                    SwitchRow("Prikaži ikonicu", null, s.fpIcon) { v -> Store.update { it.copy(fpIcon = v) } }
                    Text("Namestite zonu tačno iznad senzora: u pregledu izaberite „Pomeraj: otisak“ i prevucite, ili koristite klizače.",
                        style = MaterialTheme.typography.bodySmall)
                    SliderRow("Vodoravno", (s.fpX * 100).roundToInt(), 0..100, "%") { v -> Store.update { it.copy(fpX = v / 100f) } }
                    SliderRow("Uspravno", (s.fpY * 1000).roundToInt(), 500..1000, "‰") { v -> Store.update { it.copy(fpY = v / 1000f) } }
                    SliderRow("Veličina", s.fpSize, 40..140, "dp") { v -> Store.update { it.copy(fpSize = v) } }
                }
            }

            Section("Animacija punjenja") {
                SwitchRow("Prikaži borca dok se puni", "Samo na AOD-u i samo dok je punjač priključen.", s.chargeAnim) { v -> Store.update { it.copy(chargeAnim = v) } }
                if (s.chargeAnim) {
                    Text("0–30% bela energija · 30–50% zlatna · 50–70% zlatna sa munjama · 70–90% plamena · 90–99% plava · 100% srebrna levitacija. " +
                        "Kad otkačite punjač, teleportuje se i nestane.", style = MaterialTheme.typography.bodySmall)
                    SliderRow("Veličina", s.animPx, 12..50, "") { v -> Store.update { it.copy(animPx = v) } }
                    SliderRow("Vodoravno", (s.animX * 100).roundToInt(), 0..100, "%") { v -> Store.update { it.copy(animX = v / 100f) } }
                    SliderRow("Uspravno", (s.animY * 100).roundToInt(), 0..100, "%") { v -> Store.update { it.copy(animY = v / 100f) } }
                    OutlinedButton(onClick = {
                        ctx.startActivity(Intent(ctx, AodActivity::class.java).putExtra(AodActivity.EXTRA_DEMO, true))
                    }) { Text("Probaj animaciju (demo punjenja 8→100%)") }
                }
            }

            LocationSection(s, weather)

            Section("Baterija i gašenje") {
                Label("Ugasi AOD posle")
                Chips(listOf("0" to "Nikad", "3" to "3 min", "5" to "5 min", "10" to "10 min", "15" to "15 min", "30" to "30 min"), s.timeoutMin.toString()) { v -> Store.update { it.copy(timeoutMin = v.toInt()) } }
                Label("Ne prikazuj kad je baterija ispod (osim na punjaču)")
                Chips(listOf("0" to "Uvek prikaži", "15" to "15%", "30" to "30%"), s.minBatteryPct.toString()) { v -> Store.update { it.copy(minBatteryPct = v.toInt()) } }
            }

            Section("Dozvole") {
                PermRow("Prikaz preko drugih aplikacija (obavezno)", perms.overlay, "Da bi se sat pojavio kad se ekran ugasi.") {
                    ctx.startActivity(Intent(SysSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                }
                PermRow("Bez ograničenja baterije", perms.battery, "Da Samsung ne ugasi aplikaciju u pozadini.") {
                    @SuppressLint("BatteryLife")
                    val i = Intent(SysSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                    try { ctx.startActivity(i) } catch (_: Exception) { ctx.startActivity(Intent(SysSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
                PermRow("Pristup obaveštenjima", perms.notifAccess, "Za ikonice obaveštenja na AOD-u (kao kod Samsunga). Ništa se ne čuva.") {
                    ctx.startActivity(Intent(SysSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
                PermRow("Obaveštenja", perms.notifications, "Android traži stalno obaveštenje dok servis radi.") {
                    ctx.startActivity(Intent(SysSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName))
                }
                Text("Ako je neki prekidač siv („Ograničeno podešavanje“): Podešavanja → Aplikacije → AOD Vreme → ⋮ → Dozvoli ograničena podešavanja.",
                    style = MaterialTheme.typography.bodySmall)
            }

            Section("Samsung podešavanja") {
                Text("1. Isključite Samsungov AOD: Podešavanja → Zaključani ekran i AOD → Always On Display → isključeno.")
                Text("2. Baterija → Ograničenja upotrebe u pozadini → Aplikacije koje nikad ne miruju → dodajte AOD Vreme.")
                Text("3. Za otključavanje dodirom na senzor: Podešavanja → Bezbednost → Biometrija → Otisci prstiju → uključite „Otključavanje otiskom“.")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ---------------- Pregled sa prevlačenjem ----------------

@Composable
private fun Preview(s: Settings, weather: WeatherNow?, notifs: List<NotifIcon>) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val screen = remember { screenSize(ctx) }
    var dragTarget by remember { mutableIntStateOf(0) }   // 0 sat, 1 otisak, 2 lik
    var boxPx by remember { mutableStateOf(IntSize.Zero) }
    val screenWidthDp = with(density) { screen.width.toDp().value }

    Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.height(340.dp).aspectRatio(screen.width / screen.height.toFloat())
                .background(Color.Black, RoundedCornerShape(18.dp))
                .border(1.dp, Color.DarkGray, RoundedCornerShape(18.dp))
                .onSizeChanged { boxPx = it }
                .pointerInput(Unit) {
                    detectDragGestures(onDragStart = { start ->
                        // Šta se pomera: ikonica otiska, lik (animacija punjenja) ili sat
                        val cur = Store.settings.value
                        val fx = cur.fpX * size.width; val fy = cur.fpY * size.height
                        val sc = (size.width / this@pointerInput.density) / screenWidthDp
                        val aw = Fighter.W * (cur.animPx / 10f).dp.toPx() * sc / 2f
                        val ah = Fighter.H * (cur.animPx / 10f).dp.toPx() * sc / 2f
                        val ax = cur.animX * size.width; val ay = cur.animY * size.height
                        dragTarget = when {
                            cur.fpZone && hypot(start.x - fx, start.y - fy) < 36.dp.toPx() -> 1
                            cur.chargeAnim && kotlin.math.abs(start.x - ax) < aw * 0.6f && kotlin.math.abs(start.y - ay) < ah * 0.7f -> 2
                            else -> 0
                        }
                    }, onDragEnd = { dragTarget = 0 }) { change, d ->
                        change.consume()
                        val dx = d.x / size.width; val dy = d.y / size.height
                        when (dragTarget) {
                            1 -> Store.update { it.copy(fpX = (it.fpX + dx).coerceIn(0f, 1f), fpY = (it.fpY + dy).coerceIn(0f, 1f)) }
                            2 -> Store.update { it.copy(animX = (it.animX + dx).coerceIn(0f, 1f), animY = (it.animY + dy).coerceIn(0f, 1f)) }
                            else -> Store.update { it.copy(posX = (it.posX + dx).coerceIn(0f, 1f), posY = (it.posY + dy).coerceIn(0f, 1f)) }
                        }
                    }
                },
        ) {
            if (boxPx.width > 0) {
                val scale = with(density) { boxPx.width.toDp().value } / screenWidthDp
                AodCanvas(
                    s = s, weather = weather, notifs = notifs, now = LocalDateTime.now(),
                    is24h = DateFormat.is24HourFormat(ctx), device = DeviceInfo(76, false),
                    scale = scale, highlightFp = s.fpZone,
                )
                if (s.chargeAnim) FighterLayer(
                    Fighter.Spec(Fighter.Pose.CHARGE, Fighter.Form.GOLD, 0, Fighter.Aura.FLAME), s, 0L, scale = scale,
                )
            }
        }
        Text("Prevucite sat, lik ili ikonicu otiska da ih pomerite", style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 4.dp))
        TextButton(onClick = { ctx.startActivity(Intent(ctx, AodActivity::class.java)) }) { Text("Probaj na celom ekranu") }
    }
}

// ---------------- Auto režim ----------------

@Composable
private fun DarkSettings(s: Settings) {
    val ctx = LocalContext.current
    var lux by remember { mutableStateOf<Float?>(null) }
    DisposableEffect(Unit) {
        val sm = ctx.getSystemService(SensorManager::class.java)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { lux = e.values[0] }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        val sensor = sm.getDefaultSensor(Sensor.TYPE_LIGHT)
        sensor?.let { sm.registerListener(l, it, SensorManager.SENSOR_DELAY_NORMAL) }
        onDispose { sm.unregisterListener(l) }
    }
    Text(
        "U mraku ekran odmah postaje crn, a gasi se posle isteka ekrana podešenog na telefonu. " +
            "Kad se upali svetlo, AOD se vraća. Dodir ili podizanje ga i u mraku prikažu na kratko.",
        style = MaterialTheme.typography.bodySmall,
    )
    SliderRow("Prag mraka", s.darkLux, 1..30, "lx") { v -> Store.update { it.copy(darkLux = v) } }
    Text(
        "Trenutno svetlo: " + (lux?.let { "${it.roundToInt()} lx" + if (it < s.darkLux) " → mrak" else " → svetlo" } ?: "senzor nije dostupan"),
        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
    )
    val hasWake = remember { ctx.getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_LIGHT, true) != null }
    if (!hasWake) Text(
        "Ovaj telefon nema senzor svetla koji radi dok je ekran ugašen, pa se svetlo proverava na ~2–9 min. " +
            "AOD se zato vraća sa malim zakašnjenjem (ili odmah kad pritisnete power).",
        style = MaterialTheme.typography.bodySmall,
    )
}

// ---------------- Uključivanje ----------------

@Composable
private fun EnableCard(s: Settings, perms: Perms, onPerms: () -> Unit) {
    val ctx = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onPerms() }
    Card {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Prikazuj kad se ekran ugasi", fontWeight = FontWeight.Bold)
                Text(
                    when {
                        !perms.overlay -> "Prvo dozvolite „Prikaz preko drugih aplikacija“ (Dozvole, dole)."
                        !s.hasPlace -> "Izaberite grad za prognozu (dole)."
                        s.enabled -> "Uključeno."
                        else -> "Isključeno."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(
                checked = s.enabled,
                enabled = perms.overlay || s.enabled,
                onCheckedChange = { on ->
                    Store.update { it.copy(enabled = on) }
                    if (on) {
                        if (Build.VERSION.SDK_INT >= 33 && !perms.notifications) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        AodService.start(ctx)
                    } else AodService.stop(ctx)
                },
            )
        }
    }
}

// ---------------- Lokacija ----------------

@Composable
private fun LocationSection(s: Settings, weather: WeatherNow?) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var busy by remember { mutableStateOf<String?>(null) }

    fun refreshNow() = scope.launch {
        busy = "Preuzimam prognozu…"
        withContext(Dispatchers.IO) { Store.refreshIfStale(0) }
        busy = null
    }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) { Store.setError("Lokacija nije dozvoljena – upišite grad ručno."); return@rememberLauncherForActivityResult }
        scope.launch {
            busy = "Određujem lokaciju…"
            val loc = currentLocation(ctx)
            if (loc == null) Store.setError("Lokacija nije dostupna. Uključite lokaciju ili upišite grad.")
            else {
                val name = withContext(Dispatchers.IO) { cityName(ctx, loc) } ?: "Moja lokacija"
                Store.setPlace(name, loc.latitude, loc.longitude)
                withContext(Dispatchers.IO) { Store.refreshIfStale(0) }
            }
            busy = null
        }
    }

    Section("Lokacija za prognozu") {
        Text(if (s.hasPlace) "Izabrano: ${s.placeName}" else "Nije izabrano", fontWeight = FontWeight.SemiBold)
        OutlinedButton(onClick = { locLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) { Text("Koristi moju lokaciju") }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("ili upišite grad (npr. Beograd)") })
        Button(enabled = query.isNotBlank(), onClick = {
            scope.launch {
                busy = "Tražim…"
                results = try { withContext(Dispatchers.IO) { Weather.search(query) } }
                    catch (e: Exception) { Store.setError("Pretraga nije uspela: ${e.message}"); emptyList() }
                if (results.isEmpty()) Store.setError("Nema rezultata za „$query“.")
                busy = null
            }
        }) { Text("Pretraži") }
        results.forEach { p ->
            Column(Modifier.fillMaxWidth().clickable {
                Store.setPlace(p.name, p.lat, p.lon); results = emptyList(); query = ""; refreshNow()
            }.padding(vertical = 8.dp)) {
                Text(p.name, fontWeight = FontWeight.SemiBold)
                Text(p.detail, style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider()
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                weather?.let { "Osveženo: " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(it.updatedAt) }
                    ?: "Prognoza još nije preuzeta",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
            )
            TextButton(enabled = s.hasPlace, onClick = { refreshNow() }) { Text("Osveži") }
        }
        busy?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Text("Podaci: Open-Meteo.com (CC BY 4.0), osvežava se na 30 min.", style = MaterialTheme.typography.labelSmall)
    }
}

// ---------------- Mali UI elementi ----------------

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (v, l) -> FilterChip(selected == v, { onSelect(v) }, { Text(l) }) }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) =
    FilterChip(on, { onChange(!on) }, { Text(label) })

@Composable
private fun SliderRow(label: String, value: Int, range: IntRange, unit: String, onChange: (Int) -> Unit) {
    Column {
        Row { Text(label, Modifier.weight(1f)); Text("$value $unit", style = MaterialTheme.typography.bodySmall) }
        Slider(value.toFloat(), { onChange(it.roundToInt()) }, valueRange = range.first.toFloat()..range.last.toFloat())
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        Switch(on, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorRow(selected: Long, onSelect: (Long) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        palette.forEach { c ->
            Box(
                Modifier.size(32.dp).background(Color(c), CircleShape)
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { onSelect(c) },
            )
        }
    }
}

@Composable
private fun PermRow(title: String, ok: Boolean, why: String, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text((if (ok) "✅ " else "⚠️ ") + title, fontWeight = FontWeight.SemiBold)
            Text(why, style = MaterialTheme.typography.bodySmall)
        }
        if (!ok) TextButton(onClick = onFix) { Text("Dozvoli") }
    }
}

// ---------------- Lokacija (pomoćne) ----------------

@SuppressLint("MissingPermission")
private suspend fun currentLocation(ctx: Context): Location? {
    if (ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val lm = ctx.getSystemService(LocationManager::class.java)
    val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER)
        .filter { try { lm.isProviderEnabled(it) } catch (_: Exception) { false } }
    if (Build.VERSION.SDK_INT >= 30) {
        for (p in providers) {
            val loc = withTimeoutOrNull(15_000) {
                suspendCancellableCoroutine<Location?> { cont -> lm.getCurrentLocation(p, null, ctx.mainExecutor) { cont.resume(it) } }
            }
            if (loc != null) return loc
        }
    }
    return providers.mapNotNull { try { lm.getLastKnownLocation(it) } catch (_: Exception) { null } }.maxByOrNull { it.time }
}

private fun cityName(ctx: Context, loc: Location): String? = try {
    @Suppress("DEPRECATION")
    Geocoder(ctx, Locale.forLanguageTag("sr-Latn-RS")).getFromLocation(loc.latitude, loc.longitude, 1)
        ?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
} catch (_: Exception) { null }

