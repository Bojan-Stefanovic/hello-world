package com.phoneguard

import com.phoneguard.ioc.IocDatabase
import com.phoneguard.ioc.IocMatch
import com.phoneguard.risk.RiskLevel
import com.phoneguard.risk.RiskRules
import com.phoneguard.scanner.AppInfo
import com.phoneguard.scanner.InstallSource
import com.phoneguard.scanner.PermGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CoreLogicTest {

    private fun app(
        pkg: String = "com.example.app",
        source: InstallSource = InstallSource.UNKNOWN,
        system: Boolean = false,
        launcher: Boolean = true,
        granted: List<PermGroup> = emptyList(),
        accessibility: Boolean = false,
        admin: Boolean = false,
        notif: Boolean = false,
    ) = AppInfo(
        packageName = pkg, label = pkg, versionName = "1", isSystem = system, isUpdatedSystem = false,
        installer = null, installSource = source, hasLauncherIcon = launcher,
        requestedGroups = granted.map { it.name }, grantedGroups = granted.map { it.name }, grantedPermissions = emptyList(),
        accessibility = accessibility, deviceAdmin = admin, notificationListener = notif, overlay = false,
        keyboard = false, usageAccess = false, defaultSms = false, canInstallUnknownApps = false,
        certSha256 = emptyList(), certSha1 = emptyList(), bgTrafficBytes = null, totalTrafficBytes = null,
        firstInstallTime = 0, lastUpdateTime = 0, targetSdk = 34,
    )

    private val iocText = File("src/main/assets/ioc.yaml").readText()

    @Test fun parsesBundledIoc() {
        val list = IocDatabase.parse(iocText)
        assertTrue("expected >100 entries, got ${list.size}", list.size > 100)
        val tts = list.first { it.name == "TheTruthSpy" }
        assertTrue("com.apspy.app" in tts.packages)
        assertTrue("31A6ECECD97CF39BC4126B8745CD94A7C30BF81C" in tts.certificates)
        assertTrue(list.sumOf { it.packages.size } > 500)
    }

    @Test fun iocMatchIsKnownThreat() {
        val entry = IocDatabase.parse(iocText).first { it.name == "TheTruthSpy" }
        val a = RiskRules().evaluate(app(source = InstallSource.PLAY), IocMatch(entry, "naziv paketa"))
        assertEquals(RiskLevel.KNOWN_THREAT, a.level)
        assertEquals(100, a.score)
    }

    @Test fun classicStalkerwarePatternIsSuspicious() {
        val a = RiskRules().evaluate(
            app(launcher = false, accessibility = true, admin = true,
                granted = listOf(PermGroup.MICROPHONE, PermGroup.BACKGROUND_LOCATION, PermGroup.SMS)),
            null,
        )
        assertEquals(RiskLevel.SUSPICIOUS, a.level)
        assertTrue(a.reasons.any { it.text.startsWith("OPASNA KOMBINACIJA") })
    }

    @Test fun playAppFromKnownPublisherIsSafe() {
        val a = RiskRules().evaluate(
            app(pkg = "com.whatsapp", source = InstallSource.PLAY,
                granted = listOf(PermGroup.CAMERA, PermGroup.MICROPHONE, PermGroup.CONTACTS, PermGroup.LOCATION)),
            null,
        )
        assertEquals(RiskLevel.SAFE, a.level)
    }

    @Test fun systemAppsGetLowerWeight() {
        val a = RiskRules().evaluate(
            app(pkg = "com.android.phone", source = InstallSource.SYSTEM, system = true, launcher = false,
                granted = listOf(PermGroup.SMS, PermGroup.CALL_LOG, PermGroup.CALLS, PermGroup.CONTACTS)),
            null,
        )
        assertEquals(RiskLevel.SAFE, a.level)
    }

    @Test fun sideloadedWithAccessibilityNeedsReview() {
        val a = RiskRules().evaluate(app(accessibility = true), null)
        assertTrue(a.level == RiskLevel.SUSPICIOUS || a.level == RiskLevel.REVIEW)
    }
}
