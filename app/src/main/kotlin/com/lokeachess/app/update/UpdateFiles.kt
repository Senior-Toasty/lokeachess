package com.lokeachess.app.update

import android.content.Context
import java.io.File

object UpdateFiles {
    fun directory(context: Context): File = File(context.filesDir, "updates")

    fun cleanupInstalled(
        directory: File,
        installedVersionName: String,
        installedVersionCode: Int,
    ): List<File> {
        val installed = VersionCodes.parse(installedVersionName)
        val installedCode = installed?.code ?: installedVersionCode
        val removed = mutableListOf<File>()
        directory.listFiles()?.forEach { file ->
            val isApk = file.name.endsWith(".apk", ignoreCase = true) ||
                file.name.endsWith(".apk.part", ignoreCase = true)
            if (!file.isFile || !isApk) return@forEach
            val versionName = file.name
                .removeSuffix(".part")
                .removePrefix("lokeachess-")
                .removeSuffix(".apk")
            val version = VersionCodes.parse(versionName) ?: return@forEach
            if (version.code <= installedCode && file.delete()) removed += file
        }
        return removed
    }
}
