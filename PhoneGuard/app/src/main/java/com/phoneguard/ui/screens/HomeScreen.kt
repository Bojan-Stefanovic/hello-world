package com.phoneguard.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.phoneguard.risk.RiskLevel
import com.phoneguard.system.Severity
import com.phoneguard.ui.AppIcon
import com.phoneguard.ui.LevelBadge
import com.phoneguard.ui.MainViewModel
import com.phoneguard.ui.ScanState
import com.phoneguard.ui.formatTime
import com.phoneguard.ui.theme.ReviewAmber
import com.phoneguard.ui.theme.SafeGreen
import com.phoneguard.ui.theme.SuspiciousOrange
import com.phoneguard.ui.theme.ThreatRed
import com.phoneguard.ui.theme.color
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel, onOpenApp: (String) -> Unit, onNavigate: (String) -> Unit) {
    val results by vm.results.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val checks by vm.checks.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val ioc by vm.ioc.collectAsStateWithLifecycle()
    val perms by vm.perms.collectAsStateWithLifecycle()
    val lastScan by vm.lastScan.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importIoc(uri)
    }

    val threats = results.count { it.level == RiskLevel.KNOWN_THREAT }
    val suspicious = results.count { it.level == RiskLevel.SUSPICIOUS }
    val review = results.count { it.level == RiskLevel.REVIEW }
    val sysIssues = checks.filter { it.severity == Severity.DANGER || it.severity == Severity.WARNING }
    val badEvents = events.filter { it.suspicious }
    val flagged = results.filter { it.level == RiskLevel.KNOWN_THREAT || it.level == RiskLevel.SUSPICIOUS || it.level == RiskLevel.REVIEW }

    Scaffold(topBar = {
        TopAppBar(title = { Text("PhoneGuard") }, actions = {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Meni") }
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Izvezi izveštaj (TXT)") }, onClick = {
                    menu = false; scope.launch { ctx.startActivity(vm.exportIntent(json = false)) }
                })
                DropdownMenuItem(text = { Text("Izvezi izveštaj (JSON)") }, onClick = {
                    menu = false; scope.launch { ctx.startActivity(vm.exportIntent(json = true)) }
                })
                DropdownMenuItem(text = { Text("Vodič za dozvole") }, onClick = { menu = false; onNavigate("guide") })
            }
        })
    }) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!perms.usageAccess || !perms.notifications) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Potrebne su dozvole", fontWeight = FontWeight.Bold)
                        if (!perms.usageAccess) Text("• Pristup podacima o korišćenju – za mrežni saobraćaj i aplikaciju u prvom planu.")
                        if (!perms.notifications) Text("• Obaveštenja – za upozorenja o kameri i mikrofonu.")
                        TextButton(onClick = { onNavigate("guide") }) { Text("Podesi dozvole") }
                    }
                }
            }

            // ---- Ukupni status ----
            val (color, icon, title, subtitle) = when {
                lastScan == 0L -> Quad(MaterialTheme.colorScheme.primary, Icons.Default.Search, "Još nije skenirano", "Pokrenite prvo skeniranje.")
                threats > 0 -> Quad(ThreatRed, Icons.Default.Dangerous, "Pronađena poznata pretnja!", "$threats aplikacija se poklapa sa bazom stalkerware-a.")
                suspicious > 0 -> Quad(SuspiciousOrange, Icons.Default.Warning, "Pronađene sumnjive aplikacije", "$suspicious sumnjivih, $review za proveru.")
                review > 0 || sysIssues.isNotEmpty() || badEvents.isNotEmpty() -> Quad(ReviewAmber, Icons.Default.Warning, "Ima stavki za proveru", "Pregledajte nalaze ispod.")
                else -> Quad(SafeGreen, Icons.Default.CheckCircle, "Sve izgleda u redu", "Nisu pronađene sumnjive stavke.")
            }
            Card(colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.15f))) {
                Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = color, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
                        Text(subtitle)
                        if (lastScan > 0) Text("Poslednje skeniranje: ${formatTime(lastScan)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // ---- Skeniranje ----
            when (val s = scan) {
                is ScanState.Running -> Column {
                    Text(if (s.total > 0) "Skeniram ${s.done}/${s.total}: ${s.current}" else "Pripremam skeniranje…",
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    if (s.total > 0) LinearProgressIndicator(progress = { s.done / s.total.toFloat() }, Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                else -> {
                    Button(onClick = vm::startScan, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                        Icon(Icons.Default.Search, null); Spacer(Modifier.width(8.dp))
                        Text("Skeniraj", style = MaterialTheme.typography.titleMedium)
                    }
                    if (s is ScanState.Error) Text("Greška: ${s.message}", color = ThreatRed)
                }
            }

            // ---- Brojke ----
            if (lastScan > 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Counter("Pretnje", threats, ThreatRed, Modifier.weight(1f)) { onNavigate("apps") }
                Counter("Sumnjivo", suspicious, SuspiciousOrange, Modifier.weight(1f)) { onNavigate("apps") }
                Counter("Za proveru", review, ReviewAmber, Modifier.weight(1f)) { onNavigate("apps") }
                Counter("Ukupno", results.size, MaterialTheme.colorScheme.primary, Modifier.weight(1f)) { onNavigate("apps") }
            }

            // ---- Šta je pronađeno ----
            if (flagged.isNotEmpty() || sysIssues.isNotEmpty() || badEvents.isNotEmpty()) {
                Text("Šta je pronađeno", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Card {
                    Column {
                        flagged.take(15).forEach { r ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onOpenApp(r.info.packageName) }.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AppIcon(r.info.packageName, 36.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(r.info.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(r.reasons.maxByOrNull { it.points }?.text.orEmpty(), style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(Modifier.width(8.dp))
                                LevelBadge(r.level, r.score)
                            }
                            HorizontalDivider()
                        }
                        if (flagged.size > 15) TextButton(onClick = { onNavigate("apps") }, Modifier.padding(4.dp)) {
                            Text("Prikaži sve (${flagged.size})")
                        }
                        sysIssues.forEach { c ->
                            Row(Modifier.fillMaxWidth().clickable { onNavigate("system") }.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, null, tint = c.severity.color())
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(c.title, fontWeight = FontWeight.SemiBold)
                                    Text(c.summary, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            HorizontalDivider()
                        }
                        if (badEvents.isNotEmpty()) Row(
                            Modifier.fillMaxWidth().clickable { onNavigate("monitor") }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Warning, null, tint = ThreatRed)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Kamera/mikrofon pri ugašenom ekranu", fontWeight = FontWeight.SemiBold)
                                Text("${badEvents.size} sumnjivih događaja, poslednji ${formatTime(badEvents.first().startTime)}",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            // ---- IOC baza ----
            Card {
                Column(Modifier.padding(16.dp)) {
                    Text("Baza poznatih pretnji (IOC)", fontWeight = FontWeight.Bold)
                    Text("${ioc.entries} porodica stalkerware-a, ${ioc.packages} paketa, ${ioc.certs} sertifikata")
                    Text("Izvor: ${ioc.source}", style = MaterialTheme.typography.bodySmall)
                    Text("Format: Echap stalkerware-indicators (ioc.yaml), CC BY 4.0", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Učitaj iz fajla") }
                        TextButton(onClick = vm::resetIoc) { Text("Vrati ugrađenu") }
                    }
                }
            }
            Text(
                "PhoneGuard nikada ništa ne briše sam i nema pristup internetu – svi podaci ostaju na telefonu.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class Quad(val color: Color, val icon: ImageVector, val title: String, val subtitle: String)

@Composable
private fun Counter(label: String, n: Int, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.clickable(onClick = onClick)) {
        Column(Modifier.padding(vertical = 12.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$n", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = if (n > 0) color else Color.Gray)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
