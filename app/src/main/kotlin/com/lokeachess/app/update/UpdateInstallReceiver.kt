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
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val removed = UpdateFiles.cleanupInstalled(
                    directory = UpdateFiles.directory(context),
                    installedVersionName = BuildConfig.VERSION_NAME,
                    installedVersionCode = BuildConfig.VERSION_CODE,
                )
                Log.i(TAG, "Removed ${removed.size} downloaded APK(s) after package replacement")
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "UpdateInstallReceiver"
    }
}
