package com.phoneguard.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phoneguard.data.SensorEvent
import com.phoneguard.data.SensorType
import com.phoneguard.ui.MainViewModel
import com.phoneguard.ui.theme.ThreatRed
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonitorScreen(vm: MainViewModel, onGuide: () -> Unit) {
    val running by vm.monitorRunning.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val perms by vm.perms.collectAsStateWithLifecycle()
    var onlySuspicious by rememberSaveable { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val shown = if (onlySuspicious) events.filter { it.suspicious } else events
    val notifLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { vm.refreshPermissions() }
    val toggle: (Boolean) -> Unit = { on ->
        if (on && !perms.notifications && android.os.Build.VERSION.SDK_INT >= 33) {
            notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        vm.setMonitor(on)
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Obrisati dnevnik?") },
        text = { Text("Biće obrisani samo zapisi PhoneGuard dnevnika događaja.") },
        confirmButton = { TextButton(onClick = { vm.clearEvents(); confirmClear = false }) { Text("Obriši") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Otkaži") } },
    )

    Scaffold(topBar = {
        TopAppBar(title = { Text("Kamera i mikrofon") }, actions = {
            IconButton(onClick = { confirmClear = true }) { Icon(Icons.Default.DeleteSweep, "Obriši dnevnik") }
        })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Card {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Praćenje u pozadini", fontWeight = FontWeight.Bold)
                            Text(if (running) "Aktivno – beleži svako uključivanje kamere i mikrofona."
                                else "Isključeno.", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(running, onCheckedChange = toggle)
                    }
                }
            }
            if (!perms.usageAccess || !perms.notifications) item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        if (!perms.usageAccess) Text("Bez „Pristupa podacima o korišćenju“ ne može se utvrditi koja je aplikacija bila u prvom planu.")
                        if (!perms.notifications) Text("Obaveštenja su isključena – upozorenja neće stizati.")
                        TextButton(onClick = onGuide) { Text("Vodič za dozvole") }
                    }
                }
            }
            item {
                Text(
                    "Upozorenje stiže kada se kamera ili mikrofon uključe dok je ekran ugašen, telefon zaključan, ili je u prvom planu početni ekran.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!onlySuspicious, { onlySuspicious = false }, { Text("Svi (${events.size})") })
                    FilterChip(onlySuspicious, { onlySuspicious = true }, { Text("Sumnjivi (${events.count { it.suspicious }})") })
                }
            }
            if (shown.isEmpty()) item { Text("Nema zabeleženih događaja.", Modifier.padding(vertical = 16.dp)) }
            var lastDay: String? = null
            shown.forEach { e ->
                val day = DateFormat.getDateInstance(DateFormat.FULL).format(Date(e.startTime))
                if (day != lastDay) {
                    lastDay = day
                    item(key = "d$day") { Text(day, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp)) }
                }
                item(key = e.id) { TimelineItem(e) }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun TimelineItem(e: SensorEvent) {
    val tf = DateFormat.getTimeInstance(DateFormat.MEDIUM)
    val color = if (e.suspicious) ThreatRed else MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(32.dp)) {
            Box(Modifier.size(12.dp).background(color, CircleShape))
            Box(Modifier.width(2.dp).fillMaxHeight().background(color.copy(alpha = 0.3f)))
        }
        Card(
            Modifier.weight(1f).padding(bottom = 4.dp),
            colors = if (e.suspicious) CardDefaults.cardColors(containerColor = ThreatRed.copy(alpha = 0.12f)) else CardDefaults.cardColors(),
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (e.sensor == SensorType.CAMERA) Icons.Default.Videocam else Icons.Default.Mic, null, tint = color)
                    Spacer(Modifier.width(8.dp))
                    Text(e.sensor.label, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    val end = e.endTime
                    Text(
                        tf.format(Date(e.startTime)) + " – " + (end?.let { tf.format(Date(it)) } ?: "u toku"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                e.endTime?.let { Text("Trajanje: ${duration(it - e.startTime)}", style = MaterialTheme.typography.bodySmall) }
                Text("U prvom planu: ${e.foregroundLabel ?: e.foregroundPackage ?: "nepoznato"}", style = MaterialTheme.typography.bodySmall)
                val flags = listOfNotNull(
                    "Ekran ugašen".takeIf { e.screenOff }, "Zaključan".takeIf { e.locked },
                    "Početni ekran".takeIf { e.launcherInForeground },
                )
                if (flags.isNotEmpty()) Text("⚠ " + flags.joinToString(" · "), color = ThreatRed, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodySmall)
                e.detail?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Color.Gray) }
            }
        }
    }
}

private fun duration(ms: Long): String {
    val s = ms / 1000
    return when {
        s < 60 -> "$s s"
        s < 3600 -> "${s / 60} min ${s % 60} s"
        else -> "${s / 3600} h ${(s % 3600) / 60} min"
    }
}
