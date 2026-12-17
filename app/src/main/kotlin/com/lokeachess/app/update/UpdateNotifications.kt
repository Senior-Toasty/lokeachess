package com.lokeachess.app.update

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.lokeachess.app.MainActivity

object UpdateNotifications {
    const val CHANNEL_UPDATES = "lokeachess_updates"
    const val CHANNEL_DOWNLOAD = "lokeachess_update_download"
    const val ID_UPDATE_READY = 7401
    const val ID_DOWNLOAD = 7402
    const val ID_UPDATE_CONFIRM = 7403

    fun ensureChannels(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_UPDATES, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName("App updates")
                .setDescription("Lokeachess update availability")
                .build(),
        )
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_DOWNLOAD, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName("Update downloads")
                .setDescription("Progress while downloading a Lokeachess update")
                .setShowBadge(false)
                .build(),
        )
    }

    fun notificationsEnabled(context: Context): Boolean =
        runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    fun notifyUpdateReady(context: Context, update: AvailableUpdate): Boolean {
        if (!notificationsEnabled(context)) return false
        ensureChannels(context)
        return runCatching {
            NotificationManagerCompat.from(context).notify(
                ID_UPDATE_READY,
                NotificationCompat.Builder(context, CHANNEL_UPDATES)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Lokeachess ${update.versionName} is available")
                    .setContentText("Tap to review and install the verified update.")
                    .setStyle(
                        NotificationCompat.BigTextStyle().bigText(
                            update.notes.ifBlank { "Tap to review and install the verified update." },
                        ),
                    )
                    .setContentIntent(openApp(context))
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .build(),
            )
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun notifyInstallReady(context: Context, update: AvailableUpdate): Boolean {
        if (!notificationsEnabled(context)) return false
        ensureChannels(context)
        return runCatching {
            NotificationManagerCompat.from(context).notify(
                ID_UPDATE_READY,
                NotificationCompat.Builder(context, CHANNEL_UPDATES)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Update ready, tap to install")
                    .setContentText("Lokeachess ${update.versionName} is downloaded and verified.")
                    .setContentIntent(openApp(context))
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .build(),
            )
            true
        }.getOrDefault(false)
    }

    /**
     * Carries the package installer's own confirmation intent, so tapping the notification opens
     * the system confirmation screen instead of starting an activity from the background.
     */
    @SuppressLint("MissingPermission")
    fun notifyConfirmInstall(context: Context, confirmIntent: Intent?): Boolean {
        if (!notificationsEnabled(context)) return false
        ensureChannels(context)
        return runCatching {
            NotificationManagerCompat.from(context).notify(
                ID_UPDATE_CONFIRM,
                NotificationCompat.Builder(context, CHANNEL_UPDATES)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Tap to confirm the update")
                    .setContentText("Android needs your confirmation to finish installing Lokeachess.")
                    .setContentIntent(confirmIntent?.let { confirmation(context, it) } ?: openApp(context))
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .build(),
            )
            true
        }.getOrDefault(false)
    }

    fun clearInstallNotifications(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        runCatching { manager.cancel(ID_UPDATE_CONFIRM) }
        runCatching { manager.cancel(ID_UPDATE_READY) }
    }

    fun downloadNotification(context: Context, versionName: String, progress: Int?): Notification {
        ensureChannels(context)
        val safeProgress = progress?.coerceIn(0, 100)
        return NotificationCompat.Builder(context, CHANNEL_DOWNLOAD)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading Lokeachess $versionName")
            .setContentText(if (safeProgress != null) "$safeProgress%" else "Preparing download…")
            .setProgress(100, safeProgress ?: 0, safeProgress == null)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openApp(context))
            .build()
    }

    private fun confirmation(context: Context, confirmIntent: Intent): PendingIntent {
        confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            ID_UPDATE_CONFIRM,
            confirmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATES, true)
        }
        return PendingIntent.getActivity(
            context,
            ID_UPDATE_READY,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    const val EXTRA_OPEN_UPDATES = "com.lokeachess.app.OPEN_UPDATES"
}
