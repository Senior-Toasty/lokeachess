package com.lokeachess.updater

import android.content.Context
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.robolectric.Shadows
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
    private var resumeAttempts = 0
    private var installCalls = 0
    private var restartCalls = 0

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

    private class FakeClient(private val result: ReleaseLookup) : ReleaseClient {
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
        resumeAttempts = 0
        installCalls = 0
        restartCalls = 0
        UpdateDownloads.reset()
    }

    @After
    fun tearDown() {
        directory.deleteRecursively()
        UpdateDownloads.reset()
    }

    private fun repository(
        client: ReleaseClient = FakeClient(ReleaseLookup.Found(release)),
        downloader: UpdateDownloader = object : UpdateDownloader {
            override suspend fun download(
                url: String,
                destination: File,
                onProgress: (Int) -> Unit,
                expectedSizeBytes: Long?,
            ): Result<File> = Result.success(destination)

            override suspend fun readText(url: String): Result<String> = Result.success(checksum)
        },
        installer: (File, AvailableUpdate) -> InstallOutcome = { _, _ ->
            installCalls++
            InstallOutcome.Started
        },
        notification: (AvailableUpdate) -> Boolean = {
            notified = true
            notificationCount++
            true
        },
        visible: () -> Boolean = { false },
        resumeConfirmation: ConfirmationResume = ConfirmationResume.GONE,
        restartInstaller: (File, AvailableUpdate) -> InstallOutcome = { _, _ ->
            restartCalls++
            InstallOutcome.Started
        },
        results: MutableStateFlow<InstallResult?> = MutableStateFlow(null),
        sessionHeld: (Int) -> Boolean = { false },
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
        isAppVisible = visible,
        resumeInstallConfirmation = {
            resumeAttempts++
            resumeConfirmation
        },
        restartInstaller = restartInstaller,
        installResults = results,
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
        sessionHeld = sessionHeld,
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
        var result: ReleaseLookup = ReleaseLookup.Found(release)
        val client = object : ReleaseClient {
            override suspend fun latestRelease() = result
        }
        val repository = repository(client = client)
        repository.check(manual = true)
        repository.download()
        result = ReleaseLookup.Failed("offline", "github_offline")
        repository.runBackgroundCheck()
        assertEquals(UpdatePhase.READY, repository.state.value.phase)
        assertTrue(repository.state.value.downloadedApk?.exists() == true)
    }

    @Test
    fun checkOnTheLatestReleaseIsQuietlyUpToDate() {
        val oldRelease = release.copy(tagName = "v1.8", name = "Lokeachess 1.8")
        val repository = repository(client = FakeClient(ReleaseLookup.Found(oldRelease)))
        repository.check(manual = true)
        assertEquals(UpdatePhase.UP_TO_DATE, repository.state.value.phase)
        assertNull(repository.state.value.available)
        assertFalse(notified)
    }

    @Test
    fun aRepositoryWithoutAReleaseIsUpToDateInsteadOfFailed() {
        val repository = repository(
            client = FakeClient(ReleaseLookup.NoRelease("No release has been published on GitHub yet.")),
        )
        repository.check(manual = true)
        assertEquals(UpdatePhase.UP_TO_DATE, repository.state.value.phase)
        assertEquals("No release has been published on GitHub yet.", repository.state.value.message)
        assertNull(repository.state.value.failedReason)
    }

    @Test
    fun offlineCheckFailsWithoutThrowing() {
        val repository = repository(client = FakeClient(ReleaseLookup.Failed("offline", "github_offline")))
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
                expectedSizeBytes: Long?,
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
        val repository = repository(visible = { true }, installer = { _, _ -> InstallOutcome.NeedsPermission })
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
    fun aPendingSessionAndroidDroppedIsNotShownAsWaitingForConfirmation() {
        preferences.apply {
            readyUpdate = update
            readyPath = File(directory, "lokeachess-1.9.apk").apply { writeBytes(ByteArray(1)) }.absolutePath
            lastInstallStatus = UpdateInstaller.STATE_PENDING_USER_ACTION
            lastInstallMessage = "Android is waiting for you to confirm the install."
            lastInstallDetails = "PENDING_USER_ACTION (status -1)"
            lastInstallVersionCode = 10_900
            pendingSessionId = 77
        }

        val state = repository(sessionHeld = { false }).state.value

        assertEquals(UpdatePhase.READY, state.phase)
        assertFalse(state.awaitingConfirmation)
        assertEquals("The update did not finish. Tap Install to try again.", state.message)
        assertNull(state.installDetails)
        assertEquals(0, preferences.pendingSessionId)
    }

    @Test
    fun aPendingSessionThatLandedAfterARestartShowsTheNewVersion() {
        preferences.apply {
            lastInstallStatus = UpdateInstaller.STATE_PENDING_USER_ACTION
            lastInstallVersionCode = 10_800
            pendingSessionId = 78
        }

        val state = repository(sessionHeld = { false }).state.value

        assertEquals(UpdatePhase.UP_TO_DATE, state.phase)
        assertFalse(state.awaitingConfirmation)
        assertEquals("Update installed. You are on the latest version.", state.message)
    }

    @Test
    fun aPendingSessionAndroidStillHoldsKeepsTheConfirmationCard() {
        preferences.apply {
            lastInstallStatus = UpdateInstaller.STATE_PENDING_USER_ACTION
            lastInstallVersionCode = 10_900
            pendingSessionId = 79
        }

        val state = repository(sessionHeld = { it == 79 }).state.value

        assertEquals(UpdatePhase.INSTALLING, state.phase)
        assertTrue(state.awaitingConfirmation)
        assertEquals(79, preferences.pendingSessionId)
    }

    @Test
    fun retryAfterACancelStartsAFreshInstall() {
        val results = MutableStateFlow<InstallResult?>(null)
        val file = File(directory, "lokeachess-1.9.apk").apply { writeBytes("release-bytes".toByteArray()) }
        preferences.readyUpdate = update
        preferences.readyPath = file.absolutePath
        preferences.readyChecksum = Checksums.sha256(file)
        val repository = repository(visible = { true }, results = results)

        results.value = InstallResult(
            UpdateInstaller.STATE_CANCELLED,
            update.versionCode,
            InstallStatusMessages.message(InstallStatusKind.CANCELLED),
            InstallStatusMessages.details(PackageInstaller.STATUS_FAILURE_ABORTED, null),
        )
        assertEquals(UpdatePhase.CANCELLED, repository.state.value.phase)

        repository.retry()

        assertEquals(1, installCalls)
        assertEquals(UpdatePhase.INSTALLING, repository.state.value.phase)
    }

    @Test
    fun aDestroyedSessionIsShownAsAFailureWithAManualWayOut() {
        val results = MutableStateFlow<InstallResult?>(null)
        val file = File(directory, "lokeachess-1.9.apk").apply { writeBytes("release-bytes".toByteArray()) }
        preferences.readyUpdate = update
        preferences.readyPath = file.absolutePath
        preferences.readyChecksum = Checksums.sha256(file)
        val repository = repository(visible = { true }, results = results)

        results.value = InstallResult(
            UpdateInstaller.STATE_FAILURE,
            update.versionCode,
            InstallStatusMessages.message(InstallStatusKind.SESSION_DESTROYED),
            InstallStatusMessages.details(PackageInstaller.STATUS_FAILURE, "Session destroyed"),
        )

        val state = repository.state.value
        assertEquals(UpdatePhase.FAILED, state.phase)
        assertTrue(state.message!!.contains("closed the install session"))
        assertTrue(state.installDetails!!.contains("Session destroyed"))
        assertTrue("The user can still install the file", UpdatePresentation.canInstallManually(state))
    }

    @Test
    fun manualInstallWithoutAFileAsksForANewDownload() {
        val repository = repository()
        preferences.readyUpdate = update

        repository.installManually()

        val state = repository.state.value
        assertEquals(UpdatePhase.FAILED, state.phase)
        assertTrue(state.message!!.contains("Download it again"))
    }

    @Test
    fun retryReusesTheStoredChecksumInsteadOfReadingTheRelease() {
        val file = File(directory, "lokeachess-1.9.apk").apply { writeBytes("release-bytes".toByteArray()) }
        preferences.readyUpdate = update.copy(checksumAsset = null)
        preferences.readyPath = file.absolutePath
        preferences.readyChecksum = Checksums.sha256(file)
        var checksumReads = 0

        val repository = repository(
            visible = { true },
            downloader = object : UpdateDownloader {
                override suspend fun download(
                    url: String,
                    destination: File,
                    onProgress: (Int) -> Unit,
                expectedSizeBytes: Long?,
                ): Result<File> = Result.success(destination)

                override suspend fun readText(url: String): Result<String> {
                    checksumReads++
                    return Result.failure(IOException("offline"))
                }
            },
        )

        repository.retry()

        assertEquals("The verified checksum is reused", 0, checksumReads)
        assertEquals(1, installCalls)
        assertEquals(UpdatePhase.INSTALLING, repository.state.value.phase)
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

    @Test
    fun aDownloadedUpdateWaitsForATapWhenTheAppIsInTheBackground() {
        val repository = repository(visible = { false })

        repository.check(manual = true)
        repository.download()

        assertEquals(UpdatePhase.READY, repository.state.value.phase)
        assertEquals("Update ready, tap to install.", repository.state.value.message)
        assertEquals(0, installCalls)
    }

    @Test
    fun aDownloadedUpdateInstallsRightAwayWhenTheAppIsVisible() {
        val repository = repository(visible = { true })

        repository.check(manual = true)
        repository.download()

        assertEquals(1, installCalls)
        assertEquals(UpdatePhase.INSTALLING, repository.state.value.phase)
        assertFalse(repository.state.value.awaitingConfirmation)
    }

    @Test
    fun tappingInstallWhileTheAppIsHiddenOnlyMarksTheUpdateReady() {
        val repository = repository(visible = { false })
        repository.check(manual = true)
        repository.download()

        repository.installDownloaded()

        assertEquals(UpdatePhase.READY, repository.state.value.phase)
        assertEquals("Update ready, tap to install.", repository.state.value.message)
        assertEquals(0, installCalls)
    }

    @Test
    fun installStartsAsSoonAsTheInstallPermissionIsGranted() {
        Shadows.shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        var permitted = false
        val repository = repository(
            visible = { true },
            installer = { _, _ ->
                installCalls++
                if (permitted) InstallOutcome.Started else InstallOutcome.NeedsPermission
            },
        )
        repository.check(manual = true)
        repository.download()
        repository.installDownloaded()
        assertTrue(repository.state.value.installPermissionRequired)

        permitted = true
        repository.refreshInstallPermission()

        assertEquals(3, installCalls)
        assertFalse(repository.state.value.installPermissionRequired)
        assertEquals(UpdatePhase.INSTALLING, repository.state.value.phase)
    }

    @Test
    fun aGrantedPermissionDoesNotInstallWhileTheAppIsHidden() {
        Shadows.shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        var visible = true
        val repository = repository(
            visible = { visible },
            installer = { _, _ ->
                installCalls++
                InstallOutcome.NeedsPermission
            },
        )
        repository.check(manual = true)
        repository.download()
        assertTrue(repository.state.value.installPermissionRequired)

        visible = false
        repository.refreshInstallPermission()

        assertEquals(1, installCalls)
        assertEquals(UpdatePhase.READY, repository.state.value.phase)
        assertEquals("Update ready, tap to install.", repository.state.value.message)
    }

    @Test
    fun aCancelledInstallIsNotAnErrorAndRetryStartsAgain() {
        val results = MutableStateFlow<InstallResult?>(null)
        val repository = repository(visible = { true }, results = results)
        repository.check(manual = true)
        repository.download()
        assertEquals(1, installCalls)

        results.value = InstallResult(
            state = UpdateInstaller.STATE_CANCELLED,
            versionCode = update.versionCode,
            message = "You cancelled the update.",
            details = "INSTALL_FAILED_ABORTED (status 3) · Session was abandoned",
        )

        val cancelled = repository.state.value
        assertEquals(UpdatePhase.CANCELLED, cancelled.phase)
        assertEquals("You cancelled the update.", cancelled.message)
        assertEquals("INSTALL_FAILED_ABORTED (status 3) · Session was abandoned", cancelled.installDetails)
        assertEquals(UpdateHistoryStatus.CANCELLED, cancelled.history.first().status)
        assertFalse(cancelled.installPermissionRequired)

        repository.retry()

        assertEquals(2, installCalls)
        assertEquals(UpdatePhase.INSTALLING, repository.state.value.phase)
    }

    @Test
    fun aPendingConfirmationIsResumedInsteadOfStartingASecondSession() {
        val results = MutableStateFlow<InstallResult?>(null)
        val repository = repository(
            visible = { true },
            resumeConfirmation = ConfirmationResume.OPENED,
            results = results,
        )
        repository.check(manual = true)
        repository.download()
        assertEquals(1, installCalls)

        results.value = InstallResult(
            state = UpdateInstaller.STATE_PENDING_USER_ACTION,
            versionCode = update.versionCode,
            message = "Android is waiting for you to confirm the install.",
            details = "PENDING_USER_ACTION (status -1)",
        )
        assertEquals(UpdatePhase.INSTALLING, repository.state.value.phase)
        assertTrue(repository.state.value.isAwaitingConfirmation)

        repository.retry()

        assertEquals(1, resumeAttempts)
        assertEquals(1, installCalls)
        assertTrue(repository.state.value.isAwaitingConfirmation)
    }

    @Test
    fun aPendingConfirmationSurvivesARestart() {
        preferences.pendingSessionId = 7
        preferences.lastInstallStatus = UpdateInstaller.STATE_PENDING_USER_ACTION
        preferences.lastInstallMessage = "Android is waiting for you to confirm the install."
        preferences.lastInstallDetails = "PENDING_USER_ACTION (status -1)"

        val repository = repository(sessionHeld = { it == 7 })

        assertEquals(UpdatePhase.INSTALLING, repository.state.value.phase)
        assertTrue(repository.state.value.isAwaitingConfirmation)
        assertEquals("PENDING_USER_ACTION (status -1)", repository.state.value.installDetails)
    }

    @Test
    fun aCancelledInstallSurvivesARestartWithACalmMessage() {
        preferences.lastInstallStatus = UpdateInstaller.STATE_CANCELLED
        preferences.lastInstallDetails = "INSTALL_FAILED_ABORTED (status 3)"

        val repository = repository()

        assertEquals(UpdatePhase.CANCELLED, repository.state.value.phase)
        assertEquals("You cancelled the update.", repository.state.value.message)
    }

    @Test
    fun anInstallErrorIsShownOnceWithTheRawStatusInTheDetails() {
        val results = MutableStateFlow<InstallResult?>(null)
        val repository = repository(visible = { true }, results = results)
        repository.check(manual = true)
        repository.download()

        results.value = InstallResult(
            state = UpdateInstaller.STATE_FAILURE,
            versionCode = update.versionCode,
            message = "There is not enough free space to install the update.",
            details = "INSTALL_FAILED_INSUFFICIENT_STORAGE (status 6)",
        )

        val state = repository.state.value
        assertEquals(UpdatePhase.FAILED, state.phase)
        assertEquals("There is not enough free space to install the update.", state.message)
        assertEquals("INSTALL_FAILED_INSUFFICIENT_STORAGE (status 6)", state.installDetails)
        assertTrue("The raw status must not repeat the plain message", state.failedReason != state.message)
    }

    @Test
    fun askingForANewAttemptWhileTheSessionWaitsStartsAFreshInstall() {
        val results = MutableStateFlow<InstallResult?>(null)
        val repository = repository(
            visible = { true },
            resumeConfirmation = ConfirmationResume.STILL_PENDING,
            results = results,
        )
        repository.check(manual = true)
        repository.download()
        assertEquals(1, installCalls)
        results.value = InstallResult(
            state = UpdateInstaller.STATE_PENDING_USER_ACTION,
            versionCode = update.versionCode,
            message = "Android is waiting for you to confirm the install.",
        )

        repository.retry()

        assertEquals("The pending session is not replaced silently", 1, installCalls)
        assertEquals("An explicit retry starts a fresh session", 1, restartCalls)
    }
}
