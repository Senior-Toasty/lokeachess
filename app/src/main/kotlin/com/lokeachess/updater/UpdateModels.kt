package com.lokeachess.updater

import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class UpdateAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long? = null,
)

data class GitHubRelease(
    val tagName: String,
    val name: String,
    val notes: String,
    val htmlUrl: String,
    val isDraft: Boolean,
    val isPrerelease: Boolean,
    val assets: List<UpdateAsset>,
)

@Serializable
data class AvailableUpdate(
    val versionName: String,
    val versionCode: Int,
    val notes: String,
    val releaseUrl: String,
    val apkAsset: UpdateAsset,
    val checksumAsset: UpdateAsset? = null,
)

enum class UpdatePhase {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    AVAILABLE,
    DOWNLOADING,
    READY,
    INSTALLING,
    CANCELLED,
    FAILED,
    SKIPPED,
}

@Serializable
enum class UpdateHistoryStatus {
    READY,
    INSTALLING,
    INSTALLED,
    CANCELLED,
    FAILED,
}

@Serializable
data class UpdateHistoryEntry(
    val versionName: String,
    val versionCode: Int,
    val notes: String,
    val timestampMillis: Long,
    val status: UpdateHistoryStatus,
)

@Serializable
data class WhatsNew(
    val versionName: String,
    val versionCode: Int,
    val notes: String,
)

data class UpdateUiState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val available: AvailableUpdate? = null,
    val latestVersionName: String? = null,
    val latestVersionCode: Int? = null,
    val skippedVersionName: String? = null,
    val skippedVersionCode: Int? = null,
    val downloadProgress: Int? = null,
    val downloadBytes: Long = 0L,
    val downloadTotalBytes: Long? = null,
    val downloadedApk: File? = null,
    val message: String? = null,
    val failedReason: String? = null,
    /** Raw install status shown in the card's details line, e.g. `INSTALL_FAILED_ABORTED (status 3)`. */
    val installDetails: String? = null,
    /** Android asked for confirmation and the session is still waiting for the user. */
    val awaitingConfirmation: Boolean = false,
    val installPermissionRequired: Boolean = false,
    val autoCheck: Boolean = true,
    val wifiOnly: Boolean = true,
    val batteryNotLow: Boolean = true,
    val checkIntervalHours: Int = DEFAULT_CHECK_INTERVAL_HOURS,
    val history: List<UpdateHistoryEntry> = emptyList(),
    val whatsNew: WhatsNew? = null,
    val notificationsEnabled: Boolean = true,
) {
    val isChecking: Boolean get() = phase == UpdatePhase.CHECKING
    val isDownloading: Boolean get() = phase == UpdatePhase.DOWNLOADING
    val isInstalling: Boolean get() = phase == UpdatePhase.INSTALLING
    val isSkipped: Boolean get() = phase == UpdatePhase.SKIPPED
    val isAwaitingConfirmation: Boolean get() = awaitingConfirmation && phase == UpdatePhase.INSTALLING
    val isCancelled: Boolean get() = phase == UpdatePhase.CANCELLED

    companion object {
        const val DEFAULT_CHECK_INTERVAL_HOURS = 12
        val CHECK_INTERVAL_OPTIONS = listOf(6, 12, 24, 72)
    }
}

data class ParsedVersion(
    val name: String,
    val major: Int,
    val minor: Int,
    val patch: Int,
    val code: Int,
)

sealed interface UpdateDecision {
    data class Available(val update: AvailableUpdate, val latest: ParsedVersion) : UpdateDecision

    data class UpToDate(val latest: ParsedVersion) : UpdateDecision

    data class MissingApk(val latest: ParsedVersion) : UpdateDecision

    data class Ignored(val latest: ParsedVersion) : UpdateDecision

    data class InvalidVersion(val rawTag: String) : UpdateDecision
}

object VersionCodes {
    private val Pattern = Regex("^[vV]?(\\d+)\\.(\\d+)(?:\\.(\\d+))?$")

