package com.phoneguard.data

import android.content.Context
import com.phoneguard.ioc.IocDatabase
import com.phoneguard.risk.RiskRules
import com.phoneguard.scanner.AppScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ScanRepository(
    private val context: Context,
    private val db: AppDatabase,
    val ioc: IocDatabase,
    private val prefs: Prefs,
    val rules: RiskRules = RiskRules(),
) {
    val results = db.apps().observeAll()
    fun observe(pkg: String) = db.apps().observe(pkg)

    suspend fun scan(onProgress: (Int, Int, String) -> Unit): Int = withContext(Dispatchers.Default) {
        if (ioc.size == 0) ioc.load()
        val now = System.currentTimeMillis()
        val apps = AppScanner(context).scan(onProgress)
        val results = apps.map { info ->
            val match = ioc.match(info.packageName, info.certSha1, info.certSha256)
            val a = rules.evaluate(info, match)
            AppResult(info, a.score, a.level, a.reasons, match?.entry?.name, now)
        }
        db.apps().replaceAll(results)
        prefs.lastScan = now
        results.size
    }
}
