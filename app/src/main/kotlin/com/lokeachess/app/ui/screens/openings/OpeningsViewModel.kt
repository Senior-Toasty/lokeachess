package com.lokeachess.app.ui.screens.openings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.ui.components.formatSanLine
import com.lokeachess.core.chess.catalog.EcoVolumeSummary
import com.lokeachess.core.chess.catalog.OpeningCatalog
import com.lokeachess.core.chess.catalog.OpeningFamilySummary
import com.lokeachess.core.chess.catalog.OpeningRecognizer
import com.lokeachess.core.chess.repertoire.Repertoire
import com.lokeachess.core.chess.repertoire.RepertoireStore
import com.lokeachess.core.chess.repertoire.SaveEntryOutcome
import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.chess.catalog.PositionKeys
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.GameReplayModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OpeningsSection { BROWSE, SEARCH, POSITION }

/** One move the book offers from the position on the board. */
data class OpeningContinuation(
    val uci: String,
    val san: String,
    val label: String,
    val openingName: String,
    val eco: String,
)

/** An opening that reaches the position on the board, with how it relates to the played line. */
data class OpeningMatch(
    val opening: OpeningSummary,
    val note: String,
)

/** The opening detail view: the row, its line replayed, and what sits around it. */
data class OpeningDetailUi(
    val summary: OpeningSummary,
    val sanLine: String,
    val position: ChessPositionSnapshot?,
    val parent: OpeningSummary?,
    val variations: List<OpeningSummary>,
    val loading: Boolean = false,
    /** True when replaying the stored line reached the position the row records. */
    val validated: Boolean = false,
    val error: String? = null,
)

data class OpeningsUiState(
    val section: OpeningsSection = OpeningsSection.BROWSE,
    /** First catalogue read; the screen shows a loading or error state instead of the tabs. */
    val isLoading: Boolean = true,
    val loadError: String? = null,

    // Browse
    val volumes: List<EcoVolumeSummary> = emptyList(),
    val selectedVolume: String? = null,
    val families: List<OpeningFamilySummary> = emptyList(),
    val familiesLoading: Boolean = false,
    val familiesExhausted: Boolean = false,
    val openFamily: OpeningFamilySummary? = null,
    val familyOpenings: List<OpeningSummary> = emptyList(),
    val familyOpeningsLoading: Boolean = false,
    val familyOpeningsExhausted: Boolean = false,
    val familyError: String? = null,

    // Search
    val query: String = "",
    val searchResults: List<OpeningSummary> = emptyList(),
    val searchLoading: Boolean = false,
    val searchExhausted: Boolean = false,
    /** A search for the current query has completed, so an empty list means "no matches". */
    val searchRan: Boolean = false,
    val searchError: String? = null,

    // Detail
    val detail: OpeningDetailUi? = null,

    // Position on the board
    val position: ChessPositionSnapshot? = null,
    val lineUci: List<String> = emptyList(),
    val lineSan: String = "",
    /** The deepest opening the whole line belongs to, from the recognition engine. */
    val lineOpeningName: String? = null,
    val lineEco: String? = null,
    val continuations: List<OpeningContinuation> = emptyList(),
    val matches: List<OpeningMatch> = emptyList(),
    val matchesLoading: Boolean = false,
    val selectedSquare: String? = null,
    val legalDestinations: Set<String> = emptySet(),
    val flipped: Boolean = false,
    val previewUci: String? = null,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val lineError: String? = null,

    // Saving to a repertoire
    val saveTargets: List<Repertoire> = emptyList(),
    /** Set while the "save this line" dialog is open, with the line currently on the board. */
    val saveDialog: SaveDialogUi? = null,
    val saveMessage: String? = null,
) {
    /** True when the system back button should unwind the explorer instead of leaving it. */
    val canNavigateBack: Boolean get() = detail != null || openFamily != null
}

/** The line the player is looking at, ready to be saved into one of their repertoires. */
data class SaveDialogUi(
    val opening: OpeningSummary,
    val lineUci: List<String>,
    val targets: List<Repertoire>,
    val saving: Boolean = false,
    val error: String? = null,
)

