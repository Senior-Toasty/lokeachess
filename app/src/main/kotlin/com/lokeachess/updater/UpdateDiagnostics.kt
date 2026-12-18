package com.lokeachess.updater

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.lokeachess.app.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Everything the diagnostics export shows about the update pipeline, without Android types. */
data class UpdateDiagnosticsSnapshot(
    val installedVersion: String,
    val latestVersion: String,
    val phase: String,
    val readyFile: String,
    val readyChecksum: String,
    val lastStatus: String,
    val lastMessage: String,
    val pendingSession: String,
    val awaitingSessions: String,
    val canRequestInstalls: Boolean,
    val notificationsEnabled: Boolean,
    val steps: List<String>,
) {
    fun render(): String = buildString {
        appendLine("Lokeachess update diagnostics")
        appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        appendLine("App: ${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Installed version: $installedVersion")
        appendLine("Latest found: $latestVersion")
        appendLine("Phase: $phase")
        appendLine("Downloaded file: $readyFile")
        appendLine("Release checksum: $readyChecksum")
        appendLine("Last install status: $lastStatus")
        appendLine("Last install message: $lastMessage")
        appendLine("Install session: $pendingSession")
        appendLine("Sessions waiting for confirmation: $awaitingSessions")
        appendLine("Can request installs: $canRequestInstalls")
        appendLine("Update notifications enabled: $notificationsEnabled")
        appendLine()
        appendLine("Steps (oldest first):")
        if (steps.isEmpty()) appendLine("  none recorded") else steps.forEach { appendLine("  $it") }
    }
}

/**
 * Persists a short trail of install steps and renders the state of the update pipeline. The trail
 * survives the process death a self-update causes, so a failed install can be explained from the
 * Share export instead of needing adb.
 */
object UpdateDiagnostics {
    private const val MAX_STEPS = 40

    fun record(context: Context, step: String) {
        val preferences = UpdatePreferences(context)
        val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        preferences.diagnosticsTrail = (preferences.diagnosticsTrail + "$stamp $step").takeLast(MAX_STEPS)
    }

    fun snapshot(
        context: Context,
        phase: String = "",
        preferences: UpdatePreferences = UpdatePreferences(context),
    ): UpdateDiagnosticsSnapshot {
        val readyPath = preferences.readyPath
        val file = readyPath?.let(::File)
        val sessionId = preferences.pendingSessionId
        val sessionState = when {
            sessionId <= 0 -> "none"
            else -> {
                val info = runCatching {
                    context.packageManager.packageInstaller.getSessionInfo(sessionId)
                }.getOrNull()
                if (info == null) {
                    "id=$sessionId gone"
                } else {
                    "id=$sessionId active=${info.isActive} progress=${info.progress}"
                }
            }
        }
        return UpdateDiagnosticsSnapshot(
            installedVersion = runCatching {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                "${info.versionName} (${PackageInfoCompat.getLongVersionCode(info)})"
            }.getOrDefault("unknown"),
            latestVersion = preferences.readyUpdate
                ?.let { "${it.versionName} (${it.versionCode})" }
                ?: "none",
            phase = phase.ifBlank { "unknown" },
            readyFile = if (file != null && file.exists()) {
                "${file.name} · ${file.length()} bytes"
            } else {
                "none"
            },
            readyChecksum = preferences.readyChecksum?.take(16)?.plus("…") ?: "none",
            lastStatus = InstallStatusMessages.statusName(preferences.lastInstallStatus) +
                " (${preferences.lastInstallStatus})",
            lastMessage = preferences.lastInstallMessage ?: "none",
            pendingSession = sessionState,
            awaitingSessions = preferences.awaitingSessionIds.sorted().joinToString().ifBlank { "none" },
            canRequestInstalls = UpdateInstaller.canRequestInstalls(context),
            notificationsEnabled = UpdateNotifications.notificationsEnabled(context),
            steps = preferences.diagnosticsTrail,
        )
    }

    /**
     * Writes the report so it can be shared as a file. The latest crash report is appended when
     * one exists, so the Share export still carries everything it used to.
     */
    fun writeReport(context: Context, phase: String = ""): File {
        val directory = File(context.filesDir, "crash-logs").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val report = File(directory, "diagnostics-$stamp.txt")
        val crash = latestCrashReport(context)
        report.writeText(
            buildString {
                append(snapshot(context, phase).render())
                if (crash != null) {
                    appendLine()
                    appendLine("--- Latest crash report (${crash.name}) ---")
                    append(crash.readText())
                }
            },
        )
        return report
    }

    private fun latestCrashReport(context: Context): File? =
        File(context.filesDir, "crash-logs").listFiles()
            ?.filter { it.isFile && it.name.startsWith("crash-") }
            ?.maxByOrNull { it.lastModified() }

    fun share(context: Context, phase: String = ""): Boolean = runCatching {
        val report = writeReport(context, phase)
        val uri = FileProvider.getUriForFile(
            context,
            UpdaterConfig.forApplication(context.packageName).fileProviderAuthority,
            report,
        )
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Lokeachess update diagnostics")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(share, "Share diagnostics")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
}
