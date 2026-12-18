package com.lokeachess.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UpdaterConfigTest {

    @Test
    fun buildsTheReleaseEndpointFromTheOwnerAndName() {
        val config = UpdaterConfig(
            repoOwner = "example",
            repoName = "app",
            fileProviderAuthority = "example.fileprovider",
        )
        assertEquals("https://api.github.com/repos/example/app/releases/latest", config.latestReleaseApiUrl)
        assertEquals("https://github.com/example/app/releases", config.releasesPageUrl)
    }

    @Test
    fun derivesTheChecksumAssetFromTheApkAsset() {
        val config = UpdaterConfig(
            repoOwner = "example",
            repoName = "app",
            apkAssetName = "app-release.apk",
            fileProviderAuthority = "example.fileprovider",
        )
        assertEquals("app-release.apk.sha256", config.sha256AssetName)
    }

    @Test
    fun theShippedConfigurationNamesTheLokeachessRelease() {
        val config = UpdaterConfig.Default
        assertEquals("Senior-Toasty", config.repoOwner)
        assertEquals("lokeachess", config.repoName)
        assertEquals("lokeachess-release.apk", config.apkAssetName)
        assertEquals("com.lokeachess.app.fileprovider", config.fileProviderAuthority)
    }

    @Test
    fun aConfigCannotBeBlank() {
        assertThrows(IllegalArgumentException::class.java) {
            UpdaterConfig(repoOwner = "", repoName = "app", fileProviderAuthority = "a")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UpdaterConfig(repoOwner = "example", repoName = " ", fileProviderAuthority = "a")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UpdaterConfig(repoOwner = "example", repoName = "app", fileProviderAuthority = "")
        }
    }
}
