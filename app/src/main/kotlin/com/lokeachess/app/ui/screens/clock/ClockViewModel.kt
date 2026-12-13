package com.lokeachess.app.ui.screens.clock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.data.MoveSoundPlayer
import com.lokeachess.app.data.ThemePreferencesRepository
import com.lokeachess.app.data.TimeControlPreset
import com.lokeachess.app.data.TimeControls
import com.lokeachess.core.chess.clock.AndroidMonotonicTimeSource
import com.lokeachess.core.chess.clock.ChessClockController
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ClockUiState(
    val selectedPresetIndex: Int = 1,
    val moveCount: Int = 0,
    val soundEnabled: Boolean = true,
) {
    val preset: TimeControlPreset get() = TimeControls.presets[selectedPresetIndex]
}

/**
 * Standalone utility clock backed by the same [ChessClockController] the game
 * engine uses, so timing and increment behaviour stay authoritative.
 */
class ClockViewModel(
    private val preferences: ThemePreferencesRepository,
) : ViewModel() {

    private val controller = ChessClockController(timeSource = AndroidMonotonicTimeSource())
    private val soundPlayer = MoveSoundPlayer()

    private val _state = MutableStateFlow(
        ClockUiState(soundEnabled = preferences.state.value.moveSounds),
    )
    val state: StateFlow<ClockUiState> = _state.asStateFlow()

    val clock: StateFlow<ClockSnapshot> = controller.clockFlow

    init {
        controller.reset(_state.value.preset.config, startImmediately = false)
        controller.startTicker(viewModelScope, tickIntervalMs = 100L)
    }

    fun selectPreset(index: Int) {
        val clamped = index.coerceIn(TimeControls.presets.indices)
        _state.update { it.copy(selectedPresetIndex = clamped, moveCount = 0) }
        controller.reset(TimeControls.presets[clamped].config, startImmediately = false)
    }

    fun togglePause() {
        val snapshot = controller.currentSnapshot()
        when {
            snapshot.timedOutSide != null -> reset()
            snapshot.isRunning -> controller.pause()
            else -> controller.startOrResume()
        }
    }

    fun reset() {
        _state.update { it.copy(moveCount = 0) }
        controller.reset(_state.value.preset.config, startImmediately = false)
    }

    fun tapClock(side: ChessSide) {
        val snapshot = controller.currentSnapshot()
        if (snapshot.config.isUntimed) return
        if (snapshot.timedOutSide != null) {
            reset()
            return
        }
        if (!snapshot.isRunning) {
            controller.startOrResume(side)
            return
        }
        if (snapshot.activeSide != side) return
        controller.switchTurnAfterValidMove(side, keepRunning = true)
        _state.update { it.copy(moveCount = it.moveCount + 1) }
        if (_state.value.soundEnabled) soundPlayer.playMove()
    }

    fun toggleSound() {
        val enabled = !_state.value.soundEnabled
        preferences.setMoveSounds(enabled)
        _state.update { it.copy(soundEnabled = enabled) }
    }

    override fun onCleared() {
        controller.stopTicker()
        soundPlayer.release()
        super.onCleared()
    }
}
