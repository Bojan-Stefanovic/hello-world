package com.phoneguard.ui.screens

import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.phoneguard.PhoneGuardApp
import com.phoneguard.scanner.PermGroup
import com.phoneguard.ui.AppIcon
import com.phoneguard.ui.LevelBadge
import com.phoneguard.ui.MainViewModel
import com.phoneguard.ui.formatBytes
import com.phoneguard.ui.formatTime
import com.phoneguard.ui.openAppDetails
import com.phoneguard.ui.openSettings
import com.phoneguard.ui.theme.ThreatRed
import com.phoneguard.ui.theme.color
import com.phoneguard.ui.uninstall

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailScreen(@Suppress("UNUSED_PARAMETER") vm: MainViewModel, pkg: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val flow = remember(pkg) { (ctx.applicationContext as PhoneGuardApp).container.repository.observe(pkg) }
    val r by flow.collectAsState(initial = null)

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(r?.info?.label ?: pkg) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Nazad") } },
        )
    }) { pad ->
        val res = r
        if (res == null) {
            Text("Aplikacija nije u rezultatima (možda je deinstalirana). Pokrenite novo skeniranje.", Modifier.padding(pad).padding(16.dp))
            return@Scaffold
        }
        val i = res.info
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(i.packageName, 56.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(i.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    SelectionContainer { Text(i.packageName, style = MaterialTheme.typography.bodySmall) }
                    Text("Verzija ${i.versionName}", style = MaterialTheme.typography.bodySmall)
                }
                LevelBadge(res.level, res.score)
            }

            // ---- Akcije (aplikacija nikad ništa ne briše sama) ----
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { ctx.openAppDetails(i.packageName) }, Modifier.weight(1f)) {
                    Icon(Icons.Default.Settings, null); Spacer(Modifier.width(6.dp)); Text("Podešavanja")
                }
                Button(
                    onClick = { ctx.uninstall(i.packageName) }, Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = ThreatRed),
                ) { Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("Deinstaliraj") }
            }
            if (i.deviceAdmin) Text(
                "Ova aplikacija je administrator uređaja: pre deinstalacije je isključite u Bezbednost → Aplikacije administratora uređaja.",
                color = ThreatRed, style = MaterialTheme.typography.bodySmall,
            )

            Section("Zašto ovaj skor (${res.score}/100)") {
                res.reasons.forEach { reason ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text(if (reason.points > 0) "+${reason.points}" else "•", Modifier.width(40.dp),
                            fontWeight = FontWeight.Bold, color = res.level.color())
                        Text(reason.text)
                    }
                }
            }

            val special = listOfNotNull(
                ("Pristupačnost" to Settings.ACTION_ACCESSIBILITY_SETTINGS).takeIf { i.accessibility },
                ("Administrator uređaja" to Settings.ACTION_SECURITY_SETTINGS).takeIf { i.deviceAdmin },
                ("Pristup obaveštenjima" to Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).takeIf { i.notificationListener },
                ("Tastatura" to Settings.ACTION_INPUT_METHOD_SETTINGS).takeIf { i.keyboard },
                ("Prikaz preko drugih aplikacija" to Settings.ACTION_MANAGE_OVERLAY_PERMISSION).takeIf { i.overlay },
                ("Pristup podacima o korišćenju" to Settings.ACTION_USAGE_ACCESS_SETTINGS).takeIf { i.usageAccess },
                ("Instalacija nepoznatih aplikacija" to Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).takeIf { i.canInstallUnknownApps },
                ("Podrazumevana SMS aplikacija" to Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).takeIf { i.defaultSms },
            )
            if (special.isNotEmpty()) Section("Posebni pristupi – isključite ako ih niste vi dali") {
                special.forEach { (label, action) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("• $label", Modifier.weight(1f))
                        val withPkg = action == Settings.ACTION_MANAGE_OVERLAY_PERMISSION ||
                            action == Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES
                        OutlinedButton(onClick = { ctx.openSettings(action, if (withPkg) i.packageName else null) }) { Text("Otvori") }
                    }
                }
            }

            Section("Dozvole") {
                if (i.requestedGroups.isEmpty()) Text("Ne traži osetljive dozvole.")
                PermGroup.entries.filter { i.requested(it) }.forEach { g ->
                    Text("• ${g.label}: " + if (i.granted(g)) "DODELJENA" else "tražena, nije dodeljena",
                        fontWeight = if (i.granted(g)) FontWeight.SemiBold else FontWeight.Normal)
                }
                if (i.grantedPermissions.isNotEmpty()) Text(
                    i.grantedPermissions.joinToString(", "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Section("Detalji") {
                Fact("Izvor instalacije", i.installSource.label + (i.installer?.let { " ($it)" } ?: ""))
                Fact("Sistemska", if (i.isSystem) "da" + if (i.isUpdatedSystem) " (ažurirana)" else "" else "ne")
                Fact("Ikona u meniju", if (i.hasLauncherIcon) "da" else "NE – skrivena")
                Fact("Pozadinski saobraćaj (7 dana)", i.bgTrafficBytes?.let(::formatBytes) ?: "nepoznato (treba Usage pristup)")
                Fact("Ukupan saobraćaj (7 dana)", i.totalTrafficBytes?.let(::formatBytes) ?: "nepoznato")
                Fact("Instalirana", formatTime(i.firstInstallTime))
                Fact("Ažurirana", formatTime(i.lastUpdateTime))
                Fact("Target SDK", i.targetSdk.toString())
                res.iocName?.let { Fact("IOC poklapanje", it) }
                Text("SHA-256 sertifikata:", fontWeight = FontWeight.SemiBold)
                SelectionContainer {
                    Text(i.certSha256.joinToString("\n").ifEmpty { "—" }, fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row { Text("$label: ", fontWeight = FontWeight.SemiBold); Text(value) }
}

