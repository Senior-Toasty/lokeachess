package com.lokeachess.app

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Persists uncaught exception traces so they can be shared even when the app
 * process is killed. The original handler still runs, preserving platform crash
 * reporting and process termination semantics.
 */
class CrashLogger private constructor(
    private val appContext: Context,
) : Thread.UncaughtExceptionHandler {

    private val previousHandler = Thread.getDefaultUncaughtExceptionHandler()

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        runCatching { writeReport(thread, throwable) }
        previousHandler?.uncaughtException(thread, throwable)
    }

    private fun writeReport(thread: Thread, throwable: Throwable) {
        val directory = logDirectory(appContext).apply { mkdirs() }
        val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
        val report = File(directory, "crash-$timestamp.txt")
        val stackTrace = StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }.toString()

        report.writeText(
            buildString {
                appendLine("Lokeachess crash report")
                appendLine("Time: ${Date()}")
                appendLine("Thread: ${thread.name} (id=${thread.id})")
                appendLine("App: ${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME}")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
                appendLine()
                append(stackTrace)
            },
        )
        Log.e(LOG_TAG, "Crash report saved to ${report.absolutePath}", throwable)
    }

    companion object {
        private const val LOG_TAG = "LokeachessCrash"

        fun install(context: Context) {
            val current = Thread.getDefaultUncaughtExceptionHandler()
            if (current is CrashLogger) return
            Thread.setDefaultUncaughtExceptionHandler(CrashLogger(context.applicationContext))
        }

        fun logDirectory(context: Context): File =
            File(context.applicationContext.filesDir, "crash-logs")

        fun latestReport(context: Context): File? =
            logDirectory(context).listFiles()
                ?.filter { it.isFile }
                ?.maxByOrNull { it.lastModified() }

        fun shareLatest(context: Context): Boolean {
            val report = latestReport(context) ?: return false
            val uri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                report,
            )
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Lokeachess crash log")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(share, "Share crash log")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return true
        }
    }
}
