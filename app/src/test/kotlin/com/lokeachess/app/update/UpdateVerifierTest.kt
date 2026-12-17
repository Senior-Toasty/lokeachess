package com.lokeachess.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVerifierTest {
    private val checksum = "a".repeat(64)
    private val signers = setOf("installer-signer")
    private val apk = ApkMetadata(
        packageName = "com.lokeachess.app",
        versionCode = 10_900L,
        signerFingerprints = signers,
    )

    private fun verify(
        expectedSha: String? = checksum,
        actualSha: String? = checksum,
        metadata: ApkMetadata? = apk,
        expectedCode: Int = 10_900,
        installedCode: Int = 10_800,
        installedSigners: Set<String> = signers,
    ) = UpdateVerifier.verify(
        expectedSha256 = expectedSha,
        actualSha256 = actualSha,
        apk = metadata,
        expectedPackageName = "com.lokeachess.app",
        expectedVersionCode = expectedCode,
        installedVersionCode = installedCode,
        installedSignerFingerprints = installedSigners,
    )

    @Test
    fun validApkPassesEveryCheck() {
        assertEquals(UpdateVerification.Valid, verify())
    }

    @Test
    fun missingOrWrongChecksumIsRejected() {
        assertTrue(verify(expectedSha = null) is UpdateVerification.Invalid)
        assertTrue(verify(actualSha = "b".repeat(64)) is UpdateVerification.Invalid)
    }

    @Test
    fun unreadableApkIsRejected() {
        assertTrue(verify(metadata = null) is UpdateVerification.Invalid)
    }

    @Test
    fun wrongPackageIsRejected() {
        val wrong = apk.copy(packageName = "com.example.other")
        val reason = (verify(metadata = wrong) as UpdateVerification.Invalid).reason
        assertTrue(reason.contains("com.example.other"))
    }

    @Test
    fun wrongReleaseVersionIsRejected() {
        assertTrue(verify(expectedCode = 11_000) is UpdateVerification.Invalid)
    }

    @Test
    fun sameOrOlderVersionIsRejected() {
        assertTrue(verify(installedCode = 10_900) is UpdateVerification.Invalid)
        assertTrue(verify(installedCode = 11_000) is UpdateVerification.Invalid)
    }

    @Test
    fun missingOrDifferentSignerIsRejected() {
        assertTrue(verify(installedSigners = emptySet()) is UpdateVerification.Invalid)
        assertTrue(verify(metadata = apk.copy(signerFingerprints = emptySet())) is UpdateVerification.Invalid)
        assertTrue(verify(installedSigners = setOf("other")) is UpdateVerification.Invalid)
    }
}
