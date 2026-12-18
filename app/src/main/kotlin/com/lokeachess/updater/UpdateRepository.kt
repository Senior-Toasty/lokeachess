package com.lokeachess.updater

import android.content.Context
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.lokeachess.app.AppVisibility
import com.lokeachess.app.BuildConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class UpdateRepository(
    private val context: Context,
    private val scope: CoroutineScope,
    private val config: UpdaterConfig = UpdaterConfig.forApplication(context.packageName),
    private val client: ReleaseClient = GitHubReleaseClient(config),
    private val downloader: UpdateDownloader = HttpUpdateDownloader(),
    private val preferences: UpdatePreferences = UpdatePreferences(context),
    private val metadataReader: ApkMetadataReader = AndroidApkMetadataReader(context),
    private val installedVersionName: String = BuildConfig.VERSION_NAME,
    private val installedVersionCode: Int = BuildConfig.VERSION_CODE,
    private val wifiChecker: () -> Boolean = { isOnWifi(context) },
    private val notificationSender: (AvailableUpdate) -> Boolean = {
        UpdateNotifications.notifyUpdateReady(context, it)
    },
    private val downloadStarter: (DownloadRequest) -> Unit = {
        UpdateDownloadService.start(context, it)
    },
    private val installer: (File, AvailableUpdate) -> InstallOutcome = { file, update ->
        UpdateInstaller.install(context, file, update)
    },
    private val installSettingsOpener: () -> Unit = {
        UpdateInstaller.openInstallSettings(context)
    },
    private val installResults: StateFlow<InstallResult?> = UpdateInstaller.results,
    private val isAppVisible: () -> Boolean = AppVisibility::isAppVisible,
    private val resumeInstallConfirmation: () -> ConfirmationResume = {
        UpdateInstaller.resumePendingConfirmation(context)
    },
    private val restartInstaller: (File, AvailableUpdate) -> InstallOutcome = { file, update ->
        UpdateInstaller.restartInstall(context, file, update)
    },
    private val sessionHeld: (Int) -> Boolean = { sessionId -> UpdateInstaller.sessionExists(context, sessionId) },
    private val updatesDirectory: File = UpdateFiles.directory(context),
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow(
        UpdateUiState(
            autoCheck = preferences.autoCheck,
            wifiOnly = preferences.wifiOnly,
            batteryNotLow = preferences.batteryNotLow,
            checkIntervalHours = preferences.checkIntervalHours,
            skippedVersionName = preferences.skippedVersionName,
            skippedVersionCode = preferences.skippedVersionCode.takeIf { it > 0 },
            history = preferences.history,
            notificationsEnabled = UpdateNotifications.notificationsEnabled(context),
        ),
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    /**
     * Just the "what's new" entry, so the screen that shows it is not invalidated by every
     * download progress tick.
     */
    val whatsNew: StateFlow<WhatsNew?> = _state
        .map { it.whatsNew }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, _state.value.whatsNew)

    private val checkInFlight = AtomicBoolean(false)
    private val verificationMutex = Mutex()

    init {
        UpdateNotifications.ensureChannels(context)
        runCatching { UpdateScheduler.schedule(context, preferences) }
        scope.launch(ioDispatcher) { restorePersistedState() }
        scope.launch { installResults.collect { result -> result?.let(::handleInstallResult) } }
        scope.launch { UpdateDownloads.state.collect { snapshot -> snapshot?.let(::handleDownloadSnapshot) } }
    }

    fun checkAutomatically() {
        if (!preferences.autoCheck) return
        if (_state.value.phase == UpdatePhase.DOWNLOADING || _state.value.phase == UpdatePhase.INSTALLING) return
        val intervalMillis = preferences.checkIntervalHours.coerceIn(
            UpdateScheduler.MIN_INTERVAL_HOURS,
            UpdateScheduler.MAX_INTERVAL_HOURS,
        ) * 60L * 60L * 1000L
        if (clock() - preferences.lastCheckMillis < intervalMillis) return
        scope.launch { performCheck(manual = false, background = true) }
    }

    fun check(manual: Boolean) {
        if (_state.value.phase == UpdatePhase.DOWNLOADING || _state.value.phase == UpdatePhase.INSTALLING) return
        if (manual) _state.update { it.copy(message = null, failedReason = null) }
        scope.launch { performCheck(manual = manual, background = false) }
    }

    suspend fun runBackgroundCheck() {
        if (!preferences.autoCheck) return
        if (_state.value.phase == UpdatePhase.DOWNLOADING || _state.value.phase == UpdatePhase.INSTALLING) return
        performCheck(manual = false, background = true)
    }

    private suspend fun performCheck(manual: Boolean, background: Boolean) {
        if (!checkInFlight.compareAndSet(false, true)) return
        val previousPhase = _state.value.phase
        val previousHadDownload = _state.value.downloadedApk != null
        val previousMessage = _state.value.message
        val previousFailedReason = _state.value.failedReason
        try {
            _state.update {
                it.copy(
                    phase = UpdatePhase.CHECKING,
                    message = null,
                    failedReason = null,
                    installPermissionRequired = false,
                )
            }
            val lookup = client.latestRelease()
            preferences.lastCheckMillis = clock()
            when (lookup) {
                is ReleaseLookup.Found -> handleCheckResult(lookup.release, manual, background)
                is ReleaseLookup.NoRelease -> _state.update {
                    it.copy(
                        phase = UpdatePhase.UP_TO_DATE,
                        latestVersionName = null,
                        latestVersionCode = null,
                        available = null,
                        failedReason = null,
                        message = if (manual) lookup.message else null,
                    )
                }
                is ReleaseLookup.Failed -> {
                    Log.w(TAG, "Update check failed (${lookup.fingerprint})")
                    val reason = lookup.message
                    _state.update {
                        val preserve = background && (
                            previousHadDownload ||
                                previousPhase == UpdatePhase.READY ||
                                previousPhase == UpdatePhase.AVAILABLE
                            )
                        it.copy(
                            phase = when {
                                !preserve -> UpdatePhase.FAILED
                                previousPhase == UpdatePhase.READY ||
                                    previousPhase == UpdatePhase.AVAILABLE -> previousPhase
                                previousHadDownload -> UpdatePhase.READY
                                else -> it.phase
                            },
                            failedReason = if (preserve) previousFailedReason else reason,
                            message = if (manual) {
                                "Could not check for updates. $reason"
                            } else if (preserve) {
                                previousMessage
                            } else {
                                it.message
                            },
                        )
                    }
                }
            }
        } finally {
            checkInFlight.set(false)
        }
    }

    private fun handleCheckResult(release: GitHubRelease, manual: Boolean, background: Boolean) {
        when (val decision = release.evaluateUpdate(installedVersionName, installedVersionCode, config)) {
            is UpdateDecision.Available -> {
                val skipped = preferences.skippedVersionCode == decision.update.versionCode
                val currentlyReady = _state.value.available?.versionCode == decision.update.versionCode &&
                    _state.value.downloadedApk != null
                val currentlyDownloading = _state.value.phase == UpdatePhase.DOWNLOADING &&
                    _state.value.available?.versionCode == decision.update.versionCode
                val alreadyNotified = preferences.lastNotifiedVersionCode == decision.update.versionCode
                if (background && !skipped && !currentlyReady && !alreadyNotified) {
                    val notified = notificationSender(decision.update)
                    if (notified) preferences.lastNotifiedVersionCode = decision.update.versionCode
                    _state.update { it.copy(notificationsEnabled = notified || it.notificationsEnabled) }
                }
                _state.update {
                    it.copy(
                        phase = when {
                            currentlyReady -> UpdatePhase.READY
                            currentlyDownloading -> UpdatePhase.DOWNLOADING
                            skipped -> UpdatePhase.SKIPPED
                            else -> UpdatePhase.AVAILABLE
                        },
                        available = decision.update,
                        latestVersionName = decision.latest.name,
                        latestVersionCode = decision.latest.code,
                        skippedVersionName = preferences.skippedVersionName,
                        skippedVersionCode = preferences.skippedVersionCode.takeIf { code -> code > 0 },
                        failedReason = null,
                        message = if (skipped && manual) {
                            "Version ${decision.update.versionName} is skipped. Tap Unskip to offer it again."
                        } else {
                            null
                        },
                    )
                }
            }

            is UpdateDecision.UpToDate -> {
                _state.value.downloadedApk?.takeIf { it.exists() }?.delete()
                preferences.clearReady()
                preferences.clearPending()
                UpdateDownloads.reset()
                _state.update {
                    it.copy(
                        phase = UpdatePhase.UP_TO_DATE,
                        latestVersionName = decision.latest.name,
                        latestVersionCode = decision.latest.code,
                        available = null,
                        downloadedApk = null,
                        downloadProgress = null,
                        failedReason = null,
                        message = if (manual) {
                            "You are on the latest version (installed $installedVersionName, " +
                                "latest ${decision.latest.name})."
                        } else {
                            null
                        },
                    )
                }
            }

            is UpdateDecision.MissingApk -> _state.update {
                it.copy(
                    phase = UpdatePhase.UP_TO_DATE,
                    latestVersionName = decision.latest.name,
                    latestVersionCode = decision.latest.code,
                    available = null,
                    message = if (manual) "The latest release has no installable APK." else null,
                )
            }

            is UpdateDecision.Ignored -> _state.update {
                it.copy(
                    phase = UpdatePhase.UP_TO_DATE,
                    latestVersionName = decision.latest.name,
                    latestVersionCode = decision.latest.code,
                    available = null,
                    message = if (manual) "No stable release is available." else null,
                )
            }

            is UpdateDecision.InvalidVersion -> _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    latestVersionName = null,
                    latestVersionCode = null,
                    available = null,
                    failedReason = "Release tag '${decision.rawTag}' is not a valid version.",
                    message = if (manual) {
                        "The latest release tag '${decision.rawTag}' is not a valid version. No update was offered."
                    } else {
                        null
                    },
                )
            }
        }
    }

    fun download() {
        val update = _state.value.available ?: return
        if (_state.value.phase == UpdatePhase.DOWNLOADING || _state.value.phase == UpdatePhase.INSTALLING) return
        if (_state.value.wifiOnly && !wifiChecker()) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    failedReason = "Wi-Fi is required for downloads.",
                    message = "Connect to Wi-Fi, or turn off Wi-Fi-only downloads.",
                )
            }
            return
        }
        if (update.checksumAsset == null) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    failedReason = "Release has no SHA-256 checksum.",
                    message = "This release has no checksum file, so the update was not downloaded.",
                )
            }
            return
        }
        val destination = updateFile(update)
        preferences.pendingUpdate = update
        preferences.pendingPath = destination.absolutePath
        UpdateDownloads.reset()
        _state.update {
            it.copy(
                phase = UpdatePhase.DOWNLOADING,
                available = update,
                downloadProgress = 0,
                downloadBytes = 0L,
                downloadTotalBytes = update.apkAsset.sizeBytes,
                downloadedApk = null,
                message = null,
                failedReason = null,
                installPermissionRequired = false,
            )
        }
        runCatching { downloadStarter(DownloadRequest(update, destination)) }
            .onFailure { error ->
                preferences.clearPending()
                _state.update {
                    it.copy(
                        phase = UpdatePhase.FAILED,
                        downloadProgress = null,
                        failedReason = error.message ?: "Could not start the download.",
                        message = "Could not start the download. ${error.message ?: "Try again."}",
                    )
                }
            }
    }

    private fun handleDownloadSnapshot(snapshot: DownloadSnapshot) {
        val current = _state.value
        val update = current.available ?: return
        if (snapshot.versionCode != update.versionCode) return
        when (snapshot.status) {
            DownloadStatus.RUNNING -> {
                if (current.phase == UpdatePhase.DOWNLOADING) {
                    _state.update {
                        it.copy(
                            downloadProgress = snapshot.progress,
                            downloadBytes = snapshot.bytes,
                            downloadTotalBytes = snapshot.totalBytes ?: it.downloadTotalBytes,
                        )
                    }
                }
            }

            DownloadStatus.COMPLETED -> {
                val path = preferences.pendingPath ?: updateFile(update).absolutePath
                val file = File(path)
                if (!file.exists() || file.length() == 0L) {
                    _state.update {
                        it.copy(
                            phase = UpdatePhase.FAILED,
                            downloadProgress = null,
                            failedReason = "The downloaded file is empty.",
                            message = "The downloaded file is empty. Tap Retry to download it again.",
                        )
                    }
                    return
                }
                _state.update {
                    it.copy(
                        downloadProgress = 100,
                        downloadBytes = file.length(),
                        downloadTotalBytes = file.length(),
                        message = "Download finished. Verifying…",
                    )
                }
                scope.launch {
                    if (verifyAndPromote(update, file)) {
                        if (isAppVisible()) startInstall(update, file) else markReadyForManualInstall()
                    }
                }
            }

            DownloadStatus.FAILED -> _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    downloadProgress = null,
                    failedReason = snapshot.error ?: "Download failed.",
                    message = "Download failed. ${snapshot.error ?: "Check your connection and tap Retry."}",
                )
            }
        }
    }

    private suspend fun verifyAndPromote(update: AvailableUpdate, file: File): Boolean =
        verificationMutex.withLock {
            val expected = preferences.readyChecksum?.takeIf { it.isNotBlank() } ?: run {
                val checksumAsset = update.checksumAsset
                if (checksumAsset == null) {
                    return@withLock failVerification(
                        file,
                        "This release has no SHA-256 checksum, so the update was not installed.",
                    )
                }
                val checksumText = downloader.readText(checksumAsset.downloadUrl).getOrElse { error ->
                    _state.update {
                        it.copy(
                            phase = UpdatePhase.FAILED,
                            downloadProgress = null,
                            failedReason = "Could not read the release checksum.",
                            message = "Could not read the release checksum. ${error.message ?: "Try again later."}",
                        )
                    }
                    return@withLock false
                }
                ReleaseAssets.parseChecksum(checksumText, update.apkAsset.name)
            }
            val actual = withContext(ioDispatcher) { Checksums.sha256(file) }
            val verification = UpdateVerifier.verify(
                expectedSha256 = expected,
                actualSha256 = actual,
                apk = metadataReader.read(file),
                expectedPackageName = context.packageName,
                expectedVersionCode = update.versionCode,
                installedVersionCode = installedVersionCode,
                installedSignerFingerprints = metadataReader.installedSignerFingerprints(),
            )
            if (verification is UpdateVerification.Invalid) {
                return@withLock failVerification(file, verification.reason)
            }
            preferences.readyUpdate = update
            preferences.readyPath = file.absolutePath
            preferences.readyChecksum = expected
            preferences.clearPending()
            recordHistory(update, UpdateHistoryStatus.READY)
            _state.update {
                it.copy(
                    phase = UpdatePhase.READY,
                    available = update,
                    downloadedApk = file,
                    downloadProgress = 100,
                    downloadBytes = file.length(),
                    downloadTotalBytes = file.length(),
                    failedReason = null,
                    message = "Download verified.",
                )
            }
            true
        }

    private fun failVerification(file: File, reason: String): Boolean {
        file.delete()
        File("${file.path}.part").delete()
        preferences.clearPending()
        preferences.clearReady()
        _state.value.available?.let { recordHistory(it, UpdateHistoryStatus.FAILED) }
        _state.update {
            it.copy(
                phase = UpdatePhase.FAILED,
                downloadProgress = null,
                downloadedApk = null,
                failedReason = reason,
                message = reason,
            )
        }
        return false
    }

    fun installDownloaded() {
        val current = _state.value
        if (current.phase == UpdatePhase.DOWNLOADING) return
        if (current.phase == UpdatePhase.INSTALLING && !current.awaitingConfirmation) return
        if (!isAppVisible()) {
            markReadyForManualInstall()
            return
        }
        if (current.awaitingConfirmation) {
            when (resumeAwaitingConfirmation()) {
                ConfirmationResume.OPENED -> return
                ConfirmationResume.STILL_PENDING -> return
                ConfirmationResume.GONE -> Unit
            }
        } else if (resumeAwaitingConfirmation() == ConfirmationResume.OPENED) {
            return
        }
        val update = current.available ?: preferences.readyUpdate ?: return
        val file = current.downloadedApk ?: preferences.readyPath?.let(::File)
        if (file == null || !file.exists()) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    downloadedApk = null,
                    failedReason = "The update file is missing.",
                    message = "The update file is missing. Download it again.",
                )
            }
            return
        }
        _state.update {
            it.copy(
                phase = UpdatePhase.INSTALLING,
                message = "Checking the downloaded update…",
                failedReason = null,
                installDetails = null,
                awaitingConfirmation = false,
                installPermissionRequired = false,
            )
        }
        scope.launch {
            if (verifyBeforeInstall(update, file)) startInstall(update, file)
        }
    }

    /** Starts a fresh session because the user asked for another attempt. */
    fun restartInstall() {
        val current = _state.value
        val update = current.available ?: preferences.readyUpdate ?: return
        if (!isAppVisible()) {
            markReadyForManualInstall()
            return
        }
        val file = current.downloadedApk ?: preferences.readyPath?.let(::File)
        if (file == null || !file.exists()) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    downloadedApk = null,
                    awaitingConfirmation = false,
                    failedReason = "The update file is missing.",
                    message = "The update file is missing. Download it again.",
                )
            }
            return
        }
        _state.update {
            it.copy(
                phase = UpdatePhase.INSTALLING,
                message = "Checking the downloaded update…",
                failedReason = null,
                installDetails = null,
                awaitingConfirmation = false,
                installPermissionRequired = false,
            )
        }
        scope.launch {
            if (verifyBeforeInstall(update, file)) startInstall(update, file, restart = true)
        }
    }

    /**
     * Installs the downloaded file with Android's own installer. This is the fallback when the
     * PackageInstaller session flow cannot finish, and it never touches a session Android holds.
     */
    fun installManually() {
        val current = _state.value
        val update = current.available ?: preferences.readyUpdate ?: return
        val file = current.downloadedApk ?: preferences.readyPath?.let(::File)
        if (file == null || !file.exists()) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    downloadedApk = null,
                    awaitingConfirmation = false,
                    failedReason = "The update file is missing.",
                    message = "The update file is missing. Download it again.",
                )
            }
            return
        }
        UpdateDiagnostics.record(context, "manual install opened for ${file.name}")
        when (val outcome = UpdateInstaller.openWithSystemInstaller(context, file)) {
            is InstallOutcome.Failed -> _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    failedReason = outcome.message,
                    message = "Android's installer could not be opened. ${outcome.message}",
                )
            }

            else -> _state.update {
                it.copy(
                    message = "Android's installer is open. Confirm the update there.",
                    failedReason = null,
                )
            }
        }
    }

    /** Reopens the confirmation screen for a session Android is still holding. */
    private fun resumeAwaitingConfirmation(): ConfirmationResume {
        val state = _state.value
        if (!state.awaitingConfirmation && preferences.pendingSessionId <= 0) {
            return ConfirmationResume.GONE
        }
        val resumed = resumeInstallConfirmation()
        if (resumed == ConfirmationResume.GONE) return ConfirmationResume.GONE
        _state.update {
            it.copy(
                phase = UpdatePhase.INSTALLING,
                awaitingConfirmation = true,
                message = InstallStatusMessages.message(InstallStatusKind.PENDING_CONFIRMATION),
                failedReason = null,
                installDetails = null,
            )
        }
        return resumed
    }

    private suspend fun verifyBeforeInstall(update: AvailableUpdate, file: File): Boolean {
        val verification = withContext(ioDispatcher) {
            UpdateVerifier.verify(
                expectedSha256 = preferences.readyChecksum,
                actualSha256 = Checksums.sha256(file),
                apk = metadataReader.read(file),
                expectedPackageName = context.packageName,
                expectedVersionCode = update.versionCode,
                installedVersionCode = installedVersionCode,
                installedSignerFingerprints = metadataReader.installedSignerFingerprints(),
            )
        }
        if (verification is UpdateVerification.Invalid) {
            failVerification(file, verification.reason)
            return false
        }
        return true
    }

    private suspend fun startInstall(update: AvailableUpdate, file: File, restart: Boolean = false) {
        val install = if (restart) restartInstaller else installer
        UpdateDiagnostics.record(
            context,
            if (restart) "retry requested for ${update.versionName}" else "install requested for ${update.versionName}",
        )
        when (val outcome = withContext(ioDispatcher) { install(file, update) }) {
            InstallOutcome.NeedsPermission -> _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    installPermissionRequired = true,
                    failedReason = "Install permission is required.",
                    message = "Allow Lokeachess to install unknown apps, then tap Install update again.",
                )
            }

            InstallOutcome.Backgrounded -> markReadyForManualInstall()

            InstallOutcome.AwaitingConfirmation -> _state.update {
                it.copy(
                    phase = UpdatePhase.INSTALLING,
                    awaitingConfirmation = true,
                    message = InstallStatusMessages.message(InstallStatusKind.PENDING_CONFIRMATION),
                    failedReason = null,
                    installDetails = InstallStatusMessages.details(
                        PackageInstaller.STATUS_PENDING_USER_ACTION,
                        "waiting for your confirmation",
                    ),
                    installPermissionRequired = false,
                )
            }

            is InstallOutcome.Failed -> _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    failedReason = outcome.message,
                    message = "Android could not start the update. ${outcome.message}",
                )
            }

            InstallOutcome.Started -> {
                UpdateDiagnostics.record(context, "install session started")
                recordHistory(update, UpdateHistoryStatus.INSTALLING)
                _state.update {
                    it.copy(
                        phase = UpdatePhase.INSTALLING,
                        message = "Android is installing the update. It may ask you to confirm.",
                        failedReason = null,
                        installDetails = null,
                        installPermissionRequired = false,
                    )
                }
            }
        }
    }

    /** A verified update is kept on disk until the user can tap install from the card. */
    private fun markReadyForManualInstall() {
        val update = _state.value.available ?: preferences.readyUpdate ?: return
        _state.update {
            it.copy(
                phase = UpdatePhase.READY,
                message = "Update ready, tap to install.",
                failedReason = null,
                installDetails = null,
                awaitingConfirmation = false,
            )
        }
        UpdateNotifications.notifyInstallReady(context, update)
    }

    private fun handleInstallResult(result: InstallResult) {
        val update = _state.value.available ?: preferences.readyUpdate
        UpdateDiagnostics.record(
            context,
            "handled result state=${result.state} message=${result.message} details=${result.details}",
        )
        when (result.state) {
            UpdateInstaller.STATE_SUCCESS -> {
                update?.let { recordHistory(it, UpdateHistoryStatus.INSTALLED) }
                preferences.clearReady()
                preferences.clearPending()
                preferences.clearLastInstall()
                preferences.clearPendingSession()
                preferences.clearAwaitingSessions()
                UpdateDownloads.reset()
                _state.update {
                    it.copy(
                        phase = UpdatePhase.UP_TO_DATE,
                        available = null,
                        downloadedApk = null,
                        downloadProgress = null,
                        message = "Update installed.",
                        failedReason = null,
                        installDetails = null,
                        awaitingConfirmation = false,
                        installPermissionRequired = false,
                    )
                }
            }

            UpdateInstaller.STATE_PENDING_USER_ACTION -> _state.update {
                it.copy(
                    phase = UpdatePhase.INSTALLING,
                    awaitingConfirmation = true,
                    message = result.message
                        ?: InstallStatusMessages.message(InstallStatusKind.PENDING_CONFIRMATION),
                    failedReason = null,
                    installDetails = result.details,
                )
            }

            UpdateInstaller.STATE_CANCELLED -> {
                update?.let { recordHistory(it, UpdateHistoryStatus.CANCELLED) }
                _state.update {
                    it.copy(
                        phase = UpdatePhase.CANCELLED,
                        awaitingConfirmation = false,
                        message = result.message ?: InstallStatusMessages.message(InstallStatusKind.CANCELLED),
                        failedReason = null,
                        installDetails = result.details,
                    )
                }
            }

            else -> {
                update?.let { recordHistory(it, UpdateHistoryStatus.FAILED) }
                _state.update {
                    it.copy(
                        phase = UpdatePhase.FAILED,
                        awaitingConfirmation = false,
                        message = result.message
                            ?: InstallStatusMessages.message(InstallStatusKind.FAILED),
                        failedReason = result.details,
                        installDetails = result.details,
                    )
                }
            }
        }
    }

    fun skipVersion() {
        val update = _state.value.available ?: return
        if (_state.value.phase == UpdatePhase.DOWNLOADING || _state.value.phase == UpdatePhase.INSTALLING) return
        preferences.skippedVersionCode = update.versionCode
        preferences.skippedVersionName = update.versionName
        _state.value.downloadedApk?.takeIf { it.exists() }?.delete()
        preferences.clearReady()
        preferences.clearPending()
        _state.update {
            it.copy(
                phase = UpdatePhase.SKIPPED,
                downloadedApk = null,
                downloadProgress = null,
                skippedVersionCode = update.versionCode,
                skippedVersionName = update.versionName,
                message = "Version ${update.versionName} is skipped. Tap Unskip to offer it again.",
            )
        }
    }

    fun unskipVersion() {
        preferences.skippedVersionCode = 0
        preferences.skippedVersionName = null
        val update = _state.value.available
        _state.update {
            it.copy(
                phase = if (update != null) UpdatePhase.AVAILABLE else UpdatePhase.IDLE,
                skippedVersionCode = null,
                skippedVersionName = null,
                message = null,
                failedReason = null,
            )
        }
    }

    fun retry() {
        val current = _state.value
        val update = current.available ?: preferences.readyUpdate ?: return
        if (current.phase == UpdatePhase.DOWNLOADING) return
        if (current.phase == UpdatePhase.INSTALLING && !current.awaitingConfirmation) return
        if (current.awaitingConfirmation || preferences.pendingSessionId > 0) {
            when (resumeAwaitingConfirmation()) {
                ConfirmationResume.OPENED -> return
                ConfirmationResume.STILL_PENDING -> {
                    restartInstall()
                    return
                }
                ConfirmationResume.GONE -> Unit
            }
        }
        val readyFile = current.downloadedApk
            ?: preferences.readyPath?.let(::File)
            ?: preferences.pendingPath?.let(::File)
        if (readyFile != null && readyFile.exists()) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.DOWNLOADING,
                    downloadProgress = 0,
                    failedReason = null,
                    installDetails = null,
                    awaitingConfirmation = false,
                    message = "Verifying the downloaded update…",
                )
            }
            scope.launch {
                if (verifyAndPromote(update, readyFile)) {
                    if (isAppVisible()) startInstall(update, readyFile) else markReadyForManualInstall()
                }
            }
        } else {
            download()
        }
    }

    fun dismissWhatsNew() {
        preferences.whatsNew = null
        _state.update { it.copy(whatsNew = null) }
    }

    fun setAutoCheck(enabled: Boolean) {
        preferences.autoCheck = enabled
        _state.update { it.copy(autoCheck = enabled) }
        schedule()
    }

    fun setWifiOnly(enabled: Boolean) {
        preferences.wifiOnly = enabled
        _state.update { it.copy(wifiOnly = enabled) }
        schedule()
    }

    fun setBatteryNotLow(enabled: Boolean) {
        preferences.batteryNotLow = enabled
        _state.update { it.copy(batteryNotLow = enabled) }
        schedule()
    }

    fun setCheckIntervalHours(hours: Int) {
        val safe = hours.coerceIn(UpdateScheduler.MIN_INTERVAL_HOURS, UpdateScheduler.MAX_INTERVAL_HOURS)
        preferences.checkIntervalHours = safe
        _state.update { it.copy(checkIntervalHours = safe) }
        schedule()
    }

    fun openInstallSettings() {
        installSettingsOpener()
    }

    fun refreshInstallPermission() {
        if (!state.value.installPermissionRequired) return
        if (!UpdateInstaller.canRequestInstalls(context)) return
        _state.update {
            it.copy(
                installPermissionRequired = false,
                failedReason = null,
                installDetails = null,
            )
        }
        if (!isAppVisible()) {
            markReadyForManualInstall()
            return
        }
        _state.update {
            it.copy(
                phase = if (it.downloadedApk != null) UpdatePhase.READY else it.phase,
                message = "Install permission is ready. Tap Install update.",
            )
        }
        if (state.value.downloadedApk != null) installDownloaded()
    }

    fun refreshNotificationSetting() {
        _state.update { it.copy(notificationsEnabled = UpdateNotifications.notificationsEnabled(context)) }
    }

    private fun schedule() {
        runCatching { UpdateScheduler.schedule(context, preferences) }
    }

    private suspend fun restorePersistedState() {
        cleanupInstalledDownloads()
        reconcileInstalledVersion()
        restoreReady()
        restorePending()
        restoreLastInstallResult()
    }

    private fun restoreReady() {
        val update = preferences.readyUpdate ?: return
        val path = preferences.readyPath ?: return
        val file = File(path)
        if (!file.exists() || update.versionCode <= installedVersionCode) {
            preferences.clearReady()
            file.delete()
            return
        }
        _state.update {
            it.copy(
                phase = UpdatePhase.READY,
                available = update,
                latestVersionName = update.versionName,
                latestVersionCode = update.versionCode,
                downloadedApk = file,
                downloadProgress = 100,
                downloadBytes = file.length(),
                downloadTotalBytes = file.length(),
                message = "Update ready, tap to install.",
            )
        }
    }

    private fun restorePending() {
        if (preferences.readyUpdate != null) return
        val update = preferences.pendingUpdate ?: return
        val path = preferences.pendingPath ?: return
        val file = File(path)
        val part = File("${file.path}.part")
        if (file.exists() && file.length() > 0L) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    available = update,
                    latestVersionName = update.versionName,
                    latestVersionCode = update.versionCode,
                    downloadProgress = null,
                    failedReason = "Download finished but was not verified.",
                    message = "Tap Retry to verify the downloaded update.",
                )
            }
        } else if (part.exists() && part.length() > 0L) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    available = update,
                    latestVersionName = update.versionName,
                    latestVersionCode = update.versionCode,
                    downloadProgress = null,
                    downloadBytes = part.length(),
                    downloadTotalBytes = update.apkAsset.sizeBytes,
                    failedReason = "Download was interrupted.",
                    message = "Download paused. Tap Retry to resume.",
                )
            }
        } else {
            preferences.clearPending()
        }
    }

    private fun restoreLastInstallResult() {
        val state = preferences.lastInstallStatus
        if (state == 0) return
        val update = _state.value.available ?: preferences.readyUpdate
        when (state) {
            UpdateInstaller.STATE_SUCCESS -> {
                update?.let { recordHistory(it, UpdateHistoryStatus.INSTALLED) }
                _state.value.downloadedApk?.takeIf { it.exists() }?.delete()
                preferences.clearReady()
                preferences.clearPending()
                UpdateDownloads.reset()
                _state.update {
                    it.copy(
                        phase = UpdatePhase.UP_TO_DATE,
                        available = null,
                        downloadedApk = null,
                        downloadProgress = null,
                        message = "Update installed. Lokeachess will restart.",
                        failedReason = null,
                        installDetails = null,
                        awaitingConfirmation = false,
                        installPermissionRequired = false,
                    )
                }
            }
            UpdateInstaller.STATE_PENDING_USER_ACTION -> restorePendingConfirmation()
            UpdateInstaller.STATE_CANCELLED -> _state.update {
                it.copy(
                    phase = UpdatePhase.CANCELLED,
                    awaitingConfirmation = false,
                    message = preferences.lastInstallMessage
                        ?: InstallStatusMessages.message(InstallStatusKind.CANCELLED),
                    failedReason = null,
                    installDetails = preferences.lastInstallDetails,
                )
            }
            UpdateInstaller.STATE_FAILURE -> _state.update {
                it.copy(
                    phase = UpdatePhase.FAILED,
                    awaitingConfirmation = false,
                    message = preferences.lastInstallMessage
                        ?: InstallStatusMessages.message(InstallStatusKind.FAILED),
                    failedReason = preferences.lastInstallDetails,
                    installDetails = preferences.lastInstallDetails,
                )
            }
        }
        preferences.clearLastInstall()
    }

    /**
     * A session Android no longer holds cannot be confirmed. If the version we were installing is
     * the one now running the update landed; otherwise the session died and the user gets a calm
     * prompt to try again.
     */
    private fun restorePendingConfirmation() {
        val sessionId = preferences.pendingSessionId
        if (sessionId > 0 && sessionHeld(sessionId)) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.INSTALLING,
                    awaitingConfirmation = true,
                    message = preferences.lastInstallMessage
                        ?: InstallStatusMessages.message(InstallStatusKind.PENDING_CONFIRMATION),
                    failedReason = null,
                    installDetails = preferences.lastInstallDetails,
                )
            }
            return
        }
        val installed = preferences.lastInstallVersionCode
        preferences.clearPendingSession()
        preferences.clearAwaitingSessions()
        preferences.clearLastInstall()
        UpdateNotifications.clearInstallNotifications(context)
        if (installed > 0 && installed <= installedVersionCode) {
            _state.update {
                it.copy(
                    phase = UpdatePhase.UP_TO_DATE,
                    available = null,
                    downloadedApk = null,
                    awaitingConfirmation = false,
                    message = "Update installed. You are on the latest version.",
                    failedReason = null,
                    installDetails = null,
                )
            }
            return
        }
        _state.update {
            it.copy(
                phase = UpdatePhase.READY,
                awaitingConfirmation = false,
                message = "The update did not finish. Tap Install to try again.",
                failedReason = null,
                installDetails = null,
            )
        }
    }

    private fun reconcileInstalledVersion() {
        val history = preferences.history.toMutableList()
        val index = history.indexOfFirst { it.versionCode == installedVersionCode }
        if (index >= 0 && history[index].status != UpdateHistoryStatus.INSTALLED) {
            history[index] = history[index].copy(
                status = UpdateHistoryStatus.INSTALLED,
                timestampMillis = clock(),
            )
            preferences.history = history
        }
        val lastSeen = preferences.lastSeenInstalledVersionCode
        if (lastSeen == 0) {
            preferences.lastSeenInstalledVersionCode = installedVersionCode
        } else if (installedVersionCode > lastSeen) {
            val notes = history.firstOrNull { it.versionCode == installedVersionCode }?.notes.orEmpty()
            preferences.lastSeenInstalledVersionCode = installedVersionCode
            if (notes.isNotBlank()) {
                preferences.whatsNew = WhatsNew(installedVersionName, installedVersionCode, notes)
            }
        }
        _state.update {
            it.copy(
                history = preferences.history,
                whatsNew = preferences.whatsNew,
            )
        }
    }

    private fun recordHistory(update: AvailableUpdate, status: UpdateHistoryStatus) {
        val history = preferences.history.toMutableList()
        val index = history.indexOfFirst { it.versionCode == update.versionCode }
        val entry = UpdateHistoryEntry(
            versionName = update.versionName,
            versionCode = update.versionCode,
            notes = update.notes,
            timestampMillis = clock(),
            status = status,
        )
        if (index >= 0) history[index] = entry else history.add(0, entry)
        preferences.history = history.take(20)
        _state.update { it.copy(history = preferences.history) }
    }

    private fun cleanupInstalledDownloads() {
        val removed = UpdateFiles.cleanupInstalled(
            directory = updatesDirectory,
            installedVersionName = installedVersionName,
            installedVersionCode = installedVersionCode,
        )
        if (removed.isNotEmpty()) Log.i(TAG, "Removed ${removed.size} downloaded APK(s) for an installed version")
    }

    private fun updateFile(update: AvailableUpdate): File =
        File(updatesDirectory, "lokeachess-${update.versionName}.apk")

    private companion object {
        const val TAG = "UpdateRepository"

        fun isOnWifi(context: Context): Boolean {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = manager.activeNetwork ?: return false
            val capabilities = manager.getNetworkCapabilities(network) ?: return false
            return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }
    }
}
