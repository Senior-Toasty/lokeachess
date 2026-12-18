package com.lokeachess.app.ui.screens.more

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.data.AppPreferences
import com.lokeachess.app.data.BoardPalette
import com.lokeachess.app.data.BoardPalettes
import com.lokeachess.app.data.ThemePreferencesRepository
import com.lokeachess.app.data.PaletteAssetLoader
import com.lokeachess.updater.UpdateRepository
import com.lokeachess.updater.UpdateUiState
import com.lokeachess.core.chess.game.BoardOrientationMode
import com.lokeachess.core.chess.game.PremoveMode
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.chess.game.GameSettings
import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessCoreGateway
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ThemeUiState(
    val isLoading: Boolean = true,
    val palettes: List<BoardPalette> = BoardPalettes.builtIn,
    val preferences: AppPreferences = AppPreferences(),
    val gameSettings: GameSettings = GameSettings(),
    val previewPieces: List<BoardPieceModel> = emptyList(),
    val coreVersion: String? = null,
    val errorMessage: String? = null,
    val updateState: UpdateUiState = UpdateUiState(),
) {
    val selectedPalette: BoardPalette
        get() = palettes.firstOrNull { it.id == preferences.boardPaletteId } ?: palettes.first()
}

class ThemeViewModel(
    private val preferencesRepository: ThemePreferencesRepository,
    private val paletteLoader: PaletteAssetLoader,
    private val chessCore: ChessCoreGateway,
    private val engine: ChessGameEngine,
    private val updateRepository: UpdateRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ThemeUiState())
    val state: StateFlow<ThemeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.state.collect { prefs ->
                _state.update { it.copy(preferences = prefs) }
            }
        }
        viewModelScope.launch {
            _state.update { it.copy(gameSettings = engine.getSettings()) }
        }
        viewModelScope.launch {
            updateRepository.state.collect { update ->
                _state.update { it.copy(updateState = update) }
            }
        }
        viewModelScope.launch {
            val loaded = paletteLoader.load()
            val derived = BoardPalettes.fromThemePalettes(loaded)
            val pieces = chessCore.getStandardStartFen()
                .mapCatching { fen -> chessCore.inspectPosition(fen).getOrThrow().pieces }
                .getOrDefault(emptyList())
            val metadata = chessCore.getMetadata().getOrNull()
            _state.update {
                it.copy(
                    isLoading = false,
                    palettes = BoardPalettes.builtIn + derived,
                    previewPieces = pieces,
                    coreVersion = metadata?.crateVersion,
                )
            }
        }
    }

    fun selectPalette(id: String) = preferencesRepository.setBoardPalette(id)

    fun setShowCoordinates(enabled: Boolean) = preferencesRepository.setShowCoordinates(enabled)

    fun setHighlightLegalMoves(enabled: Boolean) = preferencesRepository.setHighlightLegalMoves(enabled)

    fun setPremoveMode(mode: PremoveMode) = preferencesRepository.setPremoveMode(mode)

    fun setMoveSounds(enabled: Boolean) = preferencesRepository.setMoveSounds(enabled)

    fun setSoundVolume(volume: Float) = preferencesRepository.setSoundVolume(volume)

    fun setExplosionSounds(enabled: Boolean) = preferencesRepository.setExplosionSounds(enabled)

    fun setBoardOrientationMode(mode: BoardOrientationMode) {
        viewModelScope.launch {
            val updated = engine.getSettings().copy(boardOrientationMode = mode)
            engine.saveSettings(updated)
            _state.update { it.copy(gameSettings = updated) }
        }
    }

    fun setSymmetricPieceOrientation(enabled: Boolean) {
        viewModelScope.launch {
            val updated = engine.getSettings().copy(symmetricPieceOrientation = enabled)
            engine.saveSettings(updated)
            _state.update { it.copy(gameSettings = updated) }
        }
    }

    fun reset() = preferencesRepository.reset()

    fun checkForUpdates() = updateRepository.check(manual = true)

    fun downloadUpdate() = updateRepository.download()

    fun installUpdate() = updateRepository.installDownloaded()

    fun retryUpdate() = updateRepository.retry()

    fun installManually() = updateRepository.installManually()

    fun skipUpdate() = updateRepository.skipVersion()

    fun unskipUpdate() = updateRepository.unskipVersion()

    fun setAutoCheck(enabled: Boolean) = updateRepository.setAutoCheck(enabled)

    fun setWifiOnly(enabled: Boolean) = updateRepository.setWifiOnly(enabled)

    fun setBatteryNotLow(enabled: Boolean) = updateRepository.setBatteryNotLow(enabled)

    fun setCheckIntervalHours(hours: Int) = updateRepository.setCheckIntervalHours(hours)

    fun openInstallSettings() = updateRepository.openInstallSettings()
}
