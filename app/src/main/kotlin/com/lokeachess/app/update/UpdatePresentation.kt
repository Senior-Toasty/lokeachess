package com.lokeachess.app.update

enum class UpdateAction {
    CHECK,
    DOWNLOAD,
    INSTALL,
    CONFIRM,
    RETRY,
    ALLOW_INSTALL,
    NONE,
}

object UpdatePresentation {
    fun statusLabel(state: UpdateUiState): String = when (state.phase) {
        UpdatePhase.IDLE -> "Not checked yet"
        UpdatePhase.CHECKING -> "Checking GitHub Releases…"
        UpdatePhase.UP_TO_DATE -> "Up to date"
        UpdatePhase.AVAILABLE -> "Update available"
        UpdatePhase.DOWNLOADING -> "Downloading…"
        UpdatePhase.READY -> "Ready to install"
        UpdatePhase.INSTALLING -> if (state.isAwaitingConfirmation) "Waiting for confirmation" else "Installing…"
        UpdatePhase.CANCELLED -> "Update cancelled"
        UpdatePhase.FAILED -> "Needs attention"
        UpdatePhase.SKIPPED -> "Skipped"
    }

    fun primaryAction(state: UpdateUiState): UpdateAction = when (state.phase) {
        UpdatePhase.IDLE, UpdatePhase.UP_TO_DATE -> UpdateAction.CHECK
        UpdatePhase.CHECKING, UpdatePhase.DOWNLOADING -> UpdateAction.NONE
        UpdatePhase.INSTALLING ->
            if (state.isAwaitingConfirmation) UpdateAction.CONFIRM else UpdateAction.NONE
        UpdatePhase.AVAILABLE -> UpdateAction.DOWNLOAD
        UpdatePhase.READY -> UpdateAction.INSTALL
        UpdatePhase.SKIPPED -> UpdateAction.NONE
        UpdatePhase.CANCELLED -> UpdateAction.RETRY
        UpdatePhase.FAILED -> when {
            state.installPermissionRequired -> UpdateAction.ALLOW_INSTALL
            state.available != null -> UpdateAction.RETRY
            else -> UpdateAction.CHECK
        }
    }

    fun primaryLabel(state: UpdateUiState): String = when (primaryAction(state)) {
        UpdateAction.CHECK -> "Check again"
        UpdateAction.DOWNLOAD -> "Update now"
        UpdateAction.INSTALL -> "Install update"
        UpdateAction.CONFIRM -> "Confirm install"
        UpdateAction.RETRY -> "Retry"
        UpdateAction.ALLOW_INSTALL -> "Allow installs"
        UpdateAction.NONE -> when (state.phase) {
            UpdatePhase.CHECKING -> "Checking…"
            UpdatePhase.DOWNLOADING -> "Downloading…"
            UpdatePhase.INSTALLING -> "Installing…"
            else -> "Please wait"
        }
    }

    fun canSkip(state: UpdateUiState): Boolean =
        state.available != null && state.phase !in setOf(
            UpdatePhase.DOWNLOADING,
            UpdatePhase.INSTALLING,
            UpdatePhase.SKIPPED,
        )

    fun canUnskip(state: UpdateUiState): Boolean = state.phase == UpdatePhase.SKIPPED

    fun canShowNotes(state: UpdateUiState): Boolean =
        state.available?.notes?.let { ReleaseNotesFormatter.format(it).isEmpty.not() } == true

    fun canShowHistory(state: UpdateUiState): Boolean = state.history.isNotEmpty()

    /** The downloaded file is still on disk, so Android's own installer can install it. */
    fun canInstallManually(state: UpdateUiState): Boolean =
        state.phase in setOf(UpdatePhase.FAILED, UpdatePhase.CANCELLED) &&
            (state.downloadedApk?.exists() == true || state.available != null)

    fun progressPercent(state: UpdateUiState): Int? = state.downloadProgress?.coerceIn(0, 100)
}
