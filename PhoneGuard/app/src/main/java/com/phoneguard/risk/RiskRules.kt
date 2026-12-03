package com.phoneguard.risk

import com.phoneguard.ioc.IocMatch
import com.phoneguard.scanner.AppInfo
import com.phoneguard.scanner.InstallSource
import com.phoneguard.scanner.PermGroup

enum class RiskLevel(val label: String, val order: Int) {
    KNOWN_THREAT("Poznata pretnja", 3),
    SUSPICIOUS("Sumnjivo", 2),
    REVIEW("Za proveru", 1),
    SAFE("Bezbedno", 0),
}

/** Jedan razlog za skor, na običnom jeziku. points = doprinos skoru (pre umanjenja). */
data class Reason(val text: String, val points: Int)

data class RiskAssessment(val score: Int, val level: RiskLevel, val reasons: List<Reason>)

/**
 * SVA pravila ocenjivanja rizika su ovde. Menjajte težine i pragove po želji.
 *
 * Princip: pojedinačne dozvole nose malo poena, a kombinacije (sideload + skrivena ikona +
 * pristupačnost/admin/notifikacije) nose mnogo. Sistemske i Play aplikacije poznatih
 * izdavača dobijaju umanjenje.
 */
class RiskRules {

    // ---------- Pragovi oznaka ----------
    var thresholdSuspicious = 50
    var thresholdReview = 20

    // ---------- Pojedinačni signali ----------
    var wSideloaded = 15
    var wOtherStore = 5
    var wHiddenIcon = 15
    var wAccessibility = 25
    var wDeviceAdmin = 20
    var wNotificationListener = 15
    var wOverlay = 8
    var wKeyboard = 15
    var wUsageAccess = 8
    var wDefaultSms = 10
    var wInstallUnknown = 6
    var wPermission = mapOf(
        PermGroup.CAMERA to 5,
        PermGroup.MICROPHONE to 6,
        PermGroup.LOCATION to 3,
        PermGroup.BACKGROUND_LOCATION to 12,
        PermGroup.SMS to 10,
        PermGroup.CALLS to 3,
        PermGroup.CALL_LOG to 8,
        PermGroup.CONTACTS to 4,
        PermGroup.STORAGE to 2,
    )

    // ---------- Kombinacije ----------
    var wComboSideloadHiddenSpyAccess = 35
    var wComboSideloadSpyAccess = 15
    var wComboHiddenSpyAccess = 15
    var wComboSurveillanceBundle = 15
    var wComboHiddenWithSensors = 10
    var wBackgroundTraffic = 10
    var backgroundTrafficBytes = 50L * 1024 * 1024  // 50 MB / 7 dana

    // ---------- Umanjenja ----------
    var factorSystem = 0.3
    var factorPlay = 0.7
    var factorPlayKnownPublisher = 0.3

    /** Prefiksi paketa poznatih izdavača (koristi se samo uz instalaciju sa Google Play). */
    var knownPublisherPrefixes = listOf(
        "com.google.", "com.android.", "com.samsung.", "com.sec.", "com.microsoft.", "com.facebook.",
        "com.instagram.", "com.whatsapp", "org.telegram.", "org.thoughtcrime.securesms", "com.spotify.",
        "com.viber.", "com.netflix.", "com.amazon.", "com.twitter.", "com.zhiliaoapp.", "com.snapchat.",
        "com.skype.", "com.adobe.", "com.dropbox.", "com.paypal.", "com.mozilla.", "org.mozilla.",
        "com.brave.", "com.opera.", "com.duckduckgo.", "com.linkedin.", "com.pinterest", "com.discord",
        "com.huawei.", "com.xiaomi.", "com.miui.", "com.oneplus.", "com.motorola.", "com.sonymobile.",
        "us.zoom.", "com.zoom.", "com.ubercab", "com.booking", "com.airbnb.", "com.revolut.",
    )

