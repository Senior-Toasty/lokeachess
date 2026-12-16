package com.lokeachess.app.update

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.core.content.FileProvider
import com.lokeachess.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class UpdateRepository(
    private val context: Context,
    private val scope: CoroutineScope,
    private val client: ReleaseClient = GitHubReleaseClient(),
    private val downloader: UpdateDownloader = HttpUpdateDownloader(),
    private val preferences: UpdatePreferences = UpdatePreferences(context),
) {
    private val _state = MutableStateFlow(
        UpdateUiState(
            autoCheck = preferences.autoCheck,
            wifiOnly = preferences.wifiOnly,
            skippedVersionName = preferences.skippedVersionName,
            skippedVersionCode = preferences.skippedVersionCode.takeIf { it > 0 },
        ),
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) { cleanupInstalledDownloads() }
    }

    fun checkAutomatically() {
        if (!preferences.autoCheck) return
        val now = System.currentTimeMillis()
        if (now - preferences.lastCheckMillis < CHECK_INTERVAL_MILLIS) return
        check(manual = false)
    }

    fun check(manual: Boolean) {
        if (_state.value.isChecking || _state.value.isDownloading) return
        scope.launch {
            _state.update { it.copy(isChecking = true, message = null) }
            val result = client.latestRelease()
            preferences.lastCheckMillis = System.currentTimeMillis()
            result.onSuccess { release ->
                handleCheckResult(release, manual)
            }.onFailure { error ->
                Log.w(TAG, "Update check failed", error)
                _state.update {
                    it.copy(
                        isChecking = false,
                        message = if (manual) {
                            "Could not check for updates. ${error.message ?: "Try again later."}"
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    private fun handleCheckResult(release: GitHubRelease, manual: Boolean) {
        when (val decision = release.evaluateUpdate(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)) {
            is UpdateDecision.Available -> {
                val skipped = preferences.skippedVersionCode == decision.update.versionCode
                Log.i(
                    TAG,
                    "Update check: installed=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), " +
                        "latest=${decision.latest.name} (${decision.latest.code}), skipped=$skipped",
                )
                _state.update {
                    it.copy(
                        isChecking = false,
                        latestVersionName = decision.latest.name,
                        latestVersionCode = decision.latest.code,
                        available = if (skipped) null else decision.update,
                        showDialog = !skipped,
                        skippedVersionName = preferences.skippedVersionName,
                        skippedVersionCode = preferences.skippedVersionCode.takeIf { code -> code > 0 },
                        message = if (skipped) {
                            "Version ${decision.update.versionName} was skipped. " +
                                "Installed ${BuildConfig.VERSION_NAME}, latest ${decision.latest.name}."
                        } else {
                            null
                        },
                    )
                }
            }

            is UpdateDecision.UpToDate -> {
                Log.i(
                    TAG,
                    "Update check: installed=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), " +
                        "latest=${decision.latest.name} (${decision.latest.code}), up to date",
                )
                _state.update {
                    it.copy(
                        isChecking = false,
                        latestVersionName = decision.latest.name,
                        latestVersionCode = decision.latest.code,
                        available = null,
                        showDialog = false,
                        message = if (manual) {
                            "You are on the latest version " +
                                "(installed ${BuildConfig.VERSION_NAME}, latest ${decision.latest.name})."
                        } else {
                            null
                        },
                    )
                }
            }

            is UpdateDecision.MissingApk -> {
                Log.w(TAG, "Update check: release ${decision.latest.name} has no installable APK")
                _state.update {
                    it.copy(
                        isChecking = false,
                        latestVersionName = decision.latest.name,
                        latestVersionCode = decision.latest.code,
                        available = null,
                        showDialog = false,
                        message = if (manual) "The latest release has no installable APK." else null,
                    )
                }
            }

            is UpdateDecision.Ignored -> {
                Log.i(TAG, "Update check: release ${decision.latest.name} is a draft or prerelease")
                _state.update {
                    it.copy(
                        isChecking = false,
                        latestVersionName = decision.latest.name,
                        latestVersionCode = decision.latest.code,
                        available = null,
                        showDialog = false,
                        message = if (manual) "No stable release is available." else null,
                    )
                }
            }

            is UpdateDecision.InvalidVersion -> {
                Log.w(TAG, "Update check: release tag '${decision.rawTag}' is not a valid version")
                _state.update {
                    it.copy(
                        isChecking = false,
                        latestVersionName = null,
                        latestVersionCode = null,
                        available = null,
                        showDialog = false,
                        message = if (manual) {
                            "The latest release tag '${decision.rawTag}' is not a valid version. " +
                                "No update was offered."
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    fun download() {
        val update = _state.value.available ?: return
        if (_state.value.isDownloading) return
        if (_state.value.wifiOnly && !isOnWifi()) {
            _state.update { it.copy(message = "Connect to Wi-Fi, or turn off Wi-Fi-only downloads.") }
            return
        }
        val checksumAsset = update.checksumAsset
        if (checksumAsset == null) {
            _state.update { it.copy(message = "This release has no checksum file, so the update was not downloaded.") }
            return
        }
        scope.launch {
            _state.update { it.copy(isDownloading = true, downloadProgress = 0, message = null) }
            val destination = updateFile(update)
            val downloaded = downloader.download(update.apkAsset.downloadUrl, destination) { progress ->
                _state.update { it.copy(downloadProgress = progress) }
            }.getOrElse { error ->
                _state.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        message = "Download failed. ${error.message ?: "Check your connection and retry."}",
                    )
                }
                return@launch
            }
            val checksumText = downloader.readText(checksumAsset.downloadUrl).getOrElse { error ->
                downloaded.delete()
                _state.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        message = "Could not read the checksum. ${error.message ?: "Try again later."}",
                    )
                }
                return@launch
            }
            val expected = ReleaseAssets.parseChecksum(checksumText)
            val actual = withContext(Dispatchers.IO) { Checksums.sha256(downloaded) }
            if (expected == null || expected != actual) {
                downloaded.delete()
                _state.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgress = null,
                        downloadedApk = null,
                        message = "Checksum did not match. The download was deleted.",
                    )
                }
                return@launch
            }
            _state.update {
                it.copy(
                    isDownloading = false,
                    downloadProgress = 100,
                    downloadedApk = downloaded,
                    message = "Download verified. Tap Install update to continue.",
                )
            }
        }
    }

    fun installDownloaded() {
        val file = _state.value.downloadedApk
        if (file == null || !file.exists()) {
            _state.update { it.copy(message = "The update file is missing. Download it again.") }
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            _state.update {
                it.copy(
                    message = "Could not open the installer. Allow Lokeachess to install unknown apps in Android settings, then retry.",
                )
            }
        }
    }

    fun skipVersion() {
        val update = _state.value.available ?: return
        if (_state.value.isDownloading) return
        preferences.skippedVersionCode = update.versionCode
        preferences.skippedVersionName = update.versionName
        _state.value.downloadedApk?.takeIf { it.exists() }?.delete()
        _state.update {
            it.copy(
                showDialog = false,
                available = null,
                downloadedApk = null,
                downloadProgress = null,
                skippedVersionCode = update.versionCode,
                skippedVersionName = update.versionName,
                message = "Version ${update.versionName} was skipped. " +
                    "Installed ${BuildConfig.VERSION_NAME}, latest ${update.versionName}.",
            )
        }
        Log.i(TAG, "Skipped update ${update.versionName} (${update.versionCode})")
    }

    fun dismissDialog() {
        _state.update { it.copy(showDialog = false) }
    }

    fun setAutoCheck(enabled: Boolean) {
        preferences.autoCheck = enabled
        _state.update { it.copy(autoCheck = enabled) }
    }

    fun setWifiOnly(enabled: Boolean) {
        preferences.wifiOnly = enabled
        _state.update { it.copy(wifiOnly = enabled) }
    }

    private fun cleanupInstalledDownloads() {
        val removed = UpdateFiles.cleanupInstalled(
            directory = UpdateFiles.directory(context),
            installedVersionName = BuildConfig.VERSION_NAME,
            installedVersionCode = BuildConfig.VERSION_CODE,
        )
        if (removed.isNotEmpty()) {
            Log.i(TAG, "Removed ${removed.size} downloaded APK(s) for an installed version")
        }
    }

    private fun updateFile(update: AvailableUpdate): File =
        File(UpdateFiles.directory(context), "lokeachess-${update.versionName}.apk")

    private fun isOnWifi(): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private companion object {
        const val TAG = "UpdateRepository"
        const val CHECK_INTERVAL_MILLIS = 12L * 60L * 60L * 1000L
    }
}
