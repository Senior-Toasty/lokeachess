package com.lokeachess.updater

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.lokeachess.app.AppVisibility
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

sealed interface InstallOutcome {
    data object Started : InstallOutcome
    data object NeedsPermission : InstallOutcome

    /** Android still holds this app's session and waits for the user to confirm it. */
    data object AwaitingConfirmation : InstallOutcome

    /** The app is not visible, so no session was created. The user installs it from the card. */
    data object Backgrounded : InstallOutcome
    data class Failed(val message: String) : InstallOutcome
}

/** What happened when the app tried to reopen Android's confirmation screen. */
enum class ConfirmationResume {
    /** The confirmation screen was opened. */
    OPENED,

    /** The session is alive but there is no confirmation screen to open; keep it pending. */
    STILL_PENDING,

    /** Nothing is waiting for the user. */
    GONE,
}

data class InstallResult(
    val state: Int,
    val versionCode: Int,
    val message: String?,
    val details: String? = null,
)

/**
 * PackageInstaller flow adapted from Orion Store's SessionInstall and AutoUpdate
 * (https://github.com/RookieEnough/Orion-Store, GPL-3.0, Copyright (C) 2024-2026 RookieZ).
 * Android 12+ can request a session with no user action; Android may still ask, so the
 * receiver handles the confirmation intent too. Older releases use the system installer.
 *
 * A confirmation request never abandons the session: abandoning a committed session makes
 * PackageInstaller report `INSTALL_FAILED_ABORTED: Session was abandoned`. The confirmation
 * is opened directly when Lokeachess is visible, otherwise a notification carries it.
 */
object UpdateInstaller {
    const val STATE_SUCCESS = 1
    const val STATE_FAILURE = 2
    const val STATE_PENDING_USER_ACTION = 3
    const val STATE_CANCELLED = 4
    const val ACTION_INSTALL_RESULT = "com.lokeachess.updater.INSTALL_RESULT"

    private const val TAG = "UpdateInstaller"
    private const val EXTRA_VERSION_CODE = "version_code"

    private val _results = MutableStateFlow<InstallResult?>(null)
    val results: StateFlow<InstallResult?> = _results

    fun install(
        context: Context,
        file: File,
        update: AvailableUpdate,
        isAppVisible: () -> Boolean = AppVisibility::isAppVisible,
    ): InstallOutcome {
        if (!isAppVisible()) {
            Log.i(TAG, "Install not started: app is not visible")
            return InstallOutcome.Backgrounded
        }
        if (Build.VERSION.SDK_INT < 31) return openSystemInstaller(context, file)
        if (!canRequestInstalls(context)) return InstallOutcome.NeedsPermission
        return runCatching {
            val packageInstaller = context.packageManager.packageInstaller
            val preferences = UpdatePreferences(context)
            if (resumePendingConfirmation(context, isAppVisible) == ConfirmationResume.OPENED) {
                Log.i(TAG, "Resumed the pending confirmation instead of creating a new session")
                return@runCatching InstallOutcome.Started
            }
            if (livePendingSession(packageInstaller, preferences) != null) {
                Log.i(TAG, "Session ${preferences.pendingSessionId} is still pending; keeping it")
                return@runCatching InstallOutcome.AwaitingConfirmation
            }
            cleanupStaleSessions(
                context,
                packageInstaller,
                preferences,
                keepSessionIds = pendingSessionIds(preferences),
            )
            val problem = verifyFileBeforeCommit(context, file, update)
            if (problem != null) {
                Log.w(TAG, "Install refused before a session was created: $problem")
                UpdateDiagnostics.record(context, "install refused: $problem")
                return@runCatching InstallOutcome.Failed(problem)
            }
            commitSession(context, packageInstaller, preferences, file, update)
        }.getOrElse { error ->
            Log.w(TAG, "Install session could not be created", error)
            InstallOutcome.Failed(error.message ?: "Android could not start the update session.")
        }
    }

