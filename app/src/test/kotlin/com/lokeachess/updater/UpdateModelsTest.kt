package com.lokeachess.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateModelsTest {
    private val apk = UpdateAsset("lokeachess-release.apk", "https://example.test/release", 1)
    private val checksum = UpdateAsset("lokeachess-release.apk.sha256", "https://example.test/sha", 2)

    private fun release(
        tag: String,
        draft: Boolean = false,
        prerelease: Boolean = false,
        assets: List<UpdateAsset> = listOf(apk, checksum),
    ) = GitHubRelease(
        tagName = tag,
        name = tag,
        notes = "Notes",
        htmlUrl = "https://example.test/release",
        isDraft = draft,
        isPrerelease = prerelease,
        assets = assets,
    )

    @Test
    fun parsesSharedVersionFormats() {
        assertEquals(ParsedVersion("1.8", 1, 8, 0, 10_800), VersionCodes.parse("1.8"))
        assertEquals(ParsedVersion("1.8.3", 1, 8, 3, 10_803), VersionCodes.parse("v1.8.3"))
        assertEquals(29, VersionCodes.parse("0.0.29")?.code)
        assertNull(VersionCodes.parse("1.8.0-debug"))
        assertNull(VersionCodes.parse("release-1.8"))
        assertNull(VersionCodes.parse("1.8.9.9"))
        assertNull(VersionCodes.parse("1.100"))
        assertNull(VersionCodes.parse(""))
    }

    @Test
    fun versionCodesCompareSemanticParts() {
        assertTrue(VersionCodes.compare("1.10", "1.9") > 0)
        assertEquals(0, VersionCodes.compare("v1.7", "1.7.0"))
        assertEquals(10_703, VersionCodes.fromVersionName("1.7.3"))
    }

    @Test
    fun equalVersionIsUpToDate() {
        val decision = release("1.8").evaluateUpdate("1.8", 10_800)
        assertTrue(decision is UpdateDecision.UpToDate)
        assertEquals("1.8", (decision as UpdateDecision.UpToDate).latest.name)
        assertNull(release("1.8").toAvailableUpdate("1.8", 10_800))
    }

    @Test
    fun newerVersionOffersAnUpdate() {
        val decision = release("1.9").evaluateUpdate("1.8", 10_800)
        assertTrue(decision is UpdateDecision.Available)
        val update = (decision as UpdateDecision.Available).update
        assertEquals("1.9", update.versionName)
        assertEquals(10_900, update.versionCode)
        assertEquals("lokeachess-release.apk.sha256", update.checksumAsset?.name)
    }

    @Test
    fun publishedOneNineNineIsOfferedToThePreviousReleaseOnly() {
        val decision = release("1.9.9").evaluateUpdate("1.9.8", 10_908)
        assertTrue(decision is UpdateDecision.Available)
        val update = (decision as UpdateDecision.Available).update
        assertEquals("1.9.9", update.versionName)
        assertEquals(10_909, update.versionCode)
        assertTrue(release("1.9.9").evaluateUpdate("1.9.9", 10_909) is UpdateDecision.UpToDate)
        assertNull(release("1.9.9").toAvailableUpdate("1.9.9", 10_909))
    }

    @Test
    fun olderVersionOffersNoUpdate() {
        assertTrue(release("1.8").evaluateUpdate("1.9", 10_900) is UpdateDecision.UpToDate)
        assertNull(release("1.8").toAvailableUpdate("1.9", 10_900))
    }

    @Test
    fun vPrefixIsHandled() {
        val decision = release("v1.9").evaluateUpdate("1.8", 10_800)
        assertTrue(decision is UpdateDecision.Available)
        assertEquals("1.9", (decision as UpdateDecision.Available).update.versionName)
    }

    @Test
    fun oldZeroZeroRunNumberBuildGetsAnUpdate() {
        val decision = release("1.8").evaluateUpdate("0.0.29", 29)
        assertTrue(decision is UpdateDecision.Available)
        assertEquals(10_800, (decision as UpdateDecision.Available).update.versionCode)
    }

    @Test
    fun oddTagsAreIgnoredSafely() {
        val decision = release("release-1.9").evaluateUpdate("1.8", 10_800)
        assertTrue(decision is UpdateDecision.InvalidVersion)
        assertEquals("release-1.9", (decision as UpdateDecision.InvalidVersion).rawTag)
        assertNull(release("release-1.9").toAvailableUpdate("1.8", 10_800))
    }

    @Test
    fun installedVersionCodeIsTheAuthority() {
        assertTrue(release("1.9").evaluateUpdate("dev", 20_000) is UpdateDecision.UpToDate)
        assertTrue(release("1.9").evaluateUpdate("1.9", 10_900) is UpdateDecision.UpToDate)
        assertTrue(release("1.9").evaluateUpdate("1.9-debug", 10_900) is UpdateDecision.UpToDate)
        assertTrue(release("1.9").evaluateUpdate("2.0", 10_800) is UpdateDecision.Available)
        assertTrue(release("1.9").evaluateUpdate("1.0", 10_900) is UpdateDecision.UpToDate)
    }

    @Test
    fun staleVersionNameDoesNotHideANewerVersionCode() {
        val decision = release("1.9").evaluateUpdate("1.9", 100)
        assertTrue(decision is UpdateDecision.Available)
        assertEquals(10_900, (decision as UpdateDecision.Available).update.versionCode)
    }

    @Test
    fun draftPrereleaseAndMissingApkAreNotOffered() {
        assertTrue(release("1.9", draft = true).evaluateUpdate("1.8", 10_800) is UpdateDecision.Ignored)
        assertTrue(release("1.9", prerelease = true).evaluateUpdate("1.8", 10_800) is UpdateDecision.Ignored)
        assertTrue(
            release("1.9", assets = emptyList()).evaluateUpdate("1.8", 10_800) is UpdateDecision.MissingApk,
        )
        assertNull(release("1.9", draft = true).toAvailableUpdate("1.8", 10_800))
    }

    @Test
    fun releaseAssetsPreferReleaseApkAndChecksum() {
        val assets = listOf(
            UpdateAsset("lokeachess-debug.apk", "https://example.test/debug", 1),
            UpdateAsset("lokeachess-release.apk", "https://example.test/release", 2),
            UpdateAsset("lokeachess-release.apk.sha256", "https://example.test/sha", 3),
        )
        val selected = ReleaseAssets.selectApk(assets)
        assertEquals("lokeachess-release.apk", selected?.name)
        assertEquals("lokeachess-release.apk.sha256", ReleaseAssets.selectChecksum(assets, selected!!)?.name)
    }

    @Test
    fun checksumParserAcceptsSha256SumsFormat() {
        val digest = "a".repeat(64)
        assertEquals(digest, ReleaseAssets.parseChecksum("$digest  lokeachess-release.apk"))
        assertNull(ReleaseAssets.parseChecksum("not-a-checksum"))
    }

    @Test
    fun theChecksumLineNamingTheApkWins() {
        val other = "a".repeat(64)
        val wanted = "b".repeat(64)
        val text = "$other  other.apk\n$wanted  lokeachess-release.apk\n"
        assertEquals(wanted, ReleaseAssets.parseChecksum(text, "lokeachess-release.apk"))
        assertEquals(other, ReleaseAssets.parseChecksum(text))
    }

    @Test
    fun aNamedLineWithoutADigestIsNotReplacedByAnotherFilesDigest() {
        val other = "d".repeat(64)
        val text = "$other  other.apk\nlokeachess-release.apk\n"
        assertNull(ReleaseAssets.parseChecksum(text, "lokeachess-release.apk"))
        assertEquals(other, ReleaseAssets.parseChecksum(text, "missing.apk"))
    }

    @Test
    fun checksumFilesWithoutAUsableDigestReturnNull() {
        val digest = "c".repeat(64)
        assertEquals(
            digest,
            ReleaseAssets.parseChecksum("SHA256 (lokeachess-release.apk) = $digest"),
        )
        assertNull(ReleaseAssets.parseChecksum(""))
        assertNull(ReleaseAssets.parseChecksum("no digest here"))
    }

    @Test
    fun theConfiguredAssetNameIsPreferredOverAnyOtherApk() {
        val other = UpdateAsset("app-other.apk", "https://example.test/other")
        val preferred = UpdateAsset("custom.apk", "https://example.test/custom")
        val config = UpdaterConfig.Default.copy(apkAssetName = "custom.apk")
        assertEquals(
            preferred,
            ReleaseAssets.selectApk(listOf(other, preferred), config.apkAssetName),
        )
        assertEquals(
            UpdateAsset("custom.apk.sha256", "https://example.test/sha"),
            ReleaseAssets.selectChecksum(
                listOf(
                    UpdateAsset("app-other.apk.sha256", "https://example.test/other-sha"),
                    UpdateAsset("custom.apk.sha256", "https://example.test/sha"),
                ),
                preferred,
                config.sha256AssetName,
            ),
        )
    }
}
