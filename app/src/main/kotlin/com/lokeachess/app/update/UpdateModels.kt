package com.lokeachess.app.update

import java.io.File

data class UpdateAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long?,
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

data class AvailableUpdate(
    val versionName: String,
    val versionCode: Int,
    val notes: String,
    val releaseUrl: String,
    val apkAsset: UpdateAsset,
    val checksumAsset: UpdateAsset?,
)

data class UpdateUiState(
    val isChecking: Boolean = false,
    val available: AvailableUpdate? = null,
    val showDialog: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Int? = null,
    val downloadedApk: File? = null,
    val message: String? = null,
    val latestVersionName: String? = null,
    val latestVersionCode: Int? = null,
    val skippedVersionName: String? = null,
    val skippedVersionCode: Int? = null,
    val autoCheck: Boolean = true,
    val wifiOnly: Boolean = true,
)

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
        val normalized = trimmed.replaceFirst(Regex("^[vV]"), "")
        val match = Pattern.matchEntire(trimmed) ?: return null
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
    fun selectApk(assets: List<UpdateAsset>): UpdateAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        return apks.firstOrNull { it.name.equals("lokeachess-release.apk", ignoreCase = true) }
            ?: apks.firstOrNull { !it.name.contains("debug", ignoreCase = true) }
    }

    fun selectChecksum(assets: List<UpdateAsset>, apk: UpdateAsset): UpdateAsset? =
        assets.firstOrNull { it.name.equals("${apk.name}.sha256", ignoreCase = true) }
            ?: assets.firstOrNull { it.name.equals("${apk.name}.sha256.txt", ignoreCase = true) }
            ?: assets.firstOrNull { it.name.endsWith(".apk.sha256", ignoreCase = true) }

    fun parseChecksum(text: String): String? =
        Regex("(?i)\\b[0-9a-f]{64}\\b").find(text.trim())?.value?.lowercase()
}

fun GitHubRelease.latestVersion(): ParsedVersion? =
    VersionCodes.parse(tagName.ifBlank { name })

fun GitHubRelease.evaluateUpdate(
    installedVersionName: String,
    installedVersionCode: Int,
): UpdateDecision {
    val latest = latestVersion() ?: return UpdateDecision.InvalidVersion(tagName.ifBlank { name })
    if (isDraft || isPrerelease) return UpdateDecision.Ignored(latest)
    val apk = ReleaseAssets.selectApk(assets) ?: return UpdateDecision.MissingApk(latest)
    val installed = VersionCodes.parse(installedVersionName)
    val newerByName = installed == null || latest.code > installed.code
    val newerByCode = latest.code > installedVersionCode
    if (!newerByName || !newerByCode) return UpdateDecision.UpToDate(latest)
    return UpdateDecision.Available(
        update = AvailableUpdate(
            versionName = latest.name,
            versionCode = latest.code,
            notes = notes.trim(),
            releaseUrl = htmlUrl,
            apkAsset = apk,
            checksumAsset = ReleaseAssets.selectChecksum(assets, apk),
        ),
        latest = latest,
    )
}

fun GitHubRelease.toAvailableUpdate(installedVersionName: String, installedVersionCode: Int): AvailableUpdate? =
    (evaluateUpdate(installedVersionName, installedVersionCode) as? UpdateDecision.Available)?.update
