package com.aodvreme

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
                Surface(Modifier.fillMaxWidth()) { SettingsScreen() }
            }
        }
    }
}

private data class Perms(val overlay: Boolean, val notifications: Boolean, val battery: Boolean)

@Composable
private fun SettingsScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by Store.settings.collectAsStateWithLifecycle()
    val weather by Store.weather.collectAsStateWithLifecycle()
    val error by Store.error.collectAsStateWithLifecycle()

    fun readPerms() = Perms(
        overlay = Settings.canDrawOverlays(ctx),
        notifications = androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled(),
        battery = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName),
    )
    var perms by remember { mutableStateOf(readPerms()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { perms = readPerms() }

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var busy by remember { mutableStateOf<String?>(null) }

    fun refreshNow() = scope.launch {
        busy = "Preuzimam prognozu…"
        withContext(Dispatchers.IO) { Store.refreshIfStale(0) }
        busy = null
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { perms = readPerms() }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) { Store.setError("Lokacija nije dozvoljena – upišite grad ručno."); return@rememberLauncherForActivityResult }
        scope.launch {
            busy = "Određujem lokaciju…"
            val loc = currentLocation(ctx)
            if (loc == null) {
                Store.setError("Lokacija nije dostupna. Uključite lokaciju ili upišite grad.")
            } else {
                val name = withContext(Dispatchers.IO) { cityName(ctx, loc) } ?: "Moja lokacija"
                Store.setPlace(name, loc.latitude, loc.longitude)
                withContext(Dispatchers.IO) { Store.refreshIfStale(0) }
            }
            busy = null
        }
    }

    Column(
        Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("AOD Vreme", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        // Pregled
        Box(
            Modifier.fillMaxWidth().background(Color.Black, RoundedCornerShape(16.dp)).padding(vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            AodContent(LocalDateTime.now(), DateFormat.is24HourFormat(ctx), weather, settings.placeName, null, scale = 0.7f)
        }

        Card {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Prikazuj kad se ekran ugasi", fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            !perms.overlay -> "Prvo dozvolite „Prikaz preko drugih aplikacija“ (ispod)."
                            !settings.hasPlace -> "Izaberite grad (ispod)."
                            settings.enabled -> "Uključeno."
                            else -> "Isključeno."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = settings.enabled,
                    enabled = perms.overlay || settings.enabled,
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

        Section("Dozvole") {
            PermRow("Prikaz preko drugih aplikacija (obavezno)", perms.overlay,
                "Potrebno da bi se sat pojavio kad se ekran ugasi.") {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            }
            PermRow("Bez ograničenja baterije", perms.battery, "Da Samsung ne ugasi aplikaciju u pozadini.") {
                @SuppressLint("BatteryLife")
                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                try { ctx.startActivity(i) } catch (_: Exception) { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            }
            PermRow("Obaveštenja", perms.notifications, "Android traži stalno obaveštenje dok servis radi (može se sakriti).") {
                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            }
        }

        Section("Lokacija za prognozu") {
            Text(if (settings.hasPlace) "Izabrano: ${settings.placeName}" else "Nije izabrano", fontWeight = FontWeight.SemiBold)
            OutlinedButton(onClick = { locLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) { Text("Koristi moju lokaciju") }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("ili upišite grad (npr. Beograd)") })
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
                TextButton(enabled = settings.hasPlace, onClick = { refreshNow() }) { Text("Osveži") }
            }
            busy?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Text("Podaci: Open-Meteo.com (CC BY 4.0), osvežava se na 30 min.", style = MaterialTheme.typography.labelSmall)
        }

        Section("Izgled i baterija") {
            Text("Osvetljenost: ${settings.brightnessPct}%")
            Slider(settings.brightnessPct.toFloat(), { v -> Store.update { it.copy(brightnessPct = v.toInt()) } }, valueRange = 1f..40f)
            Text("Ugasi posle")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Nikad", 15 to "15 min", 30 to "30 min", 60 to "1 h", 120 to "2 h").forEach { (m, l) ->
                    FilterChip(settings.timeoutMin == m, { Store.update { it.copy(timeoutMin = m) } }, { Text(l) })
                }
            }
            Text("Ne prikazuj kad je baterija ispod (osim na punjaču)")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0 to "Uvek prikaži", 15 to "15%", 30 to "30%").forEach { (p, l) ->
                    FilterChip(settings.minBatteryPct == p, { Store.update { it.copy(minBatteryPct = p) } }, { Text(l) })
                }
            }
            OutlinedButton(onClick = { ctx.startActivity(Intent(ctx, AodActivity::class.java)) }) { Text("Probaj prikaz sada") }
        }

        Section("Kako se koristi") {
            Text("• Ugasite ekran – pojavljuje se sat sa temperaturom i vremenom.")
            Text("• Dodir na ekran → otključavanje (otisak/lice/PIN).")
            Text("• Power dugme dok je sat prikazan → ekran se gasi potpuno, do sledećeg paljenja.")
            Text("• Ne prikazuje se tokom poziva.")
        }

        Section("Samsung podešavanja") {
            Text("1. Isključite Samsungov AOD da se ne preklapaju: Podešavanja → Zaključani ekran i AOD → Always On Display → isključeno.")
            Text("2. Podešavanja → Baterija → Ograničenja upotrebe u pozadini → Aplikacije koje nikad ne miruju → dodajte AOD Vreme.")
            Text("3. Ako se prikaz ne pojavljuje: Podešavanja → Aplikacije → AOD Vreme → Baterija → Bez ograničenja.")
        }
    }
}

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
private fun PermRow(title: String, ok: Boolean, why: String, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text((if (ok) "✅ " else "⚠️ ") + title, fontWeight = FontWeight.SemiBold)
            Text(why, style = MaterialTheme.typography.bodySmall)
        }
        if (!ok) TextButton(onClick = onFix) { Text("Dozvoli") }
    }
}

@SuppressLint("MissingPermission")
private suspend fun currentLocation(ctx: android.content.Context): Location? {
    if (ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val lm = ctx.getSystemService(LocationManager::class.java)
    val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER)
        .filter { try { lm.isProviderEnabled(it) } catch (_: Exception) { false } }
    if (Build.VERSION.SDK_INT >= 30) {
        for (p in providers) {
            val loc = withTimeoutOrNull(15_000) {
                suspendCancellableCoroutine<Location?> { cont ->
                    lm.getCurrentLocation(p, null, ctx.mainExecutor) { cont.resume(it) }
                }
            }
            if (loc != null) return loc
        }
    }
    return providers.mapNotNull { try { lm.getLastKnownLocation(it) } catch (_: Exception) { null } }.maxByOrNull { it.time }
}

private fun cityName(ctx: android.content.Context, loc: Location): String? = try {
    @Suppress("DEPRECATION")
    Geocoder(ctx, Locale.forLanguageTag("sr-Latn-RS")).getFromLocation(loc.latitude, loc.longitude, 1)
        ?.firstOrNull()?.let { it.locality ?: it.subAdminArea ?: it.adminArea }
} catch (_: Exception) { null }
