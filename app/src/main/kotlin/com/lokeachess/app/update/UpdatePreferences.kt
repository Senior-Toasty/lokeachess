package com.lokeachess.app.update

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class UpdatePreferences(context: Context) {
    private val preferences = context.getSharedPreferences("lokeachess_updates", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    var autoCheck: Boolean
        get() = preferences.getBoolean(KEY_AUTO_CHECK, true)
        set(value) = preferences.edit().putBoolean(KEY_AUTO_CHECK, value).apply()

    var wifiOnly: Boolean
        get() = preferences.getBoolean(KEY_WIFI_ONLY, true)
        set(value) = preferences.edit().putBoolean(KEY_WIFI_ONLY, value).apply()

    var batteryNotLow: Boolean
        get() = preferences.getBoolean(KEY_BATTERY_NOT_LOW, true)
        set(value) = preferences.edit().putBoolean(KEY_BATTERY_NOT_LOW, value).apply()

    var checkIntervalHours: Int
        get() = preferences.getInt(KEY_CHECK_INTERVAL_HOURS, UpdateUiState.DEFAULT_CHECK_INTERVAL_HOURS)
        set(value) = preferences.edit().putInt(KEY_CHECK_INTERVAL_HOURS, value).apply()

    var lastCheckMillis: Long
        get() = preferences.getLong(KEY_LAST_CHECK, 0L)
        set(value) = preferences.edit().putLong(KEY_LAST_CHECK, value).apply()

    var lastNotifiedVersionCode: Int
        get() = preferences.getInt(KEY_LAST_NOTIFIED_VERSION_CODE, 0)
        set(value) = preferences.edit().putInt(KEY_LAST_NOTIFIED_VERSION_CODE, value).apply()

    var skippedVersionCode: Int
        get() = preferences.getInt(KEY_SKIPPED_VERSION_CODE, 0)
        set(value) = preferences.edit().putInt(KEY_SKIPPED_VERSION_CODE, value).apply()

    var skippedVersionName: String?
        get() = preferences.getString(KEY_SKIPPED_VERSION_NAME, null)
        set(value) = preferences.edit().putString(KEY_SKIPPED_VERSION_NAME, value).apply()

    var lastSeenInstalledVersionCode: Int
        get() = preferences.getInt(KEY_LAST_SEEN_INSTALLED_CODE, 0)
        set(value) = preferences.edit().putInt(KEY_LAST_SEEN_INSTALLED_CODE, value).apply()

    var readyUpdate: AvailableUpdate?
        get() = decode(preferences.getString(KEY_READY_UPDATE, null))
        set(value) = preferences.edit().putString(KEY_READY_UPDATE, value?.let(json::encodeToString)).apply()

    var readyPath: String?
        get() = preferences.getString(KEY_READY_PATH, null)
        set(value) = preferences.edit().putString(KEY_READY_PATH, value).apply()

    var readyChecksum: String?
        get() = preferences.getString(KEY_READY_CHECKSUM, null)
        set(value) = preferences.edit().putString(KEY_READY_CHECKSUM, value).apply()

    var pendingUpdate: AvailableUpdate?
        get() = decode(preferences.getString(KEY_PENDING_UPDATE, null))
        set(value) = preferences.edit().putString(KEY_PENDING_UPDATE, value?.let(json::encodeToString)).apply()

    var pendingPath: String?
        get() = preferences.getString(KEY_PENDING_PATH, null)
        set(value) = preferences.edit().putString(KEY_PENDING_PATH, value).apply()

    var history: List<UpdateHistoryEntry>
        get() = decodeList(preferences.getString(KEY_HISTORY, null))
        set(value) = preferences.edit().putString(KEY_HISTORY, json.encodeToString(value)).apply()

    var whatsNew: WhatsNew?
        get() = decode(preferences.getString(KEY_WHATS_NEW, null))
        set(value) = preferences.edit().putString(KEY_WHATS_NEW, value?.let(json::encodeToString)).apply()

    var lastInstallStatus: Int
        get() = preferences.getInt(KEY_LAST_INSTALL_STATUS, 0)
        set(value) = preferences.edit().putInt(KEY_LAST_INSTALL_STATUS, value).apply()

    var lastInstallMessage: String?
        get() = preferences.getString(KEY_LAST_INSTALL_MESSAGE, null)
        set(value) = preferences.edit().putString(KEY_LAST_INSTALL_MESSAGE, value).apply()

    var lastInstallDetails: String?
        get() = preferences.getString(KEY_LAST_INSTALL_DETAILS, null)
        set(value) = preferences.edit().putString(KEY_LAST_INSTALL_DETAILS, value).apply()

    var lastInstallVersionCode: Int
        get() = preferences.getInt(KEY_LAST_INSTALL_VERSION_CODE, 0)
        set(value) = preferences.edit().putInt(KEY_LAST_INSTALL_VERSION_CODE, value).apply()

    /** PackageInstaller session that is waiting for the user to confirm the install. */
    var pendingSessionId: Int
        get() = preferences.getInt(KEY_PENDING_SESSION_ID, 0)
        set(value) = preferences.edit().putInt(KEY_PENDING_SESSION_ID, value).apply()

    /** The confirmation intent Android sent with PENDING_USER_ACTION, so it can be reopened. */
    var pendingConfirmUri: String?
        get() = preferences.getString(KEY_PENDING_CONFIRM_URI, null)
        set(value) = preferences.edit().putString(KEY_PENDING_CONFIRM_URI, value).apply()

    /**
     * Sessions Android asked this app to confirm. They stay protected from cleanup until their
     * result arrives, because a session waiting for the user still reports `isActive == false`.
     */
    var awaitingSessionIds: Set<Int>
        get() = preferences.getStringSet(KEY_AWAITING_SESSION_IDS, emptySet())
            ?.mapNotNull(String::toIntOrNull)
            ?.toSet()
            .orEmpty()
        set(value) = preferences.edit()
            .putStringSet(KEY_AWAITING_SESSION_IDS, value.map(Int::toString).toSet())
            .apply()

    fun addAwaitingSession(sessionId: Int) {
        if (sessionId > 0) awaitingSessionIds = awaitingSessionIds + sessionId
    }

    fun clearAwaitingSessions() {
        if (awaitingSessionIds.isNotEmpty()) awaitingSessionIds = emptySet()
    }

    fun removeAwaitingSession(sessionId: Int) {
        if (sessionId > 0 && awaitingSessionIds.contains(sessionId)) {
            awaitingSessionIds = awaitingSessionIds - sessionId
        }
    }

    /** Short trail of install steps for the diagnostics export, oldest first. */
    var diagnosticsTrail: List<String>
        get() = preferences.getString(KEY_DIAGNOSTICS_TRAIL, null)
            ?.lineSequence()
            ?.filter { it.isNotBlank() }
            ?.toList()
            .orEmpty()
        set(value) = preferences.edit().putString(KEY_DIAGNOSTICS_TRAIL, value.joinToString("\n")).apply()

    /** Session the user deliberately replaced; its result is no longer interesting. */
    var supersededSessionId: Int
        get() = preferences.getInt(KEY_SUPERSEDED_SESSION_ID, 0)
        set(value) = preferences.edit().putInt(KEY_SUPERSEDED_SESSION_ID, value).apply()

    fun clearReady() {
        preferences.edit()
            .remove(KEY_READY_UPDATE)
            .remove(KEY_READY_PATH)
            .remove(KEY_READY_CHECKSUM)
            .apply()
    }

    fun clearPending() {
        preferences.edit()
            .remove(KEY_PENDING_UPDATE)
            .remove(KEY_PENDING_PATH)
            .apply()
    }

    fun clearLastInstall() {
        preferences.edit()
            .remove(KEY_LAST_INSTALL_STATUS)
            .remove(KEY_LAST_INSTALL_MESSAGE)
            .remove(KEY_LAST_INSTALL_DETAILS)
            .remove(KEY_LAST_INSTALL_VERSION_CODE)
            .apply()
    }

    fun clearPendingSession() {
        preferences.edit()
            .remove(KEY_PENDING_SESSION_ID)
            .remove(KEY_PENDING_CONFIRM_URI)
            .apply()
    }

    private inline fun <reified T> decode(value: String?): T? =
        value?.let { runCatching { json.decodeFromString<T>(it) }.getOrNull() }

    private inline fun <reified T> decodeList(value: String?): List<T> =
        value?.let { runCatching { json.decodeFromString<List<T>>(it) }.getOrNull() } ?: emptyList()

    private companion object {
        const val KEY_AUTO_CHECK = "auto_check"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_BATTERY_NOT_LOW = "battery_not_low"
        const val KEY_CHECK_INTERVAL_HOURS = "check_interval_hours"
        const val KEY_LAST_CHECK = "last_check"
        const val KEY_LAST_NOTIFIED_VERSION_CODE = "last_notified_version_code"
        const val KEY_SKIPPED_VERSION_CODE = "skipped_version_code"
        const val KEY_SKIPPED_VERSION_NAME = "skipped_version_name"
        const val KEY_LAST_SEEN_INSTALLED_CODE = "last_seen_installed_code"
        const val KEY_READY_UPDATE = "ready_update"
        const val KEY_READY_PATH = "ready_path"
        const val KEY_READY_CHECKSUM = "ready_checksum"
        const val KEY_PENDING_UPDATE = "pending_update"
        const val KEY_PENDING_PATH = "pending_path"
        const val KEY_HISTORY = "history"
        const val KEY_WHATS_NEW = "whats_new"
        const val KEY_LAST_INSTALL_STATUS = "last_install_status"
        const val KEY_LAST_INSTALL_MESSAGE = "last_install_message"
        const val KEY_LAST_INSTALL_DETAILS = "last_install_details"
        const val KEY_LAST_INSTALL_VERSION_CODE = "last_install_version_code"
        const val KEY_PENDING_SESSION_ID = "pending_session_id"
        const val KEY_PENDING_CONFIRM_URI = "pending_confirm_uri"
        const val KEY_SUPERSEDED_SESSION_ID = "superseded_session_id"
        const val KEY_AWAITING_SESSION_IDS = "awaiting_session_ids"
        const val KEY_DIAGNOSTICS_TRAIL = "diagnostics_trail"
    }
}
