package com.lokeachess.updater

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

enum class DownloadStatus { RUNNING, COMPLETED, FAILED }

data class DownloadSnapshot(
    val versionName: String,
    val versionCode: Int,
    val progress: Int?,
    val bytes: Long = 0L,
    val totalBytes: Long? = null,
    val status: DownloadStatus = DownloadStatus.RUNNING,
    val error: String? = null,
)

object UpdateDownloads {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow<DownloadSnapshot?>(null)
    val state: kotlinx.coroutines.flow.StateFlow<DownloadSnapshot?> = _state

    fun publish(snapshot: DownloadSnapshot?) {
        _state.value = snapshot
    }

    fun reset() {
        _state.value = null
    }
}

data class DownloadRequest(
    val update: AvailableUpdate,
    val destination: File,
) {
    fun toIntent(context: Context): Intent = Intent(context, UpdateDownloadService::class.java).apply {
        putExtra(EXTRA_VERSION_NAME, update.versionName)
        putExtra(EXTRA_VERSION_CODE, update.versionCode)
        putExtra(EXTRA_NOTES, update.notes)
        putExtra(EXTRA_RELEASE_URL, update.releaseUrl)
        putExtra(EXTRA_APK_NAME, update.apkAsset.name)
        putExtra(EXTRA_APK_URL, update.apkAsset.downloadUrl)
        update.apkAsset.sizeBytes?.let { putExtra(EXTRA_APK_SIZE, it) }
        update.checksumAsset?.let { checksum ->
            putExtra(EXTRA_CHECKSUM_NAME, checksum.name)
            putExtra(EXTRA_CHECKSUM_URL, checksum.downloadUrl)
            checksum.sizeBytes?.let { putExtra(EXTRA_CHECKSUM_SIZE, it) }
        }
        putExtra(EXTRA_DESTINATION, destination.absolutePath)
    }

    companion object {
        fun fromIntent(intent: Intent): DownloadRequest? {
            val versionName = intent.getStringExtra(EXTRA_VERSION_NAME) ?: return null
            val versionCode = intent.getIntExtra(EXTRA_VERSION_CODE, 0).takeIf { it > 0 } ?: return null
            val apkName = intent.getStringExtra(EXTRA_APK_NAME) ?: return null
            val apkUrl = intent.getStringExtra(EXTRA_APK_URL) ?: return null
            val destination = intent.getStringExtra(EXTRA_DESTINATION) ?: return null
            val checksum = intent.getStringExtra(EXTRA_CHECKSUM_URL)?.let { url ->
                UpdateAsset(
                    name = intent.getStringExtra(EXTRA_CHECKSUM_NAME) ?: "checksum",
                    downloadUrl = url,
                    sizeBytes = intent.getLongExtra(EXTRA_CHECKSUM_SIZE, -1L).takeIf { it >= 0L },
                )
            }
            return DownloadRequest(
                update = AvailableUpdate(
                    versionName = versionName,
                    versionCode = versionCode,
                    notes = intent.getStringExtra(EXTRA_NOTES).orEmpty(),
                    releaseUrl = intent.getStringExtra(EXTRA_RELEASE_URL).orEmpty(),
                    apkAsset = UpdateAsset(
                        name = apkName,
                        downloadUrl = apkUrl,
                        sizeBytes = intent.getLongExtra(EXTRA_APK_SIZE, -1L).takeIf { it >= 0L },
                    ),
                    checksumAsset = checksum,
                ),
                destination = File(destination),
            )
        }

        fun pending(context: Context): DownloadRequest? {
            val preferences = UpdatePreferences(context)
            val update = preferences.pendingUpdate ?: return null
            val path = preferences.pendingPath ?: return null
            return DownloadRequest(update, File(path))
        }

        private const val EXTRA_VERSION_NAME = "version_name"
        private const val EXTRA_VERSION_CODE = "version_code"
        private const val EXTRA_NOTES = "notes"
        private const val EXTRA_RELEASE_URL = "release_url"
        private const val EXTRA_APK_NAME = "apk_name"
        private const val EXTRA_APK_URL = "apk_url"
        private const val EXTRA_APK_SIZE = "apk_size"
        private const val EXTRA_CHECKSUM_NAME = "checksum_name"
        private const val EXTRA_CHECKSUM_URL = "checksum_url"
        private const val EXTRA_CHECKSUM_SIZE = "checksum_size"
        private const val EXTRA_DESTINATION = "destination"
    }
}

/**
 * Foreground downloader adapted from Orion Store's DownloadService
 * (https://github.com/RookieEnough/Orion-Store, GPL-3.0, Copyright (C) 2024-2026 RookieZ).
 * See NOTICE for the full attribution.
 */
class UpdateDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?) = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val request = intent?.let(DownloadRequest::fromIntent) ?: DownloadRequest.pending(this)
        if (request == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        UpdateNotifications.ensureChannels(this)
        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                UpdateNotifications.ID_DOWNLOAD,
                UpdateNotifications.downloadNotification(this, request.update.versionName, null),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        }.isSuccess
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (job?.isActive == true) return START_NOT_STICKY
        job = scope.launch {
            UpdateDownloads.publish(
                DownloadSnapshot(
                    versionName = request.update.versionName,
                    versionCode = request.update.versionCode,
                    progress = null,
                    totalBytes = request.update.apkAsset.sizeBytes,
                ),
            )
            var lastNotified = 0
            val result = HttpUpdateDownloader().download(
                url = request.update.apkAsset.downloadUrl,
                destination = request.destination,
                expectedSizeBytes = request.update.apkAsset.sizeBytes,
                onProgress = { progress ->
                    if (progress >= 100 || progress - lastNotified >= 5) {
                        lastNotified = progress
                        val total = request.update.apkAsset.sizeBytes
                        UpdateDownloads.publish(
                            DownloadSnapshot(
                                versionName = request.update.versionName,
                                versionCode = request.update.versionCode,
                                progress = progress,
                                bytes = total?.let { (it * progress / 100L).coerceAtMost(it) } ?: 0L,
                                totalBytes = total,
                            ),
                        )
                        runCatching {
                            NotificationManagerCompat.from(this@UpdateDownloadService).notify(
                                UpdateNotifications.ID_DOWNLOAD,
                                UpdateNotifications.downloadNotification(
                                    this@UpdateDownloadService,
                                    request.update.versionName,
                                    progress,
                                ),
                            )
                        }
                    }
                },
            )
            result.onSuccess { file ->
                UpdateDownloads.publish(
                    DownloadSnapshot(
                        versionName = request.update.versionName,
                        versionCode = request.update.versionCode,
                        progress = 100,
                        bytes = file.length(),
                        totalBytes = file.length(),
                        status = DownloadStatus.COMPLETED,
                    ),
                )
            }.onFailure { error ->
                UpdateDownloads.publish(
                    DownloadSnapshot(
                        versionName = request.update.versionName,
                        versionCode = request.update.versionCode,
                        progress = null,
                        status = DownloadStatus.FAILED,
                        error = error.message ?: "Download failed",
                    ),
                )
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context, request: DownloadRequest) {
            ContextCompat.startForegroundService(context, request.toIntent(context))
        }
    }
}
