package com.lokeachess.app.ui.screens.openings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.data.LichessTokenStore
import com.lokeachess.app.data.openings.ExplorerDatabase
import com.lokeachess.app.data.openings.ExplorerFilters
import com.lokeachess.app.data.openings.ExplorerGame
import com.lokeachess.app.data.openings.ExplorerMoveStats
import com.lokeachess.app.data.openings.ExplorerPreferencesRepository
import com.lokeachess.app.data.openings.ExplorerQuery
import com.lokeachess.app.data.openings.ExplorerSpeed
import com.lokeachess.app.data.openings.ExplorerStats
import com.lokeachess.app.data.openings.OpeningExplorerRepository
import com.lokeachess.app.ui.components.formatSanLine
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.catalog.OpeningEntry
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OpeningContinuation(
    val uci: String,
    val san: String,
    val label: String,
    val openingName: String,
    val eco: String,
)

data class ExplorerMoveRow(
    val uci: String,
    val san: String,
    val white: Int,
    val draws: Int,
    val black: Int,
    val total: Int,
    val averageRating: Int?,
    val openingName: String?,
    val eco: String?,
    val totalGames: Int,
) {
    val whiteFraction: Float get() = if (total <= 0) 0f else white.toFloat() / total
    val drawFraction: Float get() = if (total <= 0) 0f else draws.toFloat() / total
    val blackFraction: Float get() = if (total <= 0) 0f else black.toFloat() / total
    val shareOfPosition: Float get() = if (totalGames <= 0) 0f else total.toFloat() / totalGames
}

data class TopGameRow(
    val id: String,
    val url: String,
    val whiteName: String,
    val whiteRating: Int?,
    val blackName: String,
    val blackRating: Int?,
    val winner: String?,
    val year: Int?,
    val month: String?,
    val speed: String?,
    val mode: String?,
    val uci: String?,
)

data class OpeningsUiState(
    val isLoading: Boolean = true,
    val position: ChessPositionSnapshot? = null,
    val lineUci: List<String> = emptyList(),
    val lineSan: String = "",
    val localOpening: OpeningEntry? = null,
    val localContinuations: List<OpeningContinuation> = emptyList(),
    val stats: ExplorerStats? = null,
    val rows: List<ExplorerMoveRow> = emptyList(),
    val topGames: List<TopGameRow> = emptyList(),
    val isOnlineLoading: Boolean = false,
    val onlineError: String? = null,
    val database: ExplorerDatabase = ExplorerDatabase.MASTERS,
    val speeds: Set<ExplorerSpeed> = ExplorerFilters.DEFAULT_SPEEDS,
    val ratings: Set<Int> = ExplorerFilters.DEFAULT_RATINGS,
    val tokenConfigured: Boolean = false,
    val tokenDraft: String = "",
    val tokenStatus: String? = null,
    val flipped: Boolean = false,
    val previewUci: String? = null,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val errorMessage: String? = null,
    val lastUpdatedEpochMs: Long? = null,
) {
    val openingName: String get() = stats?.openingName ?: localOpening?.name ?: "Starting position"
    val openingEco: String? get() = stats?.eco ?: localOpening?.eco
    val totalGames: Int get() = stats?.total ?: 0
    val canShowOnline: Boolean get() = tokenConfigured
}