    fun parse(name: String): ParsedVersion? {
        val trimmed = name.trim()
        val match = Pattern.matchEntire(trimmed) ?: return null
        val normalized = trimmed.replaceFirst(Regex("^[vV]"), "")
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        val patch = match.groupValues[3].takeIf { it.isNotBlank() }?.toIntOrNull() ?: 0
        if (minor !in 0..99 || patch !in 0..99) return null
        val code = major.toLong() * 10_000L + minor * 100L + patch
        if (code > Int.MAX_VALUE) return null
        return ParsedVersion(
            name = normalized,
            major = major,
            minor = minor,
            patch = patch,
            code = code.toInt(),
        )
    }

    fun fromVersionName(name: String): Int = parse(name)?.code ?: 1

    fun compare(left: String, right: String): Int {
        val a = parse(left) ?: return 0
        val b = parse(right) ?: return 0
        return a.code.compareTo(b.code)
    }
}

object ReleaseAssets {
    fun selectApk(
        assets: List<UpdateAsset>,
        preferredName: String = UpdaterConfig.DEFAULT_APK_ASSET,
    ): UpdateAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        return apks.firstOrNull { it.name.equals(preferredName, ignoreCase = true) }
            ?: apks.firstOrNull { !it.name.contains("debug", ignoreCase = true) }
    }

    fun selectChecksum(
        assets: List<UpdateAsset>,
        apk: UpdateAsset,
        preferredName: String = "${apk.name}.sha256",
    ): UpdateAsset? =
        assets.firstOrNull { it.name.equals(preferredName, ignoreCase = true) }
            ?: assets.firstOrNull { it.name.equals("${apk.name}.sha256", ignoreCase = true) }
            ?: assets.firstOrNull { it.name.equals("${apk.name}.sha256.txt", ignoreCase = true) }
            ?: assets.firstOrNull { it.name.endsWith(".apk.sha256", ignoreCase = true) }

    /**
     * Reads the 64-hex digest out of a `.sha256` file. When the file lists more than one
     * file, the line naming [expectedAssetName] wins, so a release with several checksums
     * can never verify the APK against another asset's digest.
     */
    fun parseChecksum(text: String, expectedAssetName: String? = null): String? {
        val lines = text.replace("\r\n", "\n").split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val line = expectedAssetName
            ?.let { name -> lines.firstOrNull { it.contains(name, ignoreCase = true) } }
            ?: lines.first()
        return HexDigest.find(line)?.value?.lowercase()
            ?: lines.firstNotNullOfOrNull { HexDigest.find(it)?.value?.lowercase() }
    }

    private val HexDigest = Regex("(?i)\\b[0-9a-f]{64}\\b")
}

fun GitHubRelease.latestVersion(): ParsedVersion? =
    VersionCodes.parse(tagName.ifBlank { name })

/**
 * Android installs by version code, so that is the authority. The version name is only
 * used as a fallback when the installed code is unavailable (for example in tests or a
 * malformed historical build).
 */
fun GitHubRelease.evaluateUpdate(
    installedVersionName: String,
    installedVersionCode: Int,
    config: UpdaterConfig = UpdaterConfig.Default,
): UpdateDecision {
    val latest = latestVersion() ?: return UpdateDecision.InvalidVersion(tagName.ifBlank { name })
    if (isDraft || isPrerelease) return UpdateDecision.Ignored(latest)
    val apk = ReleaseAssets.selectApk(assets, config.apkAssetName)
        ?: return UpdateDecision.MissingApk(latest)
    val installed = VersionCodes.parse(installedVersionName)
    val newer = if (installedVersionCode > 0) {
        latest.code > installedVersionCode
    } else {
        installed == null || latest.code > installed.code
    }
    if (!newer) return UpdateDecision.UpToDate(latest)
    return UpdateDecision.Available(
        update = AvailableUpdate(
            versionName = latest.name,
            versionCode = latest.code,
            notes = notes.trim(),
            releaseUrl = htmlUrl,
            apkAsset = apk,
            checksumAsset = ReleaseAssets.selectChecksum(assets, apk, config.sha256AssetName),
        ),
        latest = latest,
    )
}

fun GitHubRelease.toAvailableUpdate(installedVersionName: String, installedVersionCode: Int): AvailableUpdate? =
    (evaluateUpdate(installedVersionName, installedVersionCode) as? UpdateDecision.Available)?.update
