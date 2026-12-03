package com.phoneguard.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.phoneguard.risk.RiskLevel
import com.phoneguard.system.Severity

val ThreatRed = Color(0xFFC62828)
val SuspiciousOrange = Color(0xFFEF6C00)
val ReviewAmber = Color(0xFFF9A825)
val SafeGreen = Color(0xFF2E7D32)

fun RiskLevel.color() = when (this) {
    RiskLevel.KNOWN_THREAT -> ThreatRed
    RiskLevel.SUSPICIOUS -> SuspiciousOrange
    RiskLevel.REVIEW -> ReviewAmber
    RiskLevel.SAFE -> SafeGreen
}

fun Severity.color() = when (this) {
    Severity.DANGER -> ThreatRed
    Severity.WARNING -> SuspiciousOrange
    Severity.INFO -> Color(0xFF1565C0)
    Severity.OK -> SafeGreen
}

@Composable
fun PhoneGuardTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFF81C784))
        else -> lightColorScheme(primary = Color(0xFF1B5E20))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
