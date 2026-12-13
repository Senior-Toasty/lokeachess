package com.lokeachess.app.ui.screens.play

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.data.BotCatalog
import com.lokeachess.app.data.ChessBot
import com.lokeachess.app.data.PlaySessionRepository
import com.lokeachess.app.data.ThemePreferencesRepository
import com.lokeachess.app.data.TimeControlPreset
import com.lokeachess.app.data.TimeControls
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

data class PlaySetupUiState(
    val botIndex: Int = 1,
    val sideIndex: Int = 0,
    val timeIndex: Int = 3,
    val isStarting: Boolean = false,
    val errorMessage: String? = null,
    val previewPieces: List<BoardPieceModel> = emptyList(),
) {
    val bot: ChessBot get() = BotCatalog.bots[botIndex.coerceIn(BotCatalog.bots.indices)]
    val timeControl: TimeControlPreset get() = TimeControls.presets[timeIndex.coerceIn(TimeControls.presets.indices)]
    val sideOptions: List<String> get() = listOf("White", "Auto", "Black")
}

class PlaySetupViewModel(
    private val engine: ChessGameEngine,
    private val chessCore: ChessCoreGateway,
    private val sessionRepository: PlaySessionRepository,
    private val preferences: ThemePreferencesRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(
        PlaySetupUiState(
            botIndex = BotCatalog.indexOf(preferences.state.value.botId),
            timeIndex = TimeControls.presets.indexOfFirst { it.id == "rapid_10_0" }.coerceAtLeast(0),
        ),
    )
    val state: StateFlow<PlaySetupUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val pieces = chessCore.getStandardStartFen()
                .mapCatching { fen -> chessCore.inspectPosition(fen).getOrThrow().pieces }
                .getOrDefault(emptyList())
            _state.update { it.copy(previewPieces = pieces) }
        }
    }

    fun selectBot(index: Int) {
        val clamped = index.coerceIn(BotCatalog.bots.indices)
        preferences.setBot(BotCatalog.bots[clamped].id)
        _state.update { it.copy(botIndex = clamped, errorMessage = null) }
    }

    fun previousBot() = selectBot((_state.value.botIndex - 1 + BotCatalog.bots.size) % BotCatalog.bots.size)

    fun nextBot() = selectBot((_state.value.botIndex + 1) % BotCatalog.bots.size)

    fun selectSide(index: Int) {
        _state.update { it.copy(sideIndex = index.coerceIn(0, 2), errorMessage = null) }
    }

    fun selectTime(index: Int) {
        _state.update { it.copy(timeIndex = index.coerceIn(TimeControls.presets.indices), errorMessage = null) }
    }

    fun startMatch(onGameReady: () -> Unit) {
        val current = _state.value
        if (current.isStarting) return
        viewModelScope.launch {
            _state.update { it.copy(isStarting = true, errorMessage = null) }
            val bot = current.bot
            val playerSide = when (current.sideIndex) {
                0 -> ChessSide.WHITE
                2 -> ChessSide.BLACK
                else -> if (Random.nextBoolean()) ChessSide.WHITE else ChessSide.BLACK
            }
            val whiteName = if (playerSide == ChessSide.WHITE) PLAYER_NAME else bot.name
            val blackName = if (playerSide == ChessSide.BLACK) PLAYER_NAME else bot.name
            engine.createNewGame(
                whitePlayerName = whiteName,
                blackPlayerName = blackName,
                clockConfig = current.timeControl.config,
                startClockImmediately = true,
            ).onSuccess {
                sessionRepository.startComputerGame(bot, playerSide, current.timeControl.config)
                _state.update { it.copy(isStarting = false) }
                onGameReady()
            }.onFailure { error ->
                _state.update {
                    it.copy(
                        isStarting = false,
                        errorMessage = error.message ?: "Could not start the match",
                    )
                }
            }
        }
    }

    private companion object {
        const val PLAYER_NAME = "You"
    }
}