    /**
     * Another attempt the user asked for. A session Android still holds is resumed and never
     * abandoned: abandoning a committed session destroys it, and the install then fails with
     * `INSTALL_FAILED_ABORTED: Session was abandoned` or
     * `INSTALL_FAILED_INTERNAL_ERROR: Session destroyed`.
     */
    fun restartInstall(
        context: Context,
        file: File,
        update: AvailableUpdate,
        isAppVisible: () -> Boolean = AppVisibility::isAppVisible,
    ): InstallOutcome {
        if (!isAppVisible()) {
            Log.i(TAG, "Restart not started: app is not visible")
            return InstallOutcome.Backgrounded
        }
        if (Build.VERSION.SDK_INT < 31) return openSystemInstaller(context, file)
        if (!canRequestInstalls(context)) return InstallOutcome.NeedsPermission
        return runCatching {
            val packageInstaller = context.packageManager.packageInstaller
            val preferences = UpdatePreferences(context)
            val previous = preferences.pendingSessionId
            val previousInfo = if (previous > 0) {
                runCatching { packageInstaller.getSessionInfo(previous) }.getOrNull()
            } else {
                null
            }
            if (previousInfo != null) {
                Log.i(TAG, "Session $previous is still held by Android; resuming instead of abandoning")
                UpdateDiagnostics.record(
                    context,
                    "retry kept live session $previous (active=${previousInfo.isActive})",
                )
                if (resumePendingConfirmation(context, isAppVisible) == ConfirmationResume.OPENED) {
                    return@runCatching InstallOutcome.Started
                }
                return@runCatching InstallOutcome.AwaitingConfirmation
            }
            if (previous > 0) {
                preferences.supersededSessionId = previous
                preferences.clearPendingSession()
                preferences.removeAwaitingSession(previous)
                Log.i(TAG, "Session $previous is finished; starting a new one")
                UpdateDiagnostics.record(context, "retry replaced finished session $previous")
            }
            cleanupStaleSessions(context, packageInstaller, preferences, keepSessionIds = emptySet())
            val problem = verifyFileBeforeCommit(context, file, update)
            if (problem != null) {
                Log.w(TAG, "Retry refused before a session was created: $problem")
                UpdateDiagnostics.record(context, "retry refused: $problem")
                return@runCatching InstallOutcome.Failed(problem)
            }
            commitSession(context, packageInstaller, preferences, file, update)
        }.getOrElse { error ->
            Log.w(TAG, "Install session could not be created", error)
            InstallOutcome.Failed(error.message ?: "Android could not start the update session.")
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun commitSession(
        context: Context,
        packageInstaller: PackageInstaller,
        preferences: UpdatePreferences,
        file: File,
        update: AvailableUpdate,
    ): InstallOutcome {
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = packageInstaller.createSession(params)
        preferences.pendingSessionId = sessionId
        UpdateDiagnostics.record(context, "created session $sessionId for ${update.versionName}")
        var committed = false
        return try {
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
                // Android owns the session from here; abandoning it would destroy a live install.
                committed = true
            }
            Log.i(TAG, "Committed install session $sessionId for ${update.versionName}")
            UpdateDiagnostics.record(context, "committed session $sessionId")
            InstallOutcome.Started
        } catch (error: Exception) {
            Log.w(TAG, "Install session $sessionId failed to commit", error)
            UpdateDiagnostics.record(context, "commit failed for session $sessionId: ${error.message}")
            if (!committed) {
                runCatching { packageInstaller.abandonSession(sessionId) }
                preferences.clearPendingSession()
            }
            InstallOutcome.Failed(error.message ?: "Android could not start the update session.")
        }
    }

    /**
     * Checks the file again right before a session is created. [UpdateRepository] already ran the
     * full verification; this catches a file that changed or was truncated since then.
     */
    private fun verifyFileBeforeCommit(context: Context, file: File, update: AvailableUpdate): String? =
        InstallFileCheck.problem(
            file = file,
            expectedSize = update.apkAsset.sizeBytes,
            expectedSha256 = UpdatePreferences(context).readyChecksum,
        )

    private fun pendingSessionIds(preferences: UpdatePreferences): Set<Int> =
        if (preferences.pendingSessionId > 0) setOf(preferences.pendingSessionId) else emptySet()

    /** The session Android still holds for this app, or null when there is nothing to resume. */
    private fun livePendingSession(
        packageInstaller: PackageInstaller,
        preferences: UpdatePreferences,
    ): PackageInstaller.SessionInfo? {
        val sessionId = preferences.pendingSessionId
        if (sessionId <= 0) return null
        val info = runCatching { packageInstaller.getSessionInfo(sessionId) }.getOrNull()
        if (info != null) return info
        preferences.clearPendingSession()
        return null
    }

    fun canRequestInstalls(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun openInstallSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    fun onResult(
        context: Context,
        intent: Intent,
        isAppVisible: () -> Boolean = AppVisibility::isAppVisible,
    ) {
        val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val rawMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val versionCode = intent.getIntExtra(EXTRA_VERSION_CODE, 0)
        Log.i(
            TAG,
            "Install result status=${InstallStatusMessages.statusName(status)} ($status) " +
                "session=$sessionId visible=${isAppVisible()} message=$rawMessage",
        )
        val preferences = UpdatePreferences(context)
        if (sessionId > 0) preferences.removeAwaitingSession(sessionId)
        UpdateDiagnostics.record(
            context,
            "result ${InstallStatusMessages.statusName(status)} ($status) for session $sessionId" +
                (rawMessage?.let { ": $it" } ?: ""),
        )
        if (sessionId > 0 && sessionId == preferences.supersededSessionId) {
            preferences.supersededSessionId = 0
            Log.i(TAG, "Ignored result for superseded session $sessionId")
            return
        }
        if (sessionId > 0 && preferences.pendingSessionId > 0 && sessionId != preferences.pendingSessionId) {
            Log.i(TAG, "Ignored result for stale session $sessionId")
            return
        }
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> {
                preferences.clearPendingSession()
                UpdateNotifications.clearInstallNotifications(context)
                publish(
                    context,
                    STATE_SUCCESS,
                    versionCode,
                    InstallStatusMessages.message(InstallStatusKind.SUCCESS),
                    null,
                )
            }

            PackageInstaller.STATUS_PENDING_USER_ACTION -> handlePendingUserAction(
                context = context,
                intent = intent,
                sessionId = sessionId,
                versionCode = versionCode,
                isAppVisible = isAppVisible,
            )

            else -> {
                preferences.clearPendingSession()
                UpdateNotifications.clearInstallNotifications(context)
                val report = InstallStatusMessages.report(status, rawMessage)
                publish(
                    context,
                    if (report.isCancellation) STATE_CANCELLED else STATE_FAILURE,
                    versionCode,
                    report.message,
                    report.details,
                )
            }
        }
    }

    /** True while Android still holds the install session, i.e. it can still be confirmed. */
    fun sessionExists(context: Context, sessionId: Int): Boolean {
        if (sessionId <= 0) return false
        return runCatching { context.packageManager.packageInstaller.getSessionInfo(sessionId) != null }
            .getOrDefault(false)
    }

    /**
     * Reopens the confirmation screen for the session kept in preferences. A session that is still
     * alive is never abandoned here; the user asks for a new attempt through [restartInstall].
     */
    fun resumePendingConfirmation(
        context: Context,
        isAppVisible: () -> Boolean = AppVisibility::isAppVisible,
    ): ConfirmationResume {
        val preferences = UpdatePreferences(context)
        val sessionId = preferences.pendingSessionId
        if (sessionId <= 0) return ConfirmationResume.GONE
        val sessionExists = runCatching {
            context.packageManager.packageInstaller.getSessionInfo(sessionId) != null
        }.getOrDefault(false)
        if (!sessionExists) {
            Log.i(TAG, "Pending session $sessionId no longer exists")
            preferences.clearPendingSession()
            UpdateNotifications.clearInstallNotifications(context)
            return ConfirmationResume.GONE
        }
        val confirmIntent = preferences.pendingConfirmUri
            ?.let { uri -> runCatching { Intent.parseUri(uri, Intent.URI_INTENT_SCHEME) }.getOrNull() }
        if (confirmIntent == null || !isAppVisible()) return ConfirmationResume.STILL_PENDING
        val shown = startConfirmation(context, confirmIntent)
        Log.i(TAG, "Resumed confirmation for session $sessionId: shown=$shown")
        return if (shown) ConfirmationResume.OPENED else ConfirmationResume.STILL_PENDING
    }

    private fun handlePendingUserAction(
        context: Context,
        intent: Intent,
        sessionId: Int,
        versionCode: Int,
        isAppVisible: () -> Boolean,
    ) {
        val preferences = UpdatePreferences(context)
        val confirmIntent = extractConfirmIntent(intent)
        if (sessionId > 0) {
            preferences.pendingSessionId = sessionId
            preferences.addAwaitingSession(sessionId)
        }
        preferences.pendingConfirmUri = confirmIntent
            ?.let { runCatching { it.toUri(Intent.URI_INTENT_SCHEME) }.getOrNull() }

        val message = InstallStatusMessages.message(InstallStatusKind.PENDING_CONFIRMATION)
        if (confirmIntent != null && isAppVisible() && startConfirmation(context, confirmIntent)) {
            Log.i(TAG, "Opened confirmation for session $sessionId in the foreground")
            publish(context, STATE_PENDING_USER_ACTION, versionCode, message, null)
            return
        }
        val notified = UpdateNotifications.notifyConfirmInstall(context, confirmIntent)
        Log.i(
            TAG,
            "Session $sessionId stays pending (visible=${isAppVisible()}, " +
                "intent=${confirmIntent != null}, notified=$notified)",
        )
        publish(
            context,
            STATE_PENDING_USER_ACTION,
            versionCode,
            message,
            InstallStatusMessages.details(
                PackageInstaller.STATUS_PENDING_USER_ACTION,
                if (notified) "waiting for your confirmation" else "open Lokeachess and tap Install update",
            ),
        )
    }

    private fun startConfirmation(context: Context, confirmIntent: Intent): Boolean =
        runCatching {
            context.startActivity(confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess

    /** PackageInstaller puts the confirmation screen under Intent.EXTRA_INTENT. */
    private fun extractConfirmIntent(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }

    /**
     * Abandons only this app's own sessions that Android no longer holds: not the session we keep,
     * not one waiting for the user, and not one that is active. Anything else would destroy a
     * live install.
     */
    private fun cleanupStaleSessions(
        context: Context,
        packageInstaller: PackageInstaller,
        preferences: UpdatePreferences,
        keepSessionIds: Set<Int>,
    ) {
        val sessions = runCatching { packageInstaller.mySessions }.getOrElse { error ->
            Log.w(TAG, "Could not list install sessions", error)
            return
        }
        val awaiting = preferences.awaitingSessionIds
        val snapshots = sessions.map { info ->
            InstallSessionSnapshot(
                sessionId = info.sessionId,
                isActive = info.isActive,
                awaitingConfirmation = info.sessionId in awaiting,
            )
        }
        InstallSessionHygiene.staleSessions(snapshots, keepSessionIds).forEach { sessionId ->
            Log.i(TAG, "Abandoned leftover install session $sessionId")
            UpdateDiagnostics.record(context, "abandoned leftover session $sessionId")
            runCatching { packageInstaller.abandonSession(sessionId) }
        }
    }

    private fun publish(
        context: Context,
        state: Int,
        versionCode: Int,
        message: String?,
        details: String?,
    ) {
        UpdatePreferences(context).apply {
            lastInstallStatus = state
            lastInstallVersionCode = versionCode
            lastInstallMessage = message
            lastInstallDetails = details
        }
        _results.value = InstallResult(state, versionCode, message, details)
    }

    /** Opens the downloaded APK in Android's own installer; used when a session cannot finish. */
    fun openWithSystemInstaller(context: Context, file: File): InstallOutcome =
        openSystemInstaller(context, file)

    private fun openSystemInstaller(context: Context, file: File): InstallOutcome = runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            UpdaterConfig.forApplication(context.packageName).fileProviderAuthority,
            file,
        )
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
}
