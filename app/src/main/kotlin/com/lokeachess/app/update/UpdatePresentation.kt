package com.lokeachess.app.update

enum class UpdateAction {
    CHECK,
    DOWNLOAD,
    INSTALL,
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
        UpdatePhase.INSTALLING -> "Installing…"
        UpdatePhase.FAILED -> "Needs attention"
        UpdatePhase.SKIPPED -> "Skipped"
    }

    fun primaryAction(state: UpdateUiState): UpdateAction = when (state.phase) {
        UpdatePhase.IDLE, UpdatePhase.UP_TO_DATE -> UpdateAction.CHECK
        UpdatePhase.CHECKING, UpdatePhase.DOWNLOADING, UpdatePhase.INSTALLING -> UpdateAction.NONE
        UpdatePhase.AVAILABLE -> UpdateAction.DOWNLOAD
        UpdatePhase.READY -> UpdateAction.INSTALL
        UpdatePhase.SKIPPED -> UpdateAction.NONE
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

    fun canShowNotes(state: UpdateUiState): Boolean = state.available?.notes?.isNotBlank() == true

    fun canShowHistory(state: UpdateUiState): Boolean = state.history.isNotEmpty()

    fun progressPercent(state: UpdateUiState): Int? = state.downloadProgress?.coerceIn(0, 100)
}
