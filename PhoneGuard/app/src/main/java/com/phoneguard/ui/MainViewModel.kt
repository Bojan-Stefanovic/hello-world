package com.phoneguard.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.phoneguard.PhoneGuardApp
import com.phoneguard.data.AppResult
import com.phoneguard.data.SensorEvent
import com.phoneguard.export.ReportExporter
import com.phoneguard.monitor.SensorMonitorService
import com.phoneguard.system.CheckResult
import com.phoneguard.system.SystemChecks
import com.phoneguard.util.Access
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val done: Int, val total: Int, val current: String) : ScanState
    data class Error(val message: String) : ScanState
}

data class IocInfo(val entries: Int, val packages: Int, val certs: Int, val source: String)

data class PermissionState(val usageAccess: Boolean, val notifications: Boolean)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as PhoneGuardApp).container
    private val repo = container.repository
    private val prefs = container.prefs

    val results: StateFlow<List<AppResult>> =
        repo.results.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val events: StateFlow<List<SensorEvent>> =
        container.db.events().observeRecent().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val monitorRunning: StateFlow<Boolean> = SensorMonitorService.running

    private val _scan = MutableStateFlow<ScanState>(ScanState.Idle)
    val scan = _scan.asStateFlow()
    private val _checks = MutableStateFlow<List<CheckResult>>(emptyList())
    val checks = _checks.asStateFlow()
    private val _ioc = MutableStateFlow(IocInfo(0, 0, 0, "—"))
    val ioc = _ioc.asStateFlow()
    private val _perms = MutableStateFlow(PermissionState(false, false))
    val perms = _perms.asStateFlow()
    private val _lastScan = MutableStateFlow(prefs.lastScan)
    val lastScan = _lastScan.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try { repo.ioc.load() } catch (e: Exception) { _message.value = "IOC baza nije učitana: ${e.message}" }
            refreshIoc()
        }
        refreshPermissions()
        refreshSystem()
    }

    fun consumeMessage() { _message.value = null }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        _perms.value = PermissionState(Access.hasUsageAccess(ctx), Access.hasNotificationPermission(ctx))
    }

    private fun refreshIoc() {
        val i = repo.ioc
        _ioc.value = IocInfo(i.size, i.packageCount, i.certCount, i.source)
    }

    fun startScan() {
        if (_scan.value is ScanState.Running) return
        _scan.value = ScanState.Running(0, 0, "")
        viewModelScope.launch {
            try {
                val n = repo.scan { d, t, l -> _scan.value = ScanState.Running(d, t, l) }
                _lastScan.value = prefs.lastScan
                _scan.value = ScanState.Idle
                _message.value = "Skenirano $n aplikacija."
                refreshSystem()
            } catch (e: Exception) {
                _scan.value = ScanState.Error(e.message ?: e.toString())
            }
        }
    }

    fun refreshSystem() {
        viewModelScope.launch(Dispatchers.Default) {
            val unknown = results.value.filter { it.info.canInstallUnknownApps }.map { "${it.info.label} (${it.info.packageName})" }
            _checks.value = SystemChecks(getApplication()).runAll(unknown)
        }
    }

    fun importIoc(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _message.value = try {
                val n = repo.ioc.importFrom(uri)
                refreshIoc()
                "Učitana IOC baza: $n unosa. Pokrenite skeniranje ponovo."
            } catch (e: Exception) {
                "Greška pri učitavanju: ${e.message}"
            }
        }
    }

    fun resetIoc() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.ioc.resetToBundled(); refreshIoc()
            _message.value = "Vraćena ugrađena IOC baza."
        }
    }

    fun setMonitor(on: Boolean) {
        val ctx = getApplication<Application>()
        prefs.monitorEnabled = on
        if (on) SensorMonitorService.start(ctx) else SensorMonitorService.stop(ctx)
    }

    /** Ako je praćenje bilo uključeno, a servis ne radi (npr. posle ažuriranja), pokreni ga. */
    fun ensureMonitor() {
        if (prefs.monitorEnabled && !SensorMonitorService.running.value) {
            try { SensorMonitorService.start(getApplication()) } catch (_: Exception) {}
        }
    }

    fun clearEvents() = viewModelScope.launch(Dispatchers.IO) { container.db.events().clear() }

    suspend fun exportIntent(json: Boolean): Intent = withContext(Dispatchers.IO) {
        val ctx = getApplication<Application>()
        val apps = container.db.apps().all()
        val ev = container.db.events().all()
        val checks = _checks.value
        if (json) ReportExporter.share(ctx, ReportExporter.json(apps, checks, ev, prefs.lastScan), "json")
        else ReportExporter.share(ctx, ReportExporter.txt(apps, checks, ev, prefs.lastScan), "txt")
    }
}
