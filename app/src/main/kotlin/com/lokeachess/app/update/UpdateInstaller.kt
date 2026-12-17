package com.lokeachess.app.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

sealed interface InstallOutcome {
    data object Started : InstallOutcome
    data object NeedsPermission : InstallOutcome
    data class Failed(val message: String) : InstallOutcome
}

data class InstallResult(
    val state: Int,
    val versionCode: Int,
    val message: String?,
)

/**
 * PackageInstaller flow adapted from Orion Store's SessionInstall and AutoUpdate
 * (https://github.com/RookieEnough/Orion-Store, GPL-3.0, Copyright (C) 2024-2026 RookieZ).
 * Android 12+ can request a session with no user action; Android may still ask, so the
 * receiver handles the confirmation intent too. Older releases use the system installer.
 */
object UpdateInstaller {
    const val STATE_SUCCESS = 1
    const val STATE_FAILURE = 2
    const val STATE_PENDING_USER_ACTION = 3
    const val ACTION_INSTALL_RESULT = "com.lokeachess.app.update.INSTALL_RESULT"

    private val _results = MutableStateFlow<InstallResult?>(null)
    val results: StateFlow<InstallResult?> = _results

    fun install(context: Context, file: File, update: AvailableUpdate): InstallOutcome {
        if (Build.VERSION.SDK_INT < 31) return openSystemInstaller(context, file)
        if (!canRequestInstalls(context)) return InstallOutcome.NeedsPermission
        return runCatching {
            val packageInstaller = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(file.length())
                setInstallReason(PackageManager.INSTALL_REASON_USER)
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val sessionId = packageInstaller.createSession(params)
            try {
                packageInstaller.openSession(sessionId).use { session ->
                    session.openWrite("base.apk", 0, file.length()).use { output ->
                        file.inputStream().use { input -> input.copyTo(output) }
                        session.fsync(output)
                    }
                    val resultIntent = Intent(context, UpdateInstallReceiver::class.java).apply {
                        action = ACTION_INSTALL_RESULT
                        putExtra(EXTRA_VERSION_CODE, update.versionCode)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    val pendingIntent = PendingIntent.getBroadcast(context, sessionId, resultIntent, flags)
                    session.commit(pendingIntent.intentSender)
                }
                InstallOutcome.Started
            } catch (error: Exception) {
                runCatching { packageInstaller.abandonSession(sessionId) }
                InstallOutcome.Failed(error.message ?: "Android could not start the update session.")
            }
        }.getOrElse { error ->
            InstallOutcome.Failed(error.message ?: "Android could not start the update session.")
        }
    }

    fun canRequestInstalls(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun openInstallSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun onResult(context: Context, intent: Intent) {
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val versionCode = intent.getIntExtra(EXTRA_VERSION_CODE, 0)
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> publish(context, STATE_SUCCESS, versionCode, message)
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val next = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra("android.content.pm.extra.INTENT", Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra("android.content.pm.extra.INTENT")
                }
                if (next != null) {
                    next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val opened = runCatching { context.startActivity(next) }.isSuccess
                    if (opened) {
                        publish(context, STATE_PENDING_USER_ACTION, versionCode, "Android asked you to confirm the install.")
                        return
                    }
                }
                runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
                publish(
                    context,
                    STATE_PENDING_USER_ACTION,
                    versionCode,
                    "Android asked you to confirm the install. Open Lokeachess and tap Install update again.",
                )
            }
            else -> publish(
                context,
                STATE_FAILURE,
                versionCode,
                message?.takeIf { it.isNotBlank() } ?: "Android rejected the update.",
            )
        }
    }

    private fun publish(context: Context, state: Int, versionCode: Int, message: String?) {
        UpdatePreferences(context).apply {
            lastInstallStatus = state
            lastInstallVersionCode = versionCode
            lastInstallMessage = message
        }
        _results.value = InstallResult(state, versionCode, message)
    }

    private fun openSystemInstaller(context: Context, file: File): InstallOutcome = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        InstallOutcome.Started
    }.getOrElse { error ->
        InstallOutcome.Failed(error.message ?: "Could not open the system installer.")
    }

    private const val EXTRA_VERSION_CODE = "version_code"
}
