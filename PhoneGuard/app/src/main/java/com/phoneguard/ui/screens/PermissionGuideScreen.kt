package com.phoneguard.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phoneguard.ui.MainViewModel
import com.phoneguard.ui.openSettings
import com.phoneguard.ui.theme.SafeGreen
import com.phoneguard.ui.theme.SuspiciousOrange

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionGuideScreen(vm: MainViewModel, onBack: () -> Unit) {
    val perms by vm.perms.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.refreshPermissions()
        if (!it) ctx.openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Vodič za dozvole") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Nazad") } })
    }) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("PhoneGuard ne traži internet i ništa ne šalje van telefona. Sledeće dozvole služe samo za lokalnu analizu.")

            Section("1. Pristup podacima o korišćenju") {
                Status(perms.usageAccess)
                Text("Zašto: omogućava merenje pozadinskog mrežnog saobraćaja svake aplikacije (poslednjih 7 dana) i da Monitor zabeleži koja je aplikacija bila u prvom planu kada se uključila kamera ili mikrofon.")
                Text("Kako: na sledećem ekranu pronađite PhoneGuard i uključite „Dozvoli praćenje korišćenja“.")
                Button(onClick = { ctx.openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS) }) { Text("Otvori podešavanje") }
            }

            Section("2. Obaveštenja") {
                Status(perms.notifications)
                Text("Zašto: Monitor vam šalje UPOZORENJE kada se kamera ili mikrofon uključe dok je ekran ugašen. Android takođe zahteva stalno obaveštenje dok praćenje radi.")
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("Dozvoli obaveštenja") }
                OutlinedButton(onClick = {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) { ctx.openSettings(Settings.ACTION_SETTINGS) }
                }) { Text("Podešavanja obaveštenja") }
            }

            Section("3. Rad u pozadini (preporučeno)") {
                Text("Zašto: neki proizvođači (Samsung, Xiaomi, Huawei…) gase pozadinske servise radi štednje baterije. Isključite optimizaciju baterije za PhoneGuard da bi Monitor radio pouzdano.")
                OutlinedButton(onClick = { ctx.openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) }) {
                    Text("Optimizacija baterije")
                }
            }

            Section("4. Ograničena podešavanja (Android 13+)") {
                Text("Pošto je PhoneGuard instaliran iz APK fajla, Android može blokirati neka podešavanja. Ako je dugme za Usage pristup sivo: Podešavanja → Aplikacije → PhoneGuard → meni (⋮) → „Dozvoli ograničena podešavanja“.")
                OutlinedButton(onClick = { ctx.openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, ctx.packageName) }) {
                    Text("Informacije o aplikaciji")
                }
            }
        }
    }
}

@Composable
private fun Status(ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.Error, null, tint = if (ok) SafeGreen else SuspiciousOrange)
        Spacer(Modifier.width(6.dp))
        Text(if (ok) "Dozvoljeno" else "Nije dozvoljeno", fontWeight = FontWeight.Bold, color = if (ok) SafeGreen else SuspiciousOrange)
    }
}
