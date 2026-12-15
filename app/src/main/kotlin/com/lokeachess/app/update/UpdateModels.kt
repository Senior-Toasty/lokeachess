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
    val autoCheck: Boolean = true,
    val wifiOnly: Boolean = true,
)

object VersionCodes {
    fun fromVersionName(name: String): Int {
        val parts = name.trim().removePrefix("v").split(Regex("[^0-9]+"))
            .filter { it.isNotBlank() }
            .mapNotNull { it.toIntOrNull() }
        val major = parts.getOrElse(0) { 0 }
        val minor = parts.getOrElse(1) { 0 }
        val patch = parts.getOrElse(2) { 0 }
        return (major * 10_000 + minor * 100 + patch).coerceAtLeast(1)
    }

    fun compare(left: String, right: String): Int {
        val a = left.trim().removePrefix("v").split(Regex("[^0-9]+")).filter { it.isNotBlank() }
        val b = right.trim().removePrefix("v").split(Regex("[^0-9]+")).filter { it.isNotBlank() }
        val size = maxOf(a.size, b.size)
        for (index in 0 until size) {
            val x = a.getOrNull(index)?.toIntOrNull() ?: 0
            val y = b.getOrNull(index)?.toIntOrNull() ?: 0
            if (x != y) return x.compareTo(y)
        }
        return 0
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

fun GitHubRelease.toAvailableUpdate(installedVersionName: String, installedVersionCode: Int): AvailableUpdate? {
    if (isDraft || isPrerelease) return null
    val version = tagName.ifBlank { name }.trim().removePrefix("v")
    if (version.isBlank()) return null
    if (VersionCodes.compare(version, installedVersionName) <= 0) return null
    val apk = ReleaseAssets.selectApk(assets) ?: return null
    return AvailableUpdate(
        versionName = version,
        versionCode = VersionCodes.fromVersionName(version).coerceAtLeast(installedVersionCode + 1),
        notes = notes.trim(),
        releaseUrl = htmlUrl,
        apkAsset = apk,
        checksumAsset = ReleaseAssets.selectChecksum(assets, apk),
    )
}