    fun evaluate(app: AppInfo, ioc: IocMatch?): RiskAssessment {
        if (ioc != null) {
            return RiskAssessment(
                100, RiskLevel.KNOWN_THREAT,
                listOf(
                    Reason(
                        "Poklapa se sa bazom poznatog stalkerware-a: „${ioc.entry.name}“ " +
                            "(tip: ${ioc.entry.type.ifBlank { "nepoznat" }}), po: ${ioc.matchedBy}.", 100
                    )
                )
            )
        }

        val r = ArrayList<Reason>()
        val sideloaded = app.installSource == InstallSource.UNKNOWN
        val hidden = !app.hasLauncherIcon && !app.isSystem
        val spyAccess = app.accessibility || app.deviceAdmin || app.notificationListener

        // Izvor instalacije
        when (app.installSource) {
            InstallSource.UNKNOWN -> r += Reason(
                "Instalirana van prodavnice (sideload${app.installer?.let { ", instalater: $it" } ?: ""}).", wSideloaded)
            InstallSource.OTHER_STORE -> r += Reason("Instalirana iz druge prodavnice (${app.installer}).", wOtherStore)
            else -> {}
        }
        if (hidden) r += Reason("Nema ikonu u meniju aplikacija – skrivena je od korisnika.", wHiddenIcon)

        // Posebni pristupi
        if (app.accessibility) r += Reason(
            "Ima uključenu uslugu Pristupačnosti – može da čita sve na ekranu i da klikće umesto vas.", wAccessibility)
        if (app.deviceAdmin) r += Reason(
            "Je administrator uređaja – može da zaključa telefon i otežava deinstalaciju.", wDeviceAdmin)
        if (app.notificationListener) r += Reason(
            "Ima pristup obaveštenjima – vidi sadržaj svih poruka i notifikacija.", wNotificationListener)
        if (app.keyboard && !app.isSystem) r += Reason(
            "Instalirana je kao tastatura – može da beleži sve što kucate (keylogger rizik).", wKeyboard)
        if (app.overlay) r += Reason("Sme da crta preko drugih aplikacija (overlay).", wOverlay)
        if (app.usageAccess) r += Reason("Ima pristup podacima o korišćenju – vidi koje aplikacije koristite.", wUsageAccess)
        if (app.defaultSms && !app.isSystem) r += Reason("Podrazumevana je aplikacija za SMS.", wDefaultSms)
        if (app.canInstallUnknownApps) r += Reason("Sme da instalira druge aplikacije.", wInstallUnknown)

        // Opasne dozvole (dodeljene)
        for ((g, w) in wPermission) if (app.granted(g)) r += Reason("Dodeljena dozvola: ${g.label}.", w)

        // ---------- Kombinacije ----------
        val accessNames = listOfNotNull(
            "Pristupačnost".takeIf { app.accessibility },
            "administrator uređaja".takeIf { app.deviceAdmin },
            "pristup obaveštenjima".takeIf { app.notificationListener },
        ).joinToString(", ")
        when {
            sideloaded && hidden && spyAccess -> r += Reason(
                "OPASNA KOMBINACIJA: sideload + skrivena ikona + $accessNames. Tipičan obrazac špijunske aplikacije.",
                wComboSideloadHiddenSpyAccess)
            sideloaded && spyAccess -> r += Reason(
                "Kombinacija: instalirana van prodavnice i ima $accessNames.", wComboSideloadSpyAccess)
            hidden && spyAccess -> r += Reason(
                "Kombinacija: skrivena aplikacija sa $accessNames.", wComboHiddenSpyAccess)
        }
        val sensors = app.granted(PermGroup.MICROPHONE) || app.granted(PermGroup.CAMERA)
        val comms = app.granted(PermGroup.SMS) || app.granted(PermGroup.CALL_LOG)
        if (sensors && app.granted(PermGroup.BACKGROUND_LOCATION) && comms) r += Reason(
            "Kombinacija za nadzor: kamera/mikrofon + lokacija u pozadini + SMS/evidencija poziva.",
            wComboSurveillanceBundle)
        if (hidden && (sensors || comms || app.granted(PermGroup.BACKGROUND_LOCATION))) r += Reason(
            "Skrivena aplikacija ima pristup osetljivim podacima ili senzorima.", wComboHiddenWithSensors)
        val bg = app.bgTrafficBytes
        if (bg != null && bg > backgroundTrafficBytes && (sideloaded || hidden)) r += Reason(
            "Veliki pozadinski saobraćaj (${bg / (1024 * 1024)} MB za 7 dana) kod aplikacije van prodavnice/skrivene.",
            wBackgroundTraffic)

        // ---------- Umanjenje ----------
        val raw = r.sumOf { it.points }
        val knownPublisher = knownPublisherPrefixes.any { app.packageName.startsWith(it) }
        val factor = when {
            app.isSystem -> factorSystem
            app.installSource == InstallSource.PLAY && knownPublisher -> factorPlayKnownPublisher
            app.installSource == InstallSource.PLAY -> factorPlay
            else -> 1.0
        }
        if (factor < 1.0 && raw > 0) {
            val why = when {
                app.isSystem -> "sistemska aplikacija"
                knownPublisher -> "Google Play, poznat izdavač"
                else -> "instalirana sa Google Play"
            }
            r += Reason("Umanjenje rizika: $why (×$factor).", 0)
        }
        val score = (raw * factor).toInt().coerceIn(0, 99)
        val level = when {
            score >= thresholdSuspicious -> RiskLevel.SUSPICIOUS
            score >= thresholdReview -> RiskLevel.REVIEW
            else -> RiskLevel.SAFE
        }
        if (r.isEmpty()) r += Reason("Nisu pronađeni rizični signali.", 0)
        return RiskAssessment(score, level, r)
    }
}
