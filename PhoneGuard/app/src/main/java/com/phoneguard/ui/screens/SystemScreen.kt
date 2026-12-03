package com.phoneguard.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.phoneguard.system.Severity
import com.phoneguard.ui.MainViewModel
import com.phoneguard.ui.openSettings
import com.phoneguard.ui.theme.color

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemScreen(vm: MainViewModel) {
    val checks by vm.checks.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(title = { Text("Provera sistema") }, actions = {
            IconButton(onClick = vm::refreshSystem) { Icon(Icons.Default.Refresh, "Osveži") }
        })
    }) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(checks.sortedByDescending { it.severity.ordinal }, key = { it.id }) { c ->
                Section(c.title) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            when (c.severity) {
                                Severity.OK -> Icons.Default.CheckCircle
                                Severity.INFO -> Icons.Default.Info
                                else -> Icons.Default.Warning
                            }, null, tint = c.severity.color(),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(c.severity.label, color = c.severity.color(), fontWeight = FontWeight.Bold)
                    }
                    Text(c.summary)
                    c.details.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    c.settingsAction?.let { a -> OutlinedButton(onClick = { ctx.openSettings(a) }) { Text("Otvori podešavanja") } }
                }
            }
            item { Spacer(Modifier.padding(8.dp)) }
        }
    }
}
