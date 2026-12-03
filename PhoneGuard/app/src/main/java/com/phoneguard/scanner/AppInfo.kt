package com.phoneguard.scanner

import android.Manifest

enum class InstallSource(val label: String) {
    PLAY("Google Play"),
    OTHER_STORE("Druga prodavnica"),
    SYSTEM("Sistemska (fabrički instalirana)"),
    UNKNOWN("Nepoznat izvor (sideload)"),
}

/** Grupe "opasnih" dozvola koje pratimo. */
enum class PermGroup(val label: String, val permissions: List<String>) {
    CAMERA("Kamera", listOf(Manifest.permission.CAMERA)),
    MICROPHONE("Mikrofon", listOf(Manifest.permission.RECORD_AUDIO)),
    LOCATION("Lokacija", listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)),
    BACKGROUND_LOCATION("Lokacija u pozadini", listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)),
    SMS("SMS poruke", listOf(
        Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS,
        Manifest.permission.RECEIVE_MMS, Manifest.permission.RECEIVE_WAP_PUSH,
    )),
    CALLS("Pozivi / telefon", listOf(
        Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS,
        Manifest.permission.ANSWER_PHONE_CALLS, "android.permission.PROCESS_OUTGOING_CALLS",
    )),
    CALL_LOG("Evidencija poziva", listOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG)),
    CONTACTS("Kontakti", listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.GET_ACCOUNTS)),
    STORAGE("Skladište / fajlovi", listOf(
        Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE,
        "android.permission.MANAGE_EXTERNAL_STORAGE", "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_AUDIO",
    ));

    companion object {
        fun of(permission: String): PermGroup? = entries.firstOrNull { permission in it.permissions }
    }
}

/** Sirove činjenice o jednoj aplikaciji, prikupljene skenerom. */
data class AppInfo(
    val packageName: String,
    val label: String,
    val versionName: String,
    val isSystem: Boolean,
    val isUpdatedSystem: Boolean,
    val installer: String?,
    val installSource: InstallSource,
    val hasLauncherIcon: Boolean,
    val requestedGroups: List<String>,
    val grantedGroups: List<String>,
    val grantedPermissions: List<String>,
    val accessibility: Boolean,
    val deviceAdmin: Boolean,
    val notificationListener: Boolean,
    val overlay: Boolean,
    val keyboard: Boolean,
    val usageAccess: Boolean,
    val defaultSms: Boolean,
    val canInstallUnknownApps: Boolean,
    val certSha256: List<String>,
    val certSha1: List<String>,
    /** Pozadinski saobraćaj (bajtovi) u poslednjih 7 dana; null = nepoznato (nema Usage pristupa). */
    val bgTrafficBytes: Long?,
    val totalTrafficBytes: Long?,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val targetSdk: Int,
) {
    fun granted(g: PermGroup) = g.name in grantedGroups
    fun requested(g: PermGroup) = g.name in requestedGroups
}
