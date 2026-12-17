package com.lokeachess.app.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.lokeachess.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            UpdateInstaller.ACTION_INSTALL_RESULT -> UpdateInstaller.onResult(context, intent)
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val removed = UpdateFiles.cleanupInstalled(
                            directory = UpdateFiles.directory(context),
                            installedVersionName = BuildConfig.VERSION_NAME,
                            installedVersionCode = BuildConfig.VERSION_CODE,
                        )
                        UpdatePreferences(context).apply {
                            clearReady()
                            clearPending()
                            clearPendingSession()
                        }
                        UpdateNotifications.clearInstallNotifications(context)
                        UpdateDownloads.reset()
                        Log.i(TAG, "Removed ${removed.size} downloaded APK(s) after package replacement")
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    private companion object {
        const val TAG = "UpdateInstallReceiver"
    }
}
