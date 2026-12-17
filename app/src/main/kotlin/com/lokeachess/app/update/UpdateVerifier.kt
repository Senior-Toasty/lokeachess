package com.lokeachess.app.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

data class ApkMetadata(
    val packageName: String,
    val versionCode: Long,
    val signerFingerprints: Set<String>,
)

sealed interface UpdateVerification {
    data object Valid : UpdateVerification
    data class Invalid(val reason: String) : UpdateVerification
}

interface ApkMetadataReader {
    fun read(file: File): ApkMetadata?
    fun installedSignerFingerprints(): Set<String>
}

/**
 * Checksum, package, signer and version-code checks. The pure [UpdateVerifier.verify]
 * entry point is used by unit tests; [AndroidApkMetadataReader] supplies the Android data.
 */
object UpdateVerifier {
    fun verify(
        expectedSha256: String?,
        actualSha256: String?,
        apk: ApkMetadata?,
        expectedPackageName: String,
        expectedVersionCode: Int,
        installedVersionCode: Int,
        installedSignerFingerprints: Set<String>,
    ): UpdateVerification {
        if (expectedSha256.isNullOrBlank()) {
            return UpdateVerification.Invalid("This release has no SHA-256 checksum, so the update was not installed.")
        }
        if (actualSha256.isNullOrBlank() || !expectedSha256.equals(actualSha256, ignoreCase = true)) {
            return UpdateVerification.Invalid("SHA-256 did not match the release checksum. The downloaded file was deleted.")
        }
        if (apk == null) {
            return UpdateVerification.Invalid("The downloaded file is not a readable APK. It was deleted.")
        }
        if (apk.packageName != expectedPackageName) {
            return UpdateVerification.Invalid(
                "The downloaded APK is for ${apk.packageName}, not $expectedPackageName. It was deleted.",
            )
        }
        if (apk.versionCode != expectedVersionCode.toLong()) {
            return UpdateVerification.Invalid(
                "The downloaded APK has version code ${apk.versionCode}, expected $expectedVersionCode. It was deleted.",
            )
        }
        if (apk.versionCode <= installedVersionCode) {
            return UpdateVerification.Invalid(
                "The downloaded APK version code ${apk.versionCode} is not newer than the installed $installedVersionCode. It was deleted.",
            )
        }
        if (installedSignerFingerprints.isEmpty()) {
            return UpdateVerification.Invalid("Could not read the installed app signing certificate, so the update was not installed.")
        }
        if (apk.signerFingerprints.isEmpty()) {
            return UpdateVerification.Invalid("Could not read the downloaded APK signing certificate. It was deleted.")
        }
        if (apk.signerFingerprints != installedSignerFingerprints) {
            return UpdateVerification.Invalid(
                "The downloaded APK is signed by a different certificate than the installed app. It was deleted.",
            )
        }
        return UpdateVerification.Valid
    }
}

class AndroidApkMetadataReader(private val context: Context) : ApkMetadataReader {
    override fun read(file: File): ApkMetadata? = runCatching {
        val packageManager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val info = if (Build.VERSION.SDK_INT >= 33) {
            packageManager.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageArchiveInfo(file.absolutePath, flags)
        } ?: return null
        ApkMetadata(
            packageName = info.packageName ?: return null,
            versionCode = versionCodeOf(info),
            signerFingerprints = signerFingerprintsOf(info),
        )
    }.getOrNull()

    override fun installedSignerFingerprints(): Set<String> = runCatching {
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(flags.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, flags)
        }
        signerFingerprintsOf(info)
    }.getOrDefault(emptySet())

    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }

    private fun signerFingerprintsOf(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptySet()
        return signatures.map { sha256(it.toByteArray()) }.toSet()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
