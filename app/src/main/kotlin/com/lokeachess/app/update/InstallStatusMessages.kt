package com.lokeachess.app.update

/**
 * Install result statuses reported by PackageInstaller, kept here so the mapping can be
 * unit tested without an Android runtime. Values match android.content.pm.PackageInstaller.
 */
enum class InstallStatusKind {
    SUCCESS,
    PENDING_CONFIRMATION,
    CANCELLED,
    BLOCKED,
    STORAGE,
    CONFLICT,
    INCOMPATIBLE,
    INVALID,
    SESSION_DESTROYED,
    FAILED,
    UNKNOWN,
}

data class InstallStatusReport(
    val kind: InstallStatusKind,
    val message: String,
    val details: String?,
) {
    val isCancellation: Boolean get() = kind == InstallStatusKind.CANCELLED
    val isError: Boolean
        get() = kind !in setOf(
            InstallStatusKind.SUCCESS,
            InstallStatusKind.PENDING_CONFIRMATION,
            InstallStatusKind.CANCELLED,
        )
}

object InstallStatusMessages {
    const val STATUS_PENDING_USER_ACTION = -1
    const val STATUS_SUCCESS = 0
    const val STATUS_FAILURE = 1
    const val STATUS_FAILURE_BLOCKED = 2
    const val STATUS_FAILURE_ABORTED = 3
    const val STATUS_FAILURE_INVALID = 4
    const val STATUS_FAILURE_CONFLICT = 5
    const val STATUS_FAILURE_STORAGE = 6
    const val STATUS_FAILURE_INCOMPATIBLE = 7

    fun kindOf(status: Int): InstallStatusKind = when (status) {
        STATUS_SUCCESS -> InstallStatusKind.SUCCESS
        STATUS_PENDING_USER_ACTION -> InstallStatusKind.PENDING_CONFIRMATION
        STATUS_FAILURE_ABORTED -> InstallStatusKind.CANCELLED
        STATUS_FAILURE_BLOCKED -> InstallStatusKind.BLOCKED
        STATUS_FAILURE_STORAGE -> InstallStatusKind.STORAGE
        STATUS_FAILURE_CONFLICT -> InstallStatusKind.CONFLICT
        STATUS_FAILURE_INCOMPATIBLE -> InstallStatusKind.INCOMPATIBLE
        STATUS_FAILURE_INVALID -> InstallStatusKind.INVALID
        STATUS_FAILURE -> InstallStatusKind.FAILED
        else -> InstallStatusKind.UNKNOWN
    }

    /**
     * `INSTALL_FAILED_ABORTED` is also what Android reports when a session is destroyed rather
     * than cancelled by the user, so the raw message decides between the two.
     */
    fun kindOf(status: Int, rawMessage: String?): InstallStatusKind {
        val raw = rawMessage.orEmpty()
        if (raw.contains("Session destroyed", ignoreCase = true) ||
            raw.contains("Session was abandoned", ignoreCase = true)
        ) {
            return InstallStatusKind.SESSION_DESTROYED
        }
        return kindOf(status)
    }

    fun message(kind: InstallStatusKind): String = when (kind) {
        InstallStatusKind.SUCCESS -> "Update installed. Lokeachess will restart."
        InstallStatusKind.PENDING_CONFIRMATION -> "Android is waiting for you to confirm the install."
        InstallStatusKind.CANCELLED -> "You cancelled the update."
        InstallStatusKind.BLOCKED -> "Android blocked the install. Check Play Protect and allow installs for Lokeachess."
        InstallStatusKind.STORAGE -> "There is not enough free space to install the update."
        InstallStatusKind.CONFLICT -> "The update does not match the installed app, so Android refused it."
        InstallStatusKind.INCOMPATIBLE -> "This update cannot be installed over the version on this device."
        InstallStatusKind.INVALID -> "The downloaded file is damaged or is not a valid update."
        InstallStatusKind.SESSION_DESTROYED ->
            "Android closed the install session before it finished. The downloaded file is still here, so you can install it yourself."
        InstallStatusKind.FAILED, InstallStatusKind.UNKNOWN -> "Android could not install the update."
    }

    /** Raw status line for the "details" row, e.g. `INSTALL_FAILED_ABORTED (status 3) · Session was abandoned`. */
    fun details(status: Int, rawMessage: String?): String {
        val name = statusName(status)
        val raw = rawMessage?.trim()?.takeIf { it.isNotEmpty() }
        return if (raw == null) "$name (status $status)" else "$name (status $status) · $raw"
    }

    fun statusName(status: Int): String = when (status) {
        STATUS_PENDING_USER_ACTION -> "PENDING_USER_ACTION"
        STATUS_SUCCESS -> "INSTALL_SUCCEEDED"
        STATUS_FAILURE -> "INSTALL_FAILED"
        STATUS_FAILURE_BLOCKED -> "INSTALL_FAILED_BLOCKED"
        STATUS_FAILURE_ABORTED -> "INSTALL_FAILED_ABORTED"
        STATUS_FAILURE_INVALID -> "INSTALL_FAILED_INVALID_APK"
        STATUS_FAILURE_CONFLICT -> "INSTALL_FAILED_CONFLICTING_PROVIDER"
        STATUS_FAILURE_STORAGE -> "INSTALL_FAILED_INSUFFICIENT_STORAGE"
        STATUS_FAILURE_INCOMPATIBLE -> "INSTALL_FAILED_INCOMPATIBLE"
        else -> "STATUS_$status"
    }

    fun report(status: Int, rawMessage: String?): InstallStatusReport {
        val kind = kindOf(status, rawMessage)
        return InstallStatusReport(
            kind = kind,
            message = message(kind),
            details = details(status, rawMessage),
        )
    }
}
