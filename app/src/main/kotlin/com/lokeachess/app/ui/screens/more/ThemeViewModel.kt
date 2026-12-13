package com.lokeachess.app.ui.screens.more

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.data.AppPreferences
import com.lokeachess.app.data.BoardPalette
import com.lokeachess.app.data.BoardPalettes
import com.lokeachess.app.data.PieceStyle
import com.lokeachess.app.data.ThemePreferencesRepository
import com.lokeachess.app.data.PaletteAssetLoader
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
    val previewPieces: List<BoardPieceModel> = emptyList(),
    val coreVersion: String? = null,
    val showAllPalettes: Boolean = false,
    val errorMessage: String? = null,
) {
    val selectedPalette: BoardPalette
        get() = palettes.firstOrNull { it.id == preferences.boardPaletteId } ?: palettes.first()

    val additionalPalettes: List<BoardPalette>
        get() = palettes.drop(BoardPalettes.builtIn.size)
}

class ThemeViewModel(
    private val preferencesRepository: ThemePreferencesRepository,
    private val paletteLoader: PaletteAssetLoader,
    private val chessCore: ChessCoreGateway,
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

    fun selectPieceStyle(style: PieceStyle) = preferencesRepository.setPieceStyle(style)

    fun setShowCoordinates(enabled: Boolean) = preferencesRepository.setShowCoordinates(enabled)

    fun setHighlightLegalMoves(enabled: Boolean) = preferencesRepository.setHighlightLegalMoves(enabled)

    fun setMoveSounds(enabled: Boolean) = preferencesRepository.setMoveSounds(enabled)

    fun toggleShowAllPalettes() {
        _state.update { it.copy(showAllPalettes = !it.showAllPalettes) }
    }

    fun reset() = preferencesRepository.reset()
}
