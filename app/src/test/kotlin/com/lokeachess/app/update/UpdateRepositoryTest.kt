package com.lokeachess.app.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateRepositoryTest {
    private lateinit var context: Context
    private lateinit var preferences: UpdatePreferences
    private lateinit var directory: File
    private var notified = false
    private var notificationCount = 0
    private var startedDownload: File? = null
    private var checksum = ""

    private val update = AvailableUpdate(
        versionName = "1.9",
        versionCode = 10_900,
        notes = "Faster analysis and a new updater.",
        releaseUrl = "https://example.test/releases/1.9",
        apkAsset = UpdateAsset("lokeachess-release.apk", "https://example.test/app.apk", 1L),
        checksumAsset = UpdateAsset("lokeachess-release.apk.sha256", "https://example.test/app.apk.sha256"),
    )

    private val release = GitHubRelease(
        tagName = "v1.9",
        name = "Lokeachess 1.9",
        notes = update.notes,
        htmlUrl = update.releaseUrl,
        isDraft = false,
        isPrerelease = false,
        assets = listOf(update.apkAsset, update.checksumAsset!!),
    )

    private class FakeClient(private val result: Result<GitHubRelease>) : ReleaseClient {
        override suspend fun latestRelease() = result
    }

    private val metadata = object : ApkMetadataReader {
        override fun read(file: File) = ApkMetadata(
            packageName = "com.lokeachess.app",
            versionCode = 10_900L,
            signerFingerprints = setOf("installer"),
        )

        override fun installedSignerFingerprints() = setOf("installer")
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("lokeachess_updates", Context.MODE_PRIVATE).edit().clear().commit()
        preferences = UpdatePreferences(context)
        directory = Files.createTempDirectory("lokeachess-updates").toFile()
        notified = false
        notificationCount = 0
        startedDownload = null
        checksum = ""
        UpdateDownloads.reset()
    }

    @After
    fun tearDown() {
        directory.deleteRecursively()
        UpdateDownloads.reset()
    }

    private fun repository(
        client: ReleaseClient = FakeClient(Result.success(release)),
        downloader: UpdateDownloader = object : UpdateDownloader {
            override suspend fun download(
                url: String,
                destination: File,
                onProgress: (Int) -> Unit,
            ): Result<File> = Result.success(destination)

            override suspend fun readText(url: String): Result<String> = Result.success(checksum)
        },
        installer: (File, AvailableUpdate) -> InstallOutcome = { _, _ -> InstallOutcome.Started },
        notification: (AvailableUpdate) -> Boolean = {
            notified = true
            notificationCount++
            true
        },
    ) = UpdateRepository(
        context = context,
        scope = CoroutineScope(Dispatchers.Unconfined),
        client = client,
        downloader = downloader,
        preferences = preferences,
        metadataReader = metadata,
        installedVersionName = "1.8",
        installedVersionCode = 10_800,
        wifiChecker = { true },
        notificationSender = notification,
        downloadStarter = { request ->
            startedDownload = request.destination
            request.destination.parentFile?.mkdirs()
            request.destination.writeBytes(byteArrayOf(7))
            checksum = Checksums.sha256(request.destination)
            UpdateDownloads.publish(
                DownloadSnapshot(
                    versionName = request.update.versionName,
                    versionCode = request.update.versionCode,
                    progress = 100,
                    bytes = 1L,
                    totalBytes = 1L,
                    status = DownloadStatus.COMPLETED,
                ),
            )
        },
        installer = installer,
        installSettingsOpener = {},
        updatesDirectory = directory,
        clock = { 1_000L },
        ioDispatcher = Dispatchers.Unconfined,
    )

    @Test
    fun checkOffersANewerRelease() {
        val repository = repository()
        repository.check(manual = true)
        assertEquals(UpdatePhase.AVAILABLE, repository.state.value.phase)
        assertEquals(10_900, repository.state.value.available?.versionCode)
    }

    @Test
    fun backgroundCheckNotifiesOnlyOncePerVersion() = runBlocking {
        val repository = repository()
        repository.runBackgroundCheck()
        repository.runBackgroundCheck()
        assertEquals(UpdatePhase.AVAILABLE, repository.state.value.phase)
        assertTrue(notified)
        assertEquals(1, notificationCount)
    }

    @Test
    fun checkWhileAnUpdateIsReadyKeepsTheReadyState() {
        val repository = repository()
        repository.check(manual = true)
        repository.download()
        repository.check(manual = true)
        assertEquals(UpdatePhase.READY, repository.state.value.phase)
        assertTrue(repository.state.value.downloadedApk?.exists() == true)
    }

    @Test
    fun backgroundFailureDoesNotDiscardAReadyDownload() = runBlocking {
        var result = Result.success(release)
        val client = object : ReleaseClient {
            override suspend fun latestRelease() = result
        }
        val repository = repository(client = client)
        repository.check(manual = true)
        repository.download()
        result = Result.failure(IOException("offline"))
        repository.runBackgroundCheck()
        assertEquals(UpdatePhase.READY, repository.state.value.phase)
        assertTrue(repository.state.value.downloadedApk?.exists() == true)
    }

    @Test
    fun checkOnTheLatestReleaseIsQuietlyUpToDate() {
        val oldRelease = release.copy(tagName = "v1.8", name = "Lokeachess 1.8")
        val repository = repository(client = FakeClient(Result.success(oldRelease)))
        repository.check(manual = true)
        assertEquals(UpdatePhase.UP_TO_DATE, repository.state.value.phase)
        assertNull(repository.state.value.available)
        assertFalse(notified)
    }

    @Test
    fun offlineCheckFailsWithoutThrowing() {
        val repository = repository(client = FakeClient(Result.failure(IOException("offline"))))
        repository.check(manual = true)
        assertEquals(UpdatePhase.FAILED, repository.state.value.phase)
        assertNotNull(repository.state.value.message)
    }

    @Test
    fun downloadVerifiesAndBecomesReady() {
        val repository = repository()
        repository.check(manual = true)
        repository.download()
        assertEquals(UpdatePhase.READY, repository.state.value.phase)
        assertTrue(startedDownload?.exists() == true)
        assertEquals(UpdateHistoryStatus.READY, repository.state.value.history.first().status)
    }

    @Test
    fun badChecksumDeletesTheFileAndFails() {
        val repository = repository(
            downloader = object : UpdateDownloader {
                override suspend fun download(
                    url: String,
                    destination: File,
                    onProgress: (Int) -> Unit,
                ): Result<File> = Result.success(destination)

                override suspend fun readText(url: String): Result<String> = Result.success("b".repeat(64))
            },
        )
        repository.check(manual = true)
        repository.download()
        assertEquals(UpdatePhase.FAILED, repository.state.value.phase)
        assertFalse(startedDownload?.exists() == true)
    }

    @Test
    fun installWithoutPermissionAsksForSettings() {
        val repository = repository(installer = { _, _ -> InstallOutcome.NeedsPermission })
        repository.check(manual = true)
        repository.download()
        repository.installDownloaded()
        assertEquals(UpdatePhase.FAILED, repository.state.value.phase)
        assertTrue(repository.state.value.installPermissionRequired)
    }

    @Test
    fun skipAndUnskipRoundTrip() {
        val repository = repository()
        repository.check(manual = true)
        repository.skipVersion()
        assertEquals(UpdatePhase.SKIPPED, repository.state.value.phase)
        assertEquals(10_900, preferences.skippedVersionCode)
        repository.unskipVersion()
        assertEquals(UpdatePhase.AVAILABLE, repository.state.value.phase)
        assertEquals(0, preferences.skippedVersionCode)
    }

    @Test
    fun restoredInstallSuccessClearsTheReadyDownload() {
        val file = File(directory, "lokeachess-1.9.apk").apply { writeBytes(byteArrayOf(9)) }
        preferences.readyUpdate = update
        preferences.readyPath = file.absolutePath
        preferences.readyChecksum = Checksums.sha256(file)
        preferences.lastInstallStatus = UpdateInstaller.STATE_SUCCESS
        preferences.lastInstallVersionCode = update.versionCode

        val repository = repository()

        assertEquals(UpdatePhase.UP_TO_DATE, repository.state.value.phase)
        assertNull(repository.state.value.downloadedApk)
        assertFalse(file.exists())
        assertEquals(UpdateHistoryStatus.INSTALLED, repository.state.value.history.first().status)
    }

    @Test
    fun readyDownloadSurvivesAProcessRestart() {
        val file = File(directory, "lokeachess-1.9.apk").apply { writeBytes(byteArrayOf(9)) }
        preferences.readyUpdate = update
        preferences.readyPath = file.absolutePath
        preferences.readyChecksum = Checksums.sha256(file)

        val repository = repository()

        assertEquals(UpdatePhase.READY, repository.state.value.phase)
        assertEquals(file, repository.state.value.downloadedApk)
    }
}
