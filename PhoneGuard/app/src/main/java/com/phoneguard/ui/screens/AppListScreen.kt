package com.phoneguard.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phoneguard.risk.RiskLevel
import com.phoneguard.ui.AppIcon
import com.phoneguard.ui.LevelBadge
import com.phoneguard.ui.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppListScreen(vm: MainViewModel, onOpen: (String) -> Unit) {
    val results by vm.results.collectAsStateWithLifecycle()
    var levelFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    val filtered = remember(results, levelFilter, showSystem, query) {
        results.filter { r ->
            (levelFilter == null || r.level.name == levelFilter) &&
                (showSystem || !r.info.isSystem || r.level != RiskLevel.SAFE) &&
                (query.isBlank() || r.info.label.contains(query, true) || r.info.packageName.contains(query, true))
        }.sortedWith(compareByDescending<com.phoneguard.data.AppResult> { it.level.order }.thenByDescending { it.score })
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Aplikacije (${filtered.size})") }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Pretraga po imenu ili paketu") },
                leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true,
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(levelFilter == null, { levelFilter = null }, { Text("Sve") })
                RiskLevel.entries.forEach { l ->
                    val n = results.count { it.level == l }
                    FilterChip(levelFilter == l.name, { levelFilter = if (levelFilter == l.name) null else l.name },
                        { Text("${l.label} ($n)") })
                }
                FilterChip(showSystem, { showSystem = !showSystem }, { Text("Sistemske") })
            }
            if (results.isEmpty()) {
                Text("Još nema rezultata. Pokrenite skeniranje na početnom ekranu.", Modifier.padding(16.dp))
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(filtered, key = { it.info.packageName }) { r ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpen(r.info.packageName) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(r.info.packageName)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.info.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(r.info.packageName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (r.level != RiskLevel.SAFE) Text(
                                r.reasons.maxByOrNull { it.points }?.text.orEmpty(),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        LevelBadge(r.level, r.score)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
