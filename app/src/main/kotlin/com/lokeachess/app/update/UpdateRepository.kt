package com.lokeachess.app.update

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
        ),
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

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
                val update = release.toAvailableUpdate(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
                if (update == null) {
                    _state.update {
                        it.copy(
                            isChecking = false,
                            available = null,
                            showDialog = false,
                            message = if (manual) "You are on the latest version." else null,
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            isChecking = false,
                            available = update,
                            showDialog = true,
                            message = null,
                        )
                    }
                }
            }.onFailure { error ->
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

    private fun updateFile(update: AvailableUpdate): File =
        File(context.filesDir, "updates/lokeachess-${update.versionName}.apk")

    private fun isOnWifi(): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private companion object {
        const val CHECK_INTERVAL_MILLIS = 12L * 60L * 60L * 1000L
    }
}
