package com.lokeachess.app.ui.screens.clock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.audio.ChessSound
import com.lokeachess.app.audio.ChessSoundPlayer
import com.lokeachess.app.data.ThemePreferencesRepository
import com.lokeachess.app.data.TimeControlPreferences
import com.lokeachess.app.data.TimeControls
import com.lokeachess.core.chess.clock.AndroidMonotonicTimeSource
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.clock.ChessClockController
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.app.data.ClockDisplayKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ClockUiState(
    val timeConfig: ChessClockConfig = ChessClockConfig.BLITZ_3_2,
    val moveCount: Int = 0,
    val soundEnabled: Boolean = true,
) {
    val timeControlLabel: String get() = TimeControls.displayName(timeConfig)
}

/**
 * Standalone utility clock backed by the same [ChessClockController] the game
 * engine uses, so timing and increment behaviour stay authoritative.
 */
class ClockViewModel(
    private val preferences: ThemePreferencesRepository,
    private val timeControlPreferences: TimeControlPreferences,
    private val soundPlayer: ChessSoundPlayer? = null,
) : ViewModel() {

    private val controller = ChessClockController(timeSource = AndroidMonotonicTimeSource())

    private val _state = MutableStateFlow(
        ClockUiState(
            timeConfig = timeControlPreferences.config.value,
            soundEnabled = preferences.state.value.moveSounds,
        ),
    )
    val state: StateFlow<ClockUiState> = _state.asStateFlow()

    // The clock face only draws whole seconds and the running state, so collapse the
    // 100 ms engine ticks down to the changes that are visible.
    val clock: Flow<ClockSnapshot> = controller.clockFlow
        .distinctUntilChangedBy(ClockDisplayKey::of)

    val clockInitialValue: ClockSnapshot get() = controller.clockFlow.value

    init {
        controller.reset(_state.value.timeConfig, startImmediately = false)
        controller.startTicker(viewModelScope, tickIntervalMs = 100L)
        viewModelScope.launch {
            preferences.state.collect { prefs ->
                soundPlayer?.configure(prefs.moveSounds, prefs.soundVolume, prefs.explosionSounds)
            }
        }
    }

    fun selectTime(config: ChessClockConfig) {
        timeControlPreferences.setConfig(config)
        val remembered = timeControlPreferences.config.value
        _state.update { it.copy(timeConfig = remembered, moveCount = 0) }
        controller.reset(remembered, startImmediately = false)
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
        controller.reset(_state.value.timeConfig, startImmediately = false)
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
        soundPlayer?.play(ChessSound.MOVE)
    }

    fun toggleSound() {
        val enabled = !_state.value.soundEnabled
        preferences.setMoveSounds(enabled)
        _state.update { it.copy(soundEnabled = enabled) }
    }

    override fun onCleared() {
        controller.stopTicker()
        soundPlayer?.release()
        super.onCleared()
    }
}