class OpeningsViewModel(
    private val catalog: OpeningCatalog,
    private val chessCore: ChessCoreGateway,
    private val openingRecognizer: OpeningRecognizer,
    private val repertoireStore: RepertoireStore? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(OpeningsUiState())
    val state: StateFlow<OpeningsUiState> = _state.asStateFlow()

    private var browseJob: Job? = null
    private var familyJob: Job? = null
    private var searchJob: Job? = null
    private var lineJob: Job? = null
    private var detailJob: Job? = null
    private var matchesJob: Job? = null
    private val history = ArrayDeque<List<String>>()
    private val future = ArrayDeque<List<String>>()

    init {
        loadRepertoireTargets()
        loadBrowse()
        loadLine(emptyList(), recordHistory = false)
    }

    // ---------------------------------------------------------------- sections

    fun selectSection(section: OpeningsSection) {
        _state.update { it.copy(section = section) }
    }

    // ------------------------------------------------------------------ browse

    fun loadBrowse() {
        browseJob?.cancel()
        browseJob = viewModelScope.launch {
            _state.update {
                it.copy(isLoading = it.volumes.isEmpty(), loadError = null, familiesLoading = true)
            }
            val volumes = catalog.ecoVolumes()
            val families = catalog.families(
                volume = _state.value.selectedVolume,
                limit = FAMILY_PAGE,
                offset = 0,
            )
            val failure = volumes.exceptionOrNull() ?: families.exceptionOrNull()
            if (failure != null) {
                Log.w(TAG, "Could not read the opening catalogue", failure)
                _state.update {
                    it.copy(
                        isLoading = false,
                        familiesLoading = false,
                        loadError = "The bundled opening book could not be read.",
                    )
                }
                return@launch
            }
            val loaded = families.getOrDefault(emptyList())
            _state.update {
                it.copy(
                    isLoading = false,
                    loadError = null,
                    familiesLoading = false,
                    volumes = volumes.getOrDefault(emptyList()),
                    families = loaded,
                    familiesExhausted = loaded.size < FAMILY_PAGE,
                )
            }
        }
    }

    fun selectVolume(volume: String?) {
        if (_state.value.selectedVolume == volume) return
        _state.update {
            it.copy(
                selectedVolume = volume,
                families = emptyList(),
                familiesExhausted = false,
                openFamily = null,
                familyOpenings = emptyList(),
            )
        }
        loadFamilies(fromOffset = 0)
    }

    fun loadMoreFamilies() {
        val current = _state.value
        if (current.familiesLoading || current.familiesExhausted || current.loadError != null) return
        loadFamilies(fromOffset = current.families.size)
    }

    private fun loadFamilies(fromOffset: Int) {
        browseJob?.cancel()
        browseJob = viewModelScope.launch {
            _state.update { it.copy(familiesLoading = true) }
            val volume = _state.value.selectedVolume
            catalog.families(volume = volume, limit = FAMILY_PAGE, offset = fromOffset)
                .onSuccess { page ->
                    _state.update {
                        // A volume change while the query ran leaves this page stale.
                        if (it.selectedVolume != volume) return@update it
                        it.copy(
                            familiesLoading = false,
                            families = if (fromOffset == 0) page else it.families + page,
                            familiesExhausted = page.size < FAMILY_PAGE,
                            loadError = null,
                        )
                    }
                }
                .onFailure { error ->
                    Log.w(TAG, "Could not read opening families", error)
                    _state.update {
                        it.copy(
                            familiesLoading = false,
                            loadError = "The opening families could not be read.",
                        )
                    }
                }
        }
    }

    fun openFamily(family: OpeningFamilySummary) {
        _state.update {
            it.copy(
                openFamily = family,
                familyOpenings = emptyList(),
                familyOpeningsExhausted = false,
                familyError = null,
            )
        }
        loadFamilyOpenings(fromOffset = 0)
    }

    fun closeFamily() {
        familyJob?.cancel()
        _state.update {
            it.copy(openFamily = null, familyOpenings = emptyList(), familyError = null)
        }
    }

    fun loadMoreFamilyOpenings() {
        val current = _state.value
        if (current.familyOpeningsLoading || current.familyOpeningsExhausted || current.familyError != null) {
            return
        }
        loadFamilyOpenings(fromOffset = current.familyOpenings.size)
    }

    private fun loadFamilyOpenings(fromOffset: Int) {
        val family = _state.value.openFamily?.family ?: return
        familyJob?.cancel()
        familyJob = viewModelScope.launch {
            _state.update { it.copy(familyOpeningsLoading = true) }
            catalog.familyOpenings(family, limit = OPENING_PAGE, offset = fromOffset)
                .onSuccess { page ->
                    _state.update {
                        if (it.openFamily?.family != family) return@update it
                        it.copy(
                            familyOpeningsLoading = false,
                            familyOpenings = if (fromOffset == 0) page else it.familyOpenings + page,
                            familyOpeningsExhausted = page.size < OPENING_PAGE,
                            familyError = null,
                        )
                    }
                }
                .onFailure { error ->
                    Log.w(TAG, "Could not read the openings of $family", error)
                    _state.update {
                        it.copy(
                            familyOpeningsLoading = false,
                            familyError = "The openings of this family could not be read.",
                        )
                    }
                }
        }
    }

    // ------------------------------------------------------------------ search

    /** Debounced: typing keeps replacing the pending query, so SQLite runs once per pause. */
    fun onQueryChange(text: String) {
        _state.update { it.copy(query = text, searchError = null) }
        searchJob?.cancel()
        val query = text.trim()
        if (query.isEmpty()) {
            _state.update {
                it.copy(
                    searchResults = emptyList(),
                    searchLoading = false,
                    searchExhausted = false,
                    searchRan = false,
                )
            }
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            runSearch(query, fromOffset = 0)
        }
    }

    /** Runs the search now instead of waiting for the debounce (keyboard search action). */
    fun submitSearch() {
        val query = _state.value.query.trim()
        if (query.isEmpty()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch { runSearch(query, fromOffset = 0) }
    }

    fun loadMoreSearch() {
        val current = _state.value
        if (current.searchLoading || current.searchExhausted || current.searchError != null) return
        val query = current.query.trim()
        if (query.isEmpty()) return
        searchJob = viewModelScope.launch {
            runSearch(query, fromOffset = current.searchResults.size)
        }
    }

    private suspend fun runSearch(query: String, fromOffset: Int) {
        _state.update { it.copy(searchLoading = true, searchError = null) }
        catalog.searchCatalogue(query, limit = OPENING_PAGE, offset = fromOffset)
            .onSuccess { page ->
                _state.update {
                    // The user kept typing while this ran: the answer is for an older query.
                    if (it.query.trim() != query) return@update it
                    it.copy(
                        searchLoading = false,
                        searchRan = true,
                        searchResults = if (fromOffset == 0) page else it.searchResults + page,
                        searchExhausted = page.size < OPENING_PAGE,
                        searchError = null,
                    )
                }
            }
            .onFailure { error ->
                Log.w(TAG, "Opening search failed for '$query'", error)
                _state.update {
                    if (it.query.trim() != query) return@update it
                    it.copy(
                        searchLoading = false,
                        searchRan = true,
                        searchError = "The search could not be run.",
                    )
                }
            }
    }

    // ------------------------------------------------------------------ detail

    fun openOpening(summary: OpeningSummary) {
        detailJob?.cancel()
        showDetailLoading(summary)
        detailJob = viewModelScope.launch { loadDetail(summary) }
    }

    fun openOpening(id: Long) {
        detailJob?.cancel()
        _state.update { it.copy(detail = null, loadError = null) }
        detailJob = viewModelScope.launch {
            val summary = catalog.openingById(id).getOrNull()
            if (summary == null) {
                Log.w(TAG, "Opening $id is not in the catalogue")
                _state.update { it.copy(loadError = "That opening could not be read.") }
                return@launch
            }
            showDetailLoading(summary)
            loadDetail(summary)
        }
    }

    private fun showDetailLoading(summary: OpeningSummary) {
        _state.update {
            it.copy(
                detail = OpeningDetailUi(
                    summary = summary,
                    sanLine = "",
                    position = null,
                    parent = null,
                    variations = emptyList(),
                    loading = true,
                ),
            )
        }
    }

    fun closeDetail() {
        detailJob?.cancel()
        _state.update { it.copy(detail = null) }
    }

    private suspend fun loadDetail(summary: OpeningSummary) {
        val replay = chessCore.replayGameLine(initialFen = null, movesUci = summary.uciMoves)
        val applied = replay.getOrNull()
        val position = applied?.currentPosition
        val replayedKey = position?.fen?.let(PositionKeys::of)
        val validated = replayedKey != null && replayedKey == summary.posKey
        if (replay.isFailure || !validated) {
            Log.w(
                TAG,
                "Opening ${summary.eco} ${summary.name} did not replay to its recorded position",
                replay.exceptionOrNull(),
            )
        }
        val sanLine = applied?.let {
            formatSanLine(
                sanMoves = it.appliedMoves.map { move -> move.san },
                startingFullMove = 1,
                whiteToMove = true,
            )
        }.orEmpty()
        val parent = parentOf(summary)
        val variations = catalog.openingsAfterPosition(summary.posKey, limit = VARIATION_LIMIT)
            .getOrDefault(emptyList())
            .filter { it.id != summary.id }
        _state.update {
            // Another row was opened while this one loaded.
            if (it.detail?.summary?.id != summary.id) return@update it
            it.copy(
                detail = OpeningDetailUi(
                    summary = summary,
                    sanLine = sanLine,
                    position = position,
                    parent = parent,
                    variations = variations,
                    loading = false,
                    validated = validated,
                    error = when {
                        replay.isFailure -> "This opening's line could not be replayed."
                        !validated -> "The stored line does not reach its recorded position."
                        else -> null
                    },
                ),
            )
        }
    }

    /**
     * The opening this line continues: the row stored for its moves minus the last ply, or, when
     * the book stores no such row, a row that reaches the same position one ply earlier by
     * another move order.
     */
    private suspend fun parentOf(summary: OpeningSummary): OpeningSummary? {
        if (summary.plies > 1) {
            val byMoves = catalog.openingByMoves(summary.uciMoves.dropLast(1)).getOrNull()
            if (byMoves != null && byMoves.id != summary.id) return byMoves
        }
        return catalog.openingsAtPosition(summary.parentKey, limit = 10)
            .getOrDefault(emptyList())
            .filter { it.plies == summary.plies - 1 && it.id != summary.id }
            .minWithOrNull(
                compareBy<OpeningSummary> { if (it.family == summary.family) 0 else 1 }
                    .thenBy { it.eco }
                    .thenBy { it.name },
            )
    }

    /** Loads a stored opening into the board and switches to the position section. */
    fun exploreOpening(summary: OpeningSummary) {
        closeDetail()
        _state.update { it.copy(section = OpeningsSection.POSITION) }
        loadLine(summary.uciMoves)
    }

    // -------------------------------------------------------------------- line

    fun selectContinuation(continuation: OpeningContinuation) {
        loadLine(_state.value.lineUci + continuation.uci)
    }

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

    fun resetLine() = loadLine(emptyList())

    fun toggleFlip() {
        _state.update { it.copy(flipped = !it.flipped) }
    }

    // -------------------------------------------------------- saving to a repertoire

    private fun loadRepertoireTargets() {
        val store = repertoireStore ?: return
        viewModelScope.launch {
            val targets = runCatching { store.observeRepertoires().first() }.getOrElse { error ->
                Log.w(TAG, "Could not read the repertoires", error)
                emptyList()
            }
            _state.update { current ->
                current.copy(
                    saveTargets = targets,
                    saveDialog = current.saveDialog?.copy(targets = targets),
                )
            }
        }
    }

    /** Opens the save dialog for the opening on the detail screen and the line on the board. */
    fun openSaveDialog() {
        val opening = _state.value.detail?.summary ?: return
        val line = _state.value.lineUci
        _state.update {
            it.copy(
                saveDialog = SaveDialogUi(
                    opening = opening,
                    lineUci = line.ifEmpty { opening.uciMoves },
                    targets = it.saveTargets,
                ),
            )
        }
        // The player may have made a repertoire since this screen was opened.
        loadRepertoireTargets()
    }

    fun dismissSaveDialog() = _state.update { it.copy(saveDialog = null) }

    fun dismissSaveMessage() = _state.update { it.copy(saveMessage = null) }

    /**
     * Saves the line into the chosen repertoire. A line that is exactly the catalogue opening is
     * stored as that opening; anything walked further is stored as the player's own line, with
     * its keys taken from the replayed positions.
     */
    fun saveToRepertoire(repertoireId: Long) {
        val dialog = _state.value.saveDialog ?: return
        val store = repertoireStore ?: return
        _state.update { current ->
            current.copy(saveDialog = dialog.copy(saving = true, error = null))
        }
        viewModelScope.launch {
            val line = dialog.lineUci
            val isCatalogueLine = line == dialog.opening.uciMoves
            val result = if (isCatalogueLine) {
                store.saveCatalogOpening(repertoireId, dialog.opening)
            } else {
                val replay = chessCore.replayGameLine(initialFen = null, movesUci = line).getOrNull()
                val finalKey = replay?.let { PositionKeys.of(it.currentPosition.fen) }
                val parentKey = replay?.let { game ->
                    if (game.appliedMoves.size > 1) {
                        PositionKeys.of(game.appliedMoves[game.appliedMoves.size - 2].positionAfter.fen)
                    } else {
                        PositionKeys.of(game.initialFen)
                    }
                }
                if (replay == null || finalKey == null || parentKey == null) {
                    Result.failure(IllegalStateException("That line could not be saved."))
                } else {
                    store.saveCustomLine(
                        repertoireId = repertoireId,
                        name = "${dialog.opening.name} (my line)",
                        initialFen = null,
                        uciMoves = line,
                        posKey = finalKey,
                        parentKey = parentKey,
                    )
                }
            }
            result
                .onSuccess { outcome ->
                    val name = _state.value.saveTargets.firstOrNull { it.id == repertoireId }?.name
                    val text = when (outcome) {
                        is SaveEntryOutcome.Saved -> "Saved to \"${name ?: "your repertoire"}\"."
                        is SaveEntryOutcome.Duplicate -> "That line is already in ${name ?: "that repertoire"}."
                    }
                    _state.update { it.copy(saveDialog = null, saveMessage = text) }
                }
                .onFailure { error ->
                    _state.update { current ->
                        val shown = current.saveDialog ?: return@update current
                        current.copy(
                            saveDialog = shown.copy(
                                saving = false,
                                error = error.message ?: "That line could not be saved.",
                            ),
                        )
                    }
                }
        }
    }

    fun previewMove(uci: String?) {
        _state.update { it.copy(previewUci = uci) }
    }

    /**
     * Tapping the board selects a piece and then plays a legal move. The legal moves come from
     * the core's snapshot, so the explorer never decides legality itself.
     */
    fun onSquareClick(square: String) {
        val current = _state.value
        val position = current.position ?: return
        val selected = current.selectedSquare
        if (selected == null) {
            val moves = position.legalMoves.filter { it.fromSquare == square }
            _state.update {
                it.copy(
                    selectedSquare = if (moves.isEmpty()) null else square,
                    legalDestinations = moves.map { move -> move.toSquare }.toSet(),
                )
            }
            return
        }
        if (selected == square) {
            _state.update { it.copy(selectedSquare = null, legalDestinations = emptySet()) }
            return
        }
        val move = position.legalMoves.firstOrNull {
            it.fromSquare == selected && it.toSquare == square
        }
        if (move == null) {
            // Not a legal destination: the tap starts a new selection instead.
            _state.update { it.copy(selectedSquare = null, legalDestinations = emptySet()) }
            onSquareClick(square)
            return
        }
        _state.update { it.copy(selectedSquare = null, legalDestinations = emptySet()) }
        loadLine(current.lineUci + move.uci)
    }

    fun retry() {
        val current = _state.value
        when {
            current.loadError != null -> loadBrowse()
            current.openFamily != null && current.familyError != null ->
                loadFamilyOpenings(fromOffset = current.familyOpenings.size)
            current.searchError != null -> submitSearch()
            else -> loadLine(current.lineUci, recordHistory = false)
        }
    }

    private fun loadLine(line: List<String>, recordHistory: Boolean = true) {
        lineJob?.cancel()
        matchesJob?.cancel()
        lineJob = viewModelScope.launch {
            val replay = chessCore.replayGameLine(initialFen = null, movesUci = line)
            val game = replay.getOrNull()
            if (game == null) {
                Log.w(TAG, "Opening line failed: ${line.joinToString(" ")}", replay.exceptionOrNull())
                _state.update {
                    it.copy(
                        lineError = "That line could not be shown. Try another move or reset the board.",
                    )
                }
                return@launch
            }
            if (recordHistory && line != _state.value.lineUci) {
                history.addLast(_state.value.lineUci)
                future.clear()
            }
            val position = game.currentPosition
            val sanLine = formatSanLine(
                sanMoves = game.appliedMoves.map { it.san },
                startingFullMove = 1,
                whiteToMove = true,
            )
            val recognised = openingRecognizer.recognize(lineFens(game)).getOrNull()
            _state.update {
                it.copy(
                    position = position,
                    lineUci = line,
                    lineSan = sanLine,
                    lineOpeningName = recognised?.name,
                    lineEco = recognised?.eco,
                    continuations = emptyList(),
                    matches = emptyList(),
                    matchesLoading = true,
                    selectedSquare = null,
                    legalDestinations = emptySet(),
                    canGoBack = history.isNotEmpty(),
                    canGoForward = future.isNotEmpty(),
                    lineError = null,
                )
            }
            val continuations = buildContinuations(position)
            _state.update { if (it.lineUci == line) it.copy(continuations = continuations) else it }
            loadMatches(line, position)
        }
    }

    /** The openings that reach this exact position, each verified by replaying its own line. */
    private fun loadMatches(line: List<String>, position: ChessPositionSnapshot) {
        val key = PositionKeys.of(position.fen) ?: return
        matchesJob?.cancel()
        matchesJob = viewModelScope.launch {
            val rows = catalog.openingsAtPosition(key, limit = MATCH_LIMIT).getOrElse { error ->
                Log.w(TAG, "Could not read the openings at this position", error)
                _state.update { it.copy(matchesLoading = false) }
                return@launch
            }
            val verified = rows
                .mapNotNull { row ->
                    if (reaches(row, key)) OpeningMatch(row, relationship(row, line)) else null
                }
                .sortedWith(
                    compareBy(
                        { it.opening.uciMoves != line },
                        { -it.opening.moveCount },
                        { it.opening.name },
                    ),
                )
            _state.update {
                if (it.lineUci != line) return@update it
                it.copy(matches = verified, matchesLoading = false)
            }
        }
    }

    /**
     * Proves a catalogue row really reaches [key] by replaying its stored moves through the
     * rules engine. A row that fails is not shown as a match.
     */
    private suspend fun reaches(row: OpeningSummary, key: String): Boolean {
        val replay = chessCore.replayGameLine(initialFen = null, movesUci = row.uciMoves).getOrNull()
        val reached = replay?.currentPosition?.fen?.let(PositionKeys::of)
        if (reached != key) {
            Log.w(TAG, "Opening ${row.eco} ${row.name} did not replay to $key")
        }
        return reached == key
    }

    /**
     * Continuations come from `parent_key`, so a position reached by a transposition lists the
     * same next moves as the line that usually leads to it.
     */
    private suspend fun buildContinuations(
        position: ChessPositionSnapshot,
    ): List<OpeningContinuation> {
        val key = PositionKeys.of(position.fen) ?: return emptyList()
        val rows = catalog.openingsAfterPosition(key, limit = CONTINUATION_QUERY_LIMIT)
            .getOrDefault(emptyList())
        val whiteToMove = position.turn == ChessSide.WHITE
        val results = mutableListOf<OpeningContinuation>()
        for ((uci, group) in rows.groupBy { it.uciMoves.last() }) {
            // Only the last ply is unknown, so apply it to the position on screen instead of
            // replaying the whole line through the core.
            val applied = chessCore.applyUciMove(position.fen, uci).getOrNull() ?: continue
            results += OpeningContinuation(
                uci = uci,
                san = applied.san,
                label = formatSanLine(listOf(applied.san), position.fullmoveNumber, whiteToMove),
                openingName = group.first().name,
                eco = group.first().eco,
            )
        }
        return results.take(CONTINUATION_LIMIT)
    }

    private fun lineFens(game: GameReplayModel): List<String> =
        buildList(game.appliedMoves.size + 1) {
            add(game.initialFen)
            game.appliedMoves.forEach { add(it.fenAfter) }
        }

    /** Unwinds the explorer's own navigation. Returns false when there is nothing to unwind. */
    fun navigateBack(): Boolean {
        val current = _state.value
        return when {
            current.detail != null -> {
                closeDetail()
                true
            }
            current.openFamily != null -> {
                closeFamily()
                true
            }
            else -> false
        }
    }

    override fun onCleared() {
        browseJob?.cancel()
        familyJob?.cancel()
        searchJob?.cancel()
        lineJob?.cancel()
        detailJob?.cancel()
        matchesJob?.cancel()
        super.onCleared()
    }

    private companion object {
        const val TAG = "OpeningsViewModel"
        const val SEARCH_DEBOUNCE_MS = 250L
        const val FAMILY_PAGE = 40
        const val OPENING_PAGE = 40
        const val VARIATION_LIMIT = 20
        const val MATCH_LIMIT = 8
        const val CONTINUATION_LIMIT = 8
        const val CONTINUATION_QUERY_LIMIT = 60
    }
}

/** How a catalogue row relates to the line played on the board. */
internal fun relationship(row: OpeningSummary, lineUci: List<String>): String = when {
    row.uciMoves == lineUci -> "Same move order as the board"
    row.uciMoves.size == lineUci.size -> "Same position in another move order"
    row.uciMoves.size < lineUci.size -> "Reached earlier, in ${row.moveCount} moves"
    else -> "Reaches this position in ${row.moveCount} moves"
}
