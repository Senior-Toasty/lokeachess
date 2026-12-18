package com.lokeachess.updater

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GitHubReleaseClientTest {

    private val config = UpdaterConfig.forApplication("com.lokeachess.app")

    private class FakeConnection(
        url: String,
        private val code: Int,
        private val body: String = "",
        private val headers: Map<String, String> = emptyMap(),
        private val failOnRead: Boolean = false,
    ) : HttpURLConnection(URL(url)) {
        override fun connect() = Unit

        override fun disconnect() = Unit

        override fun usingProxy(): Boolean = false

        override fun getResponseCode(): Int {
            if (failOnRead) throw IOException("offline")
            return code
        }

        override fun getHeaderField(name: String?): String? = headers[name]

        override fun getInputStream(): InputStream = ByteArrayInputStream(body.toByteArray())
    }

    private fun client(
        code: Int,
        body: String = "",
        headers: Map<String, String> = emptyMap(),
    ) = GitHubReleaseClient(
        config = config,
        opener = { url -> FakeConnection(url, code, body, headers) },
        clock = { 0L },
    )

    @Test
    fun readsTheLatestRelease() = runBlocking {
        val body = """
            {
              "tag_name": "v1.9.5",
              "name": "Lokeachess 1.9.5",
              "body": "Fixed the updater.",
              "html_url": "https://example.test/releases/1.9.5",
              "draft": false,
              "prerelease": false,
              "assets": [
                {"name": "lokeachess-release.apk", "browser_download_url": "https://example.test/app.apk", "size": 42},
                {"name": "lokeachess-release.apk.sha256", "browser_download_url": "https://example.test/app.sha256"}
              ]
            }
        """.trimIndent()
        val lookup = client(200, body).latestRelease()
        assertTrue(lookup is ReleaseLookup.Found)
        val release = (lookup as ReleaseLookup.Found).release
        assertEquals("v1.9.5", release.tagName)
        assertEquals("Fixed the updater.", release.notes)
        assertEquals(2, release.assets.size)
        assertEquals(42L, release.assets.first().sizeBytes)
    }

    @Test
    fun aRepositoryWithoutAReleaseIsNotAnError() = runBlocking {
        val lookup = client(404).latestRelease()
        assertTrue(lookup is ReleaseLookup.NoRelease)
        assertTrue((lookup as ReleaseLookup.NoRelease).message.contains("No release"))
    }

    @Test
    fun aRateLimitSaysWhenToTryAgain() = runBlocking {
        val lookup = client(403, headers = mapOf("X-RateLimit-Reset" to "1800000000"))
            .latestRelease()
        assertTrue(lookup is ReleaseLookup.Failed)
        val failed = lookup as ReleaseLookup.Failed
        assertEquals("github_rate_limit", failed.fingerprint)
        assertTrue(failed.message.contains("limiting update checks"))
        assertTrue(failed.message.contains("Try again after"))
    }

    @Test
    fun rateLimitWithoutAResetTimeStaysGeneric() {
        assertEquals(
            "GitHub is limiting update checks. Try again later.",
            GitHubReleaseClient.rateLimitMessage(null),
        )
    }

    @Test
    fun serverErrorsAreReportedWithTheStatusCode() = runBlocking {
        val lookup = client(500).latestRelease()
        assertTrue(lookup is ReleaseLookup.Failed)
        assertEquals("github_http_500", (lookup as ReleaseLookup.Failed).fingerprint)
        assertTrue(lookup.message.contains("HTTP 500"))
    }

    @Test
    fun anUnreadableBodyDoesNotThrow() = runBlocking {
        val lookup = client(200, "not json").latestRelease()
        assertTrue(lookup is ReleaseLookup.Failed)
        assertEquals("github_unreadable", (lookup as ReleaseLookup.Failed).fingerprint)
    }

    @Test
    fun anOfflineDeviceGetsAReadableMessage() = runBlocking {
        val unreachable = GitHubReleaseClient(
            config = config,
            opener = { throw IOException("offline") },
        )
        val dropped = GitHubReleaseClient(
            config = config,
            opener = { url -> FakeConnection(url, 200, failOnRead = true) },
        )
        listOf(unreachable.latestRelease(), dropped.latestRelease()).forEach { lookup ->
            assertTrue(lookup is ReleaseLookup.Failed)
            val failed = lookup as ReleaseLookup.Failed
            assertEquals("github_offline", failed.fingerprint)
            assertTrue(failed.message.contains("Could not reach GitHub"))
        }
    }

    @Test
    fun parsingSkipsAssetsWithoutADownloadUrl() {
        val release = GitHubReleaseClient.parseRelease(
            """{"tag_name":"v2.0","assets":[{"name":"broken"},{"name":"app.apk","browser_download_url":"https://example.test/app.apk"}]}""",
        )
        assertEquals("v2.0", release.tagName)
        assertEquals(1, release.assets.size)
        assertNull(release.assets.single().sizeBytes)
    }

    @Test
    fun theConfiguredRepositoryIsTheOnlySource() {
        assertEquals(
            "https://api.github.com/repos/Senior-Toasty/lokeachess/releases/latest",
            config.latestReleaseApiUrl,
        )
        assertEquals("lokeachess-release.apk.sha256", config.sha256AssetName)
        assertEquals("com.lokeachess.app.fileprovider", config.fileProviderAuthority)
    }
}
