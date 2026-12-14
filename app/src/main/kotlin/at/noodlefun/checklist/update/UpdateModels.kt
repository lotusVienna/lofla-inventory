package at.noodlefun.checklist.update

import java.io.File

/** Neueste Version laut GitHub Releases (wie bei der App xiaozhangben). */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    /** SHA-256 des APK laut GitHub (kann fehlen). */
    val sha256: String?,
    /** Release-Text (Commit-Nachricht), ohne den Marker [force]. */
    val notes: String,
    /** true, wenn der Release-Text den Marker [force] enthaelt. */
    val forced: Boolean,
)

enum class Phase {
    /** Noch nicht geprueft. */
    Idle,
    Checking,
    UpToDate,
    Available,
    Downloading,
    ReadyToInstall,
    Error,
    /** UPDATE_REPO ist leer. */
    NotConfigured,
}

data class UpdateUiState(
    val phase: Phase = Phase.Idle,
    val info: UpdateInfo? = null,
    /** true = Update ist Pflicht (Release-Text enthaelt [force]). */
    val mandatory: Boolean = false,
    /** Nutzer hat bei einem optionalen Update "Spaeter" gewaehlt. */
    val dismissed: Boolean = false,
    /** 0..1, null = unbekannt. */
    val progress: Float? = null,
    val errorMessage: String? = null,
    val needsInstallPermission: Boolean = false,
    val apkFile: File? = null,
    val lastCheckedMillis: Long = 0L,
)
