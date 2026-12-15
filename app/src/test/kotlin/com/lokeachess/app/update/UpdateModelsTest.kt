package com.lokeachess.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateModelsTest {
    @Test
    fun versionCodesCompareSemanticParts() {
        assertTrue(VersionCodes.compare("1.10", "1.9") > 0)
        assertEquals(0, VersionCodes.compare("v1.7", "1.7.0"))
        assertEquals(10_703, VersionCodes.fromVersionName("1.7.3"))
    }

    @Test
    fun releaseAssetsPreferReleaseApkAndChecksum() {
        val assets = listOf(
            UpdateAsset("lokeachess-debug.apk", "https://example.test/debug", 1),
            UpdateAsset("lokeachess-release.apk", "https://example.test/release", 2),
            UpdateAsset("lokeachess-release.apk.sha256", "https://example.test/sha", 3),
        )
        val apk = ReleaseAssets.selectApk(assets)
        assertEquals("lokeachess-release.apk", apk?.name)
        assertEquals("lokeachess-release.apk.sha256", ReleaseAssets.selectChecksum(assets, apk!!)?.name)
    }

    @Test
    fun checksumParserAcceptsSha256SumsFormat() {
        val digest = "a".repeat(64)
        assertEquals(digest, ReleaseAssets.parseChecksum("$digest  lokeachess-release.apk"))
        assertNull(ReleaseAssets.parseChecksum("not-a-checksum"))
    }

    @Test
    fun draftPrereleaseAndOlderReleasesAreIgnored() {
        val apk = UpdateAsset("lokeachess-release.apk", "https://example.test/release", 1)
        fun release(tag: String, draft: Boolean = false, prerelease: Boolean = false) = GitHubRelease(
            tagName = tag,
            name = tag,
            notes = "Notes",
            htmlUrl = "https://example.test/release",
            isDraft = draft,
            isPrerelease = prerelease,
            assets = listOf(apk),
        )
        assertNull(release("1.8", draft = true).toAvailableUpdate("1.7", 10_700))
        assertNull(release("1.8", prerelease = true).toAvailableUpdate("1.7", 10_700))
        assertNull(release("1.7").toAvailableUpdate("1.7", 10_700))
        assertEquals("1.8", release("1.8").toAvailableUpdate("1.7", 10_700)?.versionName)
    }

}