class OpeningsViewModel(
    private val catalog: OpeningCatalog,
    private val chessCore: ChessCoreGateway,
    private val engine: ChessGameEngine,
    private val explorerRepository: OpeningExplorerRepository,
    private val tokenStore: LichessTokenStore,
    private val preferencesRepository: ExplorerPreferencesRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(OpeningsUiState())
    val state: StateFlow<OpeningsUiState> = _state.asStateFlow()
    private var lineJob: Job? = null
    private var explorerJob: Job? = null
    private val history = ArrayDeque<List<String>>()
    private val future = ArrayDeque<List<String>>()

    init {
        viewModelScope.launch {
            val preferences = preferencesRepository.state.value
            _state.update {
                it.copy(
                    database = preferences.database,
                    speeds = preferences.speeds,
                    ratings = preferences.ratings,
                    tokenConfigured = tokenStore.hasToken(),
                )
            }
            val active = engine.activeGame.value ?: engine.restoreLatestOngoingGame().getOrNull()
            val line = active?.moves?.take(active.currentPly)?.map { it.uci }.orEmpty()
            loadLine(line, recordHistory = false)
        }
    }

    fun selectMove(row: ExplorerMoveRow) = loadLine(_state.value.lineUci + row.uci)

    fun selectContinuation(continuation: OpeningContinuation) =
        loadLine(_state.value.lineUci + continuation.uci)

    fun back() {
        val previous = history.removeLastOrNull() ?: return
        future.addFirst(_state.value.lineUci)
        loadLine(previous, recordHistory = false)
    }

    fun forward() {
        val next = future.removeFirstOrNull() ?: return
        history.addLast(_state.value.lineUci)
        loadLine(next, recordHistory = false)
    }

    fun resetLine() {
        loadLine(emptyList())
    }

    fun refresh() {
        val current = _state.value
        val position = current.position ?: return
        fetchOnline(current.lineUci, position)
    }

    fun setDatabase(database: ExplorerDatabase) {
        if (database == _state.value.database) return
        preferencesRepository.setDatabase(database)
        _state.update { it.copy(database = database) }
        refresh()
    }

    fun toggleSpeed(speed: ExplorerSpeed) {
        preferencesRepository.toggleSpeed(speed)
        val preferences = preferencesRepository.state.value
        _state.update { it.copy(speeds = preferences.speeds) }
        refresh()
    }

    fun toggleRating(rating: Int) {
        preferencesRepository.toggleRating(rating)
        val preferences = preferencesRepository.state.value
        _state.update { it.copy(ratings = preferences.ratings) }
        refresh()
    }

    fun toggleFlip() {
        _state.update { it.copy(flipped = !it.flipped) }
    }

    fun previewMove(uci: String?) {
        _state.update { it.copy(previewUci = uci) }
    }

    fun updateTokenDraft(value: String) {
        _state.update { it.copy(tokenDraft = value, tokenStatus = null) }
    }

    fun saveToken() {
        val token = _state.value.tokenDraft
        tokenStore.save(token).onSuccess {
            _state.update {
                it.copy(
                    tokenConfigured = true,
                    tokenDraft = "",
                    tokenStatus = "Token saved securely.",
                    onlineError = null,
                )
            }
            refresh()
        }.onFailure { error ->
            _state.update { it.copy(tokenStatus = error.message ?: "Could not save that token.") }
        }
    }

    fun clearToken() {
        tokenStore.clear()
        _state.update {
            it.copy(
                tokenConfigured = false,
                tokenDraft = "",
                tokenStatus = "Token removed.",
                stats = null,
                rows = emptyList(),
                topGames = emptyList(),
                onlineError = "Online statistics unavailable. Add a Lichess token below.",
            )
        }
    }

    private fun loadLine(line: List<String>, recordHistory: Boolean = true) {
        lineJob?.cancel()
        explorerJob?.cancel()
        lineJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null, onlineError = null) }
            val replay = chessCore.replayGameLine(initialFen = null, movesUci = line)
            if (replay.isFailure) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = replay.exceptionOrNull()?.message ?: "Could not replay that line",
                    )
                }
                return@launch
            }
            val game = replay.getOrThrow()
            val sanMoves = game.appliedMoves.map { it.san }
            val position = game.currentPosition
            val lineSan = formatSanLine(
                sanMoves = sanMoves,
                startingFullMove = 1,
                whiteToMove = true,
            )
            val localOpening = if (line.isEmpty()) {
                null
            } else {
                catalog.findByUciPrefix(line, limit = 1).getOrNull()?.firstOrNull()
            }
            val localContinuations = buildLocalContinuations(line, position)
            if (recordHistory && line != _state.value.lineUci) {
                history.addLast(_state.value.lineUci)
                future.clear()
            }
            _state.update {
                it.copy(
                    isLoading = false,
                    position = position,
                    lineUci = line,
                    lineSan = lineSan,
                    localOpening = localOpening,
                    localContinuations = localContinuations,
                    stats = null,
                    rows = emptyList(),
                    topGames = emptyList(),
                    canGoBack = history.isNotEmpty(),
                    canGoForward = future.isNotEmpty(),
                    errorMessage = null,
                )
            }
            fetchOnline(line, position)
        }
    }

    private fun fetchOnline(line: List<String>, position: ChessPositionSnapshot) {
        explorerJob?.cancel()
        if (!tokenStore.hasToken()) {
            _state.update {
                it.copy(
                    isOnlineLoading = false,
                    stats = null,
                    rows = emptyList(),
                    topGames = emptyList(),
                    onlineError = "Online statistics unavailable. Add a Lichess token below; local catalog continuations are shown instead.",
                )
            }
            return
        }
        val current = _state.value
        explorerJob = viewModelScope.launch {
            _state.update { it.copy(isOnlineLoading = true, onlineError = null) }
            try {
                val result = explorerRepository.fetch(
                    ExplorerQuery(
                        database = current.database,
                        fen = position.fen,
                        play = emptyList(),
                        filters = ExplorerFilters(speeds = current.speeds, ratings = current.ratings),
                    ),
                )
                result.onSuccess { stats ->
                    _state.update {
                        it.copy(
                            isOnlineLoading = false,
                            stats = stats,
                            rows = rowsFor(stats),
                            topGames = stats.topGames.map(::toTopGameRow),
                            onlineError = null,
                            lastUpdatedEpochMs = System.currentTimeMillis(),
                        )
                    }
                }.onFailure { error ->
                    _state.update {
                        it.copy(
                            isOnlineLoading = false,
                            stats = null,
                            rows = emptyList(),
                            topGames = emptyList(),
                            onlineError = error.message ?: "Could not load online statistics.",
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        isOnlineLoading = false,
                        onlineError = t.message ?: "Could not load online statistics.",
                    )
                }
            }
        }
    }

    private fun rowsFor(stats: ExplorerStats): List<ExplorerMoveRow> = stats.moves.map { move ->
        ExplorerMoveRow(
            uci = move.uci,
            san = move.san,
            white = move.white,
            draws = move.draws,
            black = move.black,
            total = move.total,
            averageRating = move.averageRating,
            openingName = move.openingName,
            eco = move.eco,
            totalGames = stats.total,
        )
    }

    private fun toTopGameRow(game: ExplorerGame): TopGameRow = TopGameRow(
        id = game.id,
        url = game.url,
        whiteName = game.whiteName,
        whiteRating = game.whiteRating,
        blackName = game.blackName,
        blackRating = game.blackRating,
        winner = game.winner,
        year = game.year,
        month = game.month,
        speed = game.speed,
        mode = game.mode,
        uci = game.uci,
    )

    private suspend fun buildLocalContinuations(
        lineUci: List<String>,
        position: ChessPositionSnapshot,
    ): List<OpeningContinuation> {
        if (lineUci.isEmpty()) {
            return listOf("e2e4", "d2d4", "g1f3", "c2c4").mapNotNull { uci ->
                val entry = catalog.findByUciPrefix(listOf(uci), limit = 1).getOrNull()?.firstOrNull()
                    ?: return@mapNotNull null
                val replay = chessCore.replayGameLine(initialFen = null, movesUci = listOf(uci)).getOrNull()
                val san = replay?.appliedMoves?.lastOrNull()?.san ?: return@mapNotNull null
                OpeningContinuation(
                    uci = uci,
                    san = san,
                    label = formatSanLine(listOf(san), 1, whiteToMove = true),
                    openingName = entry.name,
                    eco = entry.eco,
                )
            }
        }
        val entries = catalog.findByUciPrefix(lineUci, limit = 80).getOrDefault(emptyList())
        val seen = mutableSetOf<String>()
        val results = mutableListOf<OpeningContinuation>()
        for (entry in entries) {
            if (entry.uciMoves.size <= lineUci.size) continue
            val next = entry.uciMoves[lineUci.size]
            if (!seen.add(next)) continue
            val replay = chessCore.replayGameLine(initialFen = null, movesUci = lineUci + next).getOrNull()
                ?: continue
            val san = replay.appliedMoves.lastOrNull()?.san ?: continue
            val whiteToMove = position.turn == ChessSide.WHITE
            results += OpeningContinuation(
                uci = next,
                san = san,
                label = formatSanLine(listOf(san), position.fullmoveNumber, whiteToMove),
                openingName = entry.name,
                eco = entry.eco,
            )
            if (results.size >= 6) break
        }
        return results
    }

    override fun onCleared() {
        lineJob?.cancel()
        explorerJob?.cancel()
        super.onCleared()
    }
}
