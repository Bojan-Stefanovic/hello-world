package com.phoneguard.scanner

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager

/** Saobraćaj po UID-u u poslednjih 7 dana (zahteva Usage pristup). */
object NetworkUsage {
    data class Usage(val background: Long, val total: Long)

    fun last7Days(context: Context): Map<Int, Usage>? {
        val nsm = context.getSystemService(NetworkStatsManager::class.java) ?: return null
        val end = System.currentTimeMillis()
        val start = end - 7L * 24 * 3600 * 1000
        val bg = HashMap<Int, Long>()
        val total = HashMap<Int, Long>()
        var anyOk = false
        @Suppress("DEPRECATION")
        for (type in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) {
            try {
                val stats = nsm.querySummary(type, null, start, end)
                anyOk = true
                val b = NetworkStats.Bucket()
                while (stats.hasNextBucket()) {
                    stats.getNextBucket(b)
                    val bytes = b.rxBytes + b.txBytes
                    total[b.uid] = (total[b.uid] ?: 0) + bytes
                    if (b.state == NetworkStats.Bucket.STATE_DEFAULT) {
                        bg[b.uid] = (bg[b.uid] ?: 0) + bytes
                    }
                }
                stats.close()
            } catch (_: Throwable) {
                // SecurityException bez Usage pristupa, ili nema tog tipa mreže
            }
        }
        if (!anyOk) return null
        return total.keys.associateWith { Usage(bg[it] ?: 0, total[it] ?: 0) }
    }
}
