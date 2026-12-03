package com.phoneguard.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.phoneguard.risk.RiskLevel
import com.phoneguard.ui.theme.color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun AppIcon(pkg: String, size: Dp = 40.dp) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, pkg) {
        value = withContext(Dispatchers.IO) {
            try { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() } catch (_: Exception) { null }
        }
    }
    val b = bmp
    if (b != null) Image(b, null, Modifier.size(size))
    else Icon(Icons.Default.Android, null, Modifier.size(size))
}

@Composable
fun LevelBadge(level: RiskLevel, score: Int? = null) {
    Box(
        Modifier.background(level.color(), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (score != null) "${level.label} · $score" else level.label,
            color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
        )
    }
}

fun formatTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

fun formatBytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> "%.1f MB".format(b / (1L shl 20).toDouble())
    b >= 1L shl 10 -> "%.0f KB".format(b / 1024.0)
    else -> "$b B"
}

/** Bezbedno otvaranje ekrana podešavanja (neki proizvođači ih nemaju). */
fun Context.openSettings(action: String, pkg: String? = null) {
    val tries = buildList {
        if (pkg != null) add(Intent(action, Uri.parse("package:$pkg")))
        add(Intent(action))
        add(Intent(Settings.ACTION_SETTINGS))
    }
    for (i in tries) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) {}
    }
    Toast.makeText(this, "Ekran podešavanja nije dostupan", Toast.LENGTH_SHORT).show()
}

fun Context.openAppDetails(pkg: String) = openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)

fun Context.uninstall(pkg: String) {
    try {
        startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        openAppDetails(pkg)
    }
}
