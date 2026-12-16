package com.lokeachess.app.update

import android.content.Context

class UpdatePreferences(context: Context) {
    private val preferences = context.getSharedPreferences("lokeachess_updates", Context.MODE_PRIVATE)

    var autoCheck: Boolean
        get() = preferences.getBoolean(KEY_AUTO_CHECK, true)
        set(value) = preferences.edit().putBoolean(KEY_AUTO_CHECK, value).apply()

    var wifiOnly: Boolean
        get() = preferences.getBoolean(KEY_WIFI_ONLY, true)
        set(value) = preferences.edit().putBoolean(KEY_WIFI_ONLY, value).apply()

    var lastCheckMillis: Long
        get() = preferences.getLong(KEY_LAST_CHECK, 0L)
        set(value) = preferences.edit().putLong(KEY_LAST_CHECK, value).apply()

    var skippedVersionCode: Int
        get() = preferences.getInt(KEY_SKIPPED_VERSION_CODE, 0)
        set(value) = preferences.edit().putInt(KEY_SKIPPED_VERSION_CODE, value).apply()

    var skippedVersionName: String?
        get() = preferences.getString(KEY_SKIPPED_VERSION_NAME, null)
        set(value) = preferences.edit().putString(KEY_SKIPPED_VERSION_NAME, value).apply()

    private companion object {
        const val KEY_AUTO_CHECK = "auto_check"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_LAST_CHECK = "last_check"
        const val KEY_SKIPPED_VERSION_CODE = "skipped_version_code"
        const val KEY_SKIPPED_VERSION_NAME = "skipped_version_name"
    }
}
