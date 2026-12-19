package com.lokeachess.app.ui.screens.repertoire

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lokeachess.app.ui.components.formatSanLine
import com.lokeachess.core.chess.catalog.PositionKeys
import com.lokeachess.core.chess.game.GamePersistenceStore
import com.lokeachess.core.chess.game.GameSummary
import com.lokeachess.core.chess.repertoire.GameComparison
import com.lokeachess.core.chess.repertoire.PreparationProgress
import com.lokeachess.core.chess.repertoire.Repertoire
import com.lokeachess.core.chess.repertoire.RepertoireColor
import com.lokeachess.core.chess.repertoire.RepertoireEntry
import com.lokeachess.core.chess.repertoire.RepertoireLines
import com.lokeachess.core.chess.repertoire.RepertoireNode
import com.lokeachess.core.chess.repertoire.RepertoireStore
import com.lokeachess.core.chess.repertoire.SaveEntryOutcome
import com.lokeachess.core.chess.repertoire.StudyState
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessPositionSnapshot
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A repertoire with its preparation counts, as the overview list shows it. */
data class RepertoireRow(
    val repertoire: Repertoire,
    val progress: PreparationProgress,
)

/** One line of the detail list, flattened from the tree with its depth for indentation. */
data class RepertoireLineRow(
    val entry: RepertoireEntry,
    val depth: Int,
)

/** What the detail screen filters by. */
data class LineFilter(
    val favouritesOnly: Boolean = false,
    val label: String? = null,
    val state: StudyState? = null,
    val query: String = "",
) {
    val active: Boolean
        get() = favouritesOnly || label != null || state != null || query.isNotBlank()
}

data class RepertoireDetailUi(
    val repertoire: Repertoire,
    val progress: PreparationProgress,
    val entries: List<RepertoireEntry>,
    val lines: List<RepertoireLineRow>,
    val labels: List<String>,
    val filter: LineFilter = LineFilter(),
) {
    val isEmpty: Boolean get() = entries.isEmpty()
    val filterMatchedNothing: Boolean get() = filter.active && lines.isEmpty()
}

/** The board state of one saved line, with the notes and labels being edited. */
data class RepertoireReviewUi(
    val entry: RepertoireEntry,
    val position: ChessPositionSnapshot?,
    val lineUci: List<String>,
    val lineSan: String,
    val selectedSquare: String? = null,
    val legalDestinations: Set<String> = emptySet(),
    val flipped: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val notesDraft: String = "",
    val labelsDraft: String = "",
    val error: String? = null,
) {
    val atStart: Boolean get() = lineUci.isEmpty()
}

/** The custom line editor: the board, the typed name and the start position. */
data class LineEditorUi(
    val repertoireId: Long,
    val position: ChessPositionSnapshot?,
    val lineUci: List<String>,
    val lineSan: String,
    val name: String = "",
    val notes: String = "",
    val labels: String = "",
    val startFen: String? = null,
    val fenInput: String = "",
    val fenError: String? = null,
    val selectedSquare: String? = null,
    val legalDestinations: Set<String> = emptySet(),
    val flipped: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val error: String? = null,
)

data class CompareResultUi(
    val gameLabel: String,
    val comparison: GameComparison,
    val playedSan: String?,
    val preparedSan: List<String>,
)

data class CompareUi(
    val repertoireId: Long,
    val repertoireName: String,
    val games: List<GameSummary> = emptyList(),
    val loadingGames: Boolean = true,
    val result: CompareResultUi? = null,
    val error: String? = null,
)

/** A dialog the screen should show; the values are collected by the dialog itself. */
sealed interface RepertoireDialog {
    data object Create : RepertoireDialog

    data class Edit(val repertoire: Repertoire) : RepertoireDialog

    data class DeleteRepertoire(val repertoire: Repertoire) : RepertoireDialog

    data class MoveEntry(val entry: RepertoireEntry) : RepertoireDialog

    data class DeleteEntry(val entry: RepertoireEntry) : RepertoireDialog
}

data class RepertoireUiState(
    val isLoading: Boolean = true,
    val rows: List<RepertoireRow> = emptyList(),
    val error: String? = null,
    val detail: RepertoireDetailUi? = null,
    val review: RepertoireReviewUi? = null,
    val editor: LineEditorUi? = null,
    val compare: CompareUi? = null,
    val dialog: RepertoireDialog? = null,
    val message: String? = null,
) {
    val canNavigateBack: Boolean
        get() = detail != null || review != null || editor != null || compare != null
}

/**
 * The repertoire screens' single view model. It owns the list, the detail, the review board, the
 * custom line editor and the game comparison, and it never touches the database on the main
 * thread: [RepertoireStore] does its work on its own dispatcher.
 *
 * Chess legality and SAN come from [ChessCoreGateway]'s replay, so there is no second rules
 * engine and the board the player taps is the same one the rest of the app uses.
 */
class RepertoireViewModel(
    private val store: RepertoireStore,
    private val chessCore: ChessCoreGateway,
    private val games: GamePersistenceStore,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow(RepertoireUiState())
    val state: StateFlow<RepertoireUiState> = _state.asStateFlow()

    private var overviewJob: Job? = null
    private var detailJob: Job? = null
    private var reviewJob: Job? = null
    private var editorJob: Job? = null
    private var compareJob: Job? = null
    private var gamesJob: Job? = null
    private val reviewHistory = ArrayDeque<List<String>>()
    private val reviewFuture = ArrayDeque<List<String>>()
    private val editorHistory = ArrayDeque<List<String>>()
    private val editorFuture = ArrayDeque<List<String>>()

    init {
        observeOverview()
    }

    // ------------------------------------------------------------------ overview

    private fun observeOverview() {
        overviewJob?.cancel()
        overviewJob = viewModelScope.launch {
            store.observeRepertoires().collect { repertoires ->
                val progress = runCatching { store.progressOfAll() }.getOrElse { error ->
                    Log.w(TAG, "Could not read the preparation counts", error)
                    emptyMap()
                }
                _state.update { current ->
                    current.copy(
                        isLoading = false,
                        error = null,
                        rows = repertoires.map { repertoire ->
                            RepertoireRow(
                                repertoire = repertoire,
                                progress = progress[repertoire.id]
                                    ?: PreparationProgress.EMPTY.copy(repertoireId = repertoire.id),
                            )
                        },
                    )
                }
            }
        }
    }

    fun retry() {
        _state.update { it.copy(isLoading = true, error = null) }
        observeOverview()
    }

    fun dismissMessage() {
        _state.update { it.copy(message = null) }
    }

    // -------------------------------------------------------------------- detail

    fun openRepertoire(id: Long) {
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            val repertoire = store.repertoire(id)
            if (repertoire == null) {
                _state.update { it.copy(message = "That repertoire no longer exists.") }
                return@launch
            }
            val entries = store.entries(id)
            _state.update { current ->
                current.copy(
                    detail = buildDetail(repertoire, entries, current.detail?.filter ?: LineFilter()),
                )
            }
        }
    }

    fun closeDetail() {
        detailJob?.cancel()
        reviewJob?.cancel()
        editorJob?.cancel()
        compareJob?.cancel()
        _state.update {
            it.copy(detail = null, review = null, editor = null, compare = null, dialog = null)
        }
    }

    /** Unwinds one screen: a dialog, then review, editor or comparison, then the detail. */
    fun navigateBack() {
        val current = _state.value
        when {
            current.dialog != null -> _state.update { it.copy(dialog = null) }
            current.review != null -> closeReview()
            current.editor != null -> closeEditor()
            current.compare != null -> closeCompare()
            current.detail != null -> closeDetail()
        }
    }

    fun setFilter(filter: LineFilter) {
        _state.update { current ->
            val detail = current.detail ?: return@update current
            current.copy(detail = buildDetail(detail.repertoire, detail.entries, filter))
        }
    }

    fun toggleFavouritesOnly() {
        val filter = _state.value.detail?.filter ?: return
        setFilter(filter.copy(favouritesOnly = !filter.favouritesOnly))
    }

    fun selectLabel(label: String?) {
        val filter = _state.value.detail?.filter ?: return
        setFilter(filter.copy(label = if (filter.label == label) null else label))
    }

    fun selectState(state: StudyState?) {
        val filter = _state.value.detail?.filter ?: return
        setFilter(filter.copy(state = if (filter.state == state) null else state))
    }

    fun onFilterQuery(query: String) {
        val filter = _state.value.detail?.filter ?: return
        setFilter(filter.copy(query = query))
    }

    private fun buildDetail(
        repertoire: Repertoire,
        entries: List<RepertoireEntry>,
        filter: LineFilter,
    ): RepertoireDetailUi {
        val visible = RepertoireLines.filter(
            entries = entries,
            favouritesOnly = filter.favouritesOnly,
            label = filter.label,
            state = filter.state,
            query = filter.query,
        )
        val visibleIds = visible.mapTo(mutableSetOf()) { it.id }
        val lines = buildList {
            fun walk(nodes: List<RepertoireNode>, depth: Int) {
                nodes.forEach { node ->
                    val shown = node.entry.id in visibleIds
                    if (shown) add(RepertoireLineRow(node.entry, depth))
                    // Children of a filtered-out line keep their own depth so the shape survives.
                    walk(node.children, if (shown) depth + 1 else depth)
                }
            }
            walk(RepertoireLines.forest(entries), 0)
        }
        return RepertoireDetailUi(
            repertoire = repertoire,
            progress = RepertoireLines.progress(repertoire.id, entries),
            entries = entries,
            lines = lines,
            labels = entries.flatMap { it.labels }.distinct().sortedBy { it.lowercase() },
            filter = filter,
        )
    }

    // ------------------------------------------------------------------- dialogs

    fun openCreateDialog() = _state.update { it.copy(dialog = RepertoireDialog.Create) }

    fun openEditDialog() {
        val repertoire = _state.value.detail?.repertoire ?: return
        _state.update { it.copy(dialog = RepertoireDialog.Edit(repertoire)) }
    }

    fun openDeleteDialog() {
        val repertoire = _state.value.detail?.repertoire ?: return
        _state.update { it.copy(dialog = RepertoireDialog.DeleteRepertoire(repertoire)) }
    }

    fun openDeleteEntryDialog(entryId: Long) {
        val entry = _state.value.detail?.entries?.firstOrNull { it.id == entryId } ?: return
        _state.update { it.copy(dialog = RepertoireDialog.DeleteEntry(entry)) }
    }

    fun openMoveEntryDialog(entryId: Long) {
        val entry = _state.value.detail?.entries?.firstOrNull { it.id == entryId } ?: return
        _state.update { it.copy(dialog = RepertoireDialog.MoveEntry(entry)) }
    }

    fun dismissDialog() = _state.update { it.copy(dialog = null) }

    fun createRepertoire(name: String, color: RepertoireColor, category: String, description: String) {
        viewModelScope.launch {
            store.createRepertoire(name, color, category, description)
                .onSuccess { created ->
                    _state.update {
                        it.copy(dialog = null, message = "\"${created.name}\" is ready.")
                    }
                }
                .onFailure { error -> _state.update { it.copy(message = error.readable()) } }
        }
    }

    fun updateRepertoire(name: String, category: String, description: String) {
        val repertoire = _state.value.detail?.repertoire ?: return
        viewModelScope.launch {
            store.updateRepertoire(repertoire.id, name, category, description)
                .onSuccess {
                    _state.update { it.copy(dialog = null, message = "Repertoire updated.") }
                    openRepertoire(repertoire.id)
                }
                .onFailure { error -> _state.update { it.copy(message = error.readable()) } }
        }
    }

    fun setDefaultRepertoire(id: Long) {
        viewModelScope.launch {
            store.setDefaultRepertoire(id)
                .onSuccess { _state.update { it.copy(message = "Default repertoire changed.") } }
                .onFailure { error -> _state.update { it.copy(message = error.readable()) } }
            if (_state.value.detail?.repertoire?.id == id) openRepertoire(id)
        }
    }

    fun deleteRepertoire() {
        val repertoire = _state.value.detail?.repertoire ?: return
        viewModelScope.launch {
            store.deleteRepertoire(repertoire.id)
                .onSuccess {
                    _state.update {
                        it.copy(
                            dialog = null,
                            detail = null,
                            review = null,
                            message = "\"${repertoire.name}\" was deleted.",
                        )
                    }
                }
                .onFailure { error -> _state.update { it.copy(message = error.readable()) } }
        }
    }

    fun deleteEntry() {
        val dialog = _state.value.dialog as? RepertoireDialog.DeleteEntry ?: return
        viewModelScope.launch {
            store.deleteEntry(dialog.entry.id)
                .onSuccess {
                    _state.update { current ->
                        current.copy(
                            dialog = null,
                            review = current.review?.takeIf { it.entry.id != dialog.entry.id },
                            message = "\"${dialog.entry.name}\" was removed.",
                        )
                    }
                    refreshDetail()
                }
                .onFailure { error -> _state.update { it.copy(message = error.readable()) } }
        }
    }

    fun moveEntry(targetRepertoireId: Long) {
        val dialog = _state.value.dialog as? RepertoireDialog.MoveEntry ?: return
        viewModelScope.launch {
            store.moveEntry(dialog.entry.id, targetRepertoireId)
                .onSuccess { outcome ->
                    val target = _state.value.rows.firstOrNull { it.repertoire.id == targetRepertoireId }
                    val moved = outcome is SaveEntryOutcome.Saved
                    val text = if (moved) {
                        "Moved to \"${target?.repertoire?.name ?: "the other repertoire"}\"."
                    } else {
                        "That line is already in the target repertoire, so it stayed here."
                    }
                    _state.update { current ->
                        current.copy(
                            dialog = null,
                            review = if (moved) null else current.review,
                            message = text,
                        )
                    }
                    refreshDetail()
                }
                .onFailure { error -> _state.update { it.copy(message = error.readable()) } }
        }
    }

    // -------------------------------------------------------------------- review

    fun openReview(entryId: Long) {
        val detail = _state.value.detail ?: return
        val entry = detail.entries.firstOrNull { it.id == entryId } ?: return
        reviewHistory.clear()
        reviewFuture.clear()
        _state.update {
            it.copy(
                review = RepertoireReviewUi(
                    entry = entry,
                    position = null,
                    lineUci = emptyList(),
                    lineSan = "",
                    flipped = detail.repertoire.color == RepertoireColor.BLACK,
                    notesDraft = entry.notes.orEmpty(),
                    labelsDraft = entry.labels.joinToString(", "),
                ),
            )
        }
        loadReviewLine(entry, emptyList())
    }

    fun closeReview() {
        reviewJob?.cancel()
        _state.update { it.copy(review = null) }
        refreshDetail()
    }

    fun reviewForward() {
        val review = _state.value.review ?: return
        val next = review.entry.uciMoves.getOrNull(review.lineUci.size) ?: return
        reviewHistory.addLast(review.lineUci)
        reviewFuture.clear()
        loadReviewLine(review.entry, review.lineUci + next)
    }

    fun reviewBack() {
        val review = _state.value.review ?: return
        if (review.lineUci.isEmpty()) return
        reviewFuture.addFirst(review.lineUci)
        reviewHistory.removeLastOrNull()
        loadReviewLine(review.entry, review.lineUci.dropLast(1))
    }

    fun reviewRedo() {
        val review = _state.value.review ?: return
        val next = reviewFuture.removeFirstOrNull() ?: return
        reviewHistory.addLast(review.lineUci)
        loadReviewLine(review.entry, next)
    }

    fun reviewReset() = _state.value.review?.let { loadReviewLine(it.entry, emptyList()) }

    fun reviewFlip() {
        _state.update { current ->
            val review = current.review ?: return@update current
            current.copy(review = review.copy(flipped = !review.flipped))
        }
    }

    /** Tapping the board in review plays the move if it is legal, so a line can be walked on. */
    fun onReviewSquareClick(square: String) {
        val review = _state.value.review ?: return
        val position = review.position ?: return
        val selected = review.selectedSquare
        if (selected == null) {
            val moves = position.legalMoves.filter { it.fromSquare == square }
            _state.update { current ->
                current.copy(
                    review = review.copy(
                        selectedSquare = if (moves.isEmpty()) null else square,
                        legalDestinations = moves.map { it.toSquare }.toSet(),
                    ),
                )
            }
            return
        }
        if (selected == square) {
            _state.update { current ->
                current.copy(review = review.copy(selectedSquare = null, legalDestinations = emptySet()))
            }
            return
        }
        val move = position.legalMoves.firstOrNull { it.fromSquare == selected && it.toSquare == square }
        if (move == null) {
            _state.update { current ->
                current.copy(review = review.copy(selectedSquare = null, legalDestinations = emptySet()))
            }
            onReviewSquareClick(square)
            return
        }
        reviewHistory.addLast(review.lineUci)
        reviewFuture.clear()
        loadReviewLine(review.entry, review.lineUci + move.uci)
    }

    fun onReviewNotesChange(text: String) {
        _state.update { current ->
            val review = current.review ?: return@update current
            current.copy(review = review.copy(notesDraft = text))
        }
    }

    fun onReviewLabelsChange(text: String) {
        _state.update { current ->
            val review = current.review ?: return@update current
            current.copy(review = review.copy(labelsDraft = text))
        }
    }

    fun saveReviewDetails() {
        val review = _state.value.review ?: return
        viewModelScope.launch {
            store.updateEntry(
                id = review.entry.id,
                notes = review.notesDraft,
                labels = RepertoireLines.parseLabelInput(review.labelsDraft),
            )
                .onSuccess { _state.update { it.copy(message = "Line saved.") } }
                .onFailure { error -> _state.update { it.copy(message = error.readable()) } }
            reloadReviewEntry(review.entry.id)
            refreshDetail()
        }
    }

    fun toggleFavourite(entryId: Long) {
        val detail = _state.value.detail ?: return
        val entry = detail.entries.firstOrNull { it.id == entryId } ?: return
        viewModelScope.launch {
            store.updateEntry(entryId, favourite = !entry.isFavourite)
                .onFailure { error -> _state.update { it.copy(message = error.readable()) } }
            reloadReviewEntry(entryId)
            refreshDetail()
        }
    }

    fun setStudyState(entryId: Long, state: StudyState) {
        viewModelScope.launch {
            val result = if (state == StudyState.NOT_STUDIED) {
                store.resetStudy(entryId)
            } else {
                store.recordStudy(entryId, state, clock())
            }
            result.onFailure { error -> _state.update { it.copy(message = error.readable()) } }
            reloadReviewEntry(entryId)
            refreshDetail()
        }
    }

    private suspend fun reloadReviewEntry(entryId: Long) {
        val refreshed = store.entry(entryId)
        _state.update { current ->
            val review = current.review ?: return@update current
            if (review.entry.id != entryId || refreshed == null) {
                current
            } else {
                current.copy(
                    review = review.copy(
                        entry = refreshed,
                        notesDraft = refreshed.notes.orEmpty(),
                        labelsDraft = refreshed.labels.joinToString(", "),
                    ),
                )
            }
        }
    }

    private fun loadReviewLine(entry: RepertoireEntry, line: List<String>) {
        reviewJob?.cancel()
        reviewJob = viewModelScope.launch {
            val replay = chessCore.replayGameLine(initialFen = entry.initialFen, movesUci = line)
            val game = replay.getOrNull()
            if (game == null) {
                _state.update { current ->
                    val review = current.review ?: return@update current
                    current.copy(
                        review = review.copy(error = "That line could not be shown on the board."),
                    )
                }
                return@launch
            }
            _state.update { current ->
                val review = current.review ?: return@update current
                current.copy(
                    review = review.copy(
                        position = game.currentPosition,
                        lineUci = line,
                        lineSan = formatSanLine(
                            sanMoves = game.appliedMoves.map { it.san },
                            startingFullMove = 1,
                            whiteToMove = true,
                        ),
                        selectedSquare = null,
                        legalDestinations = emptySet(),
                        canGoBack = line.isNotEmpty(),
                        canGoForward = reviewFuture.isNotEmpty(),
                        error = null,
                    ),
                )
            }
        }
    }

    private fun refreshDetail() {
        val id = _state.value.detail?.repertoire?.id ?: return
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            val repertoire = store.repertoire(id) ?: return@launch
            val entries = store.entries(id)
            _state.update { current ->
                current.copy(
                    detail = buildDetail(repertoire, entries, current.detail?.filter ?: LineFilter()),
                )
            }
        }
    }

    // -------------------------------------------------------------------- editor

    fun openEditor() {
        val detail = _state.value.detail ?: return
        editorHistory.clear()
        editorFuture.clear()
        _state.update {
            it.copy(
                editor = LineEditorUi(
                    repertoireId = detail.repertoire.id,
                    position = null,
                    lineUci = emptyList(),
                    lineSan = "",
                    flipped = detail.repertoire.color == RepertoireColor.BLACK,
                ),
            )
        }
        loadEditorLine(startFen = null, line = emptyList())
    }

    fun closeEditor() {
        editorJob?.cancel()
        _state.update { it.copy(editor = null) }
    }

    fun onEditorNameChange(text: String) = updateEditor { it.copy(name = text) }

    fun onEditorNotesChange(text: String) = updateEditor { it.copy(notes = text) }

    fun onEditorLabelsChange(text: String) = updateEditor { it.copy(labels = text) }

    fun onEditorFenChange(text: String) = updateEditor { it.copy(fenInput = text, fenError = null) }

    /**
     * Starts the line from a typed position. The FEN is checked by the core, not by this class, so
     * a position the board cannot show is refused before any move is entered.
     */
    fun applyEditorFen() {
        val editor = _state.value.editor ?: return
        val fen = editor.fenInput.trim()
        if (fen.isEmpty()) {
            editorHistory.clear()
            editorFuture.clear()
            updateEditor { it.copy(startFen = null, fenError = null) }
            loadEditorLine(startFen = null, line = emptyList())
            return
        }
        editorJob?.cancel()
        editorJob = viewModelScope.launch {
            val position = chessCore.inspectPosition(fen)
            val snapshot = position.getOrNull()
            if (snapshot == null) {
                updateEditor {
                    it.copy(fenError = "That position could not be read. Check the FEN and try again.")
                }
                return@launch
            }
            editorHistory.clear()
            editorFuture.clear()
            updateEditor { it.copy(startFen = snapshot.fen, fenError = null) }
            loadEditorLine(startFen = snapshot.fen, line = emptyList())
        }
    }

    fun editorBack() {
        val editor = _state.value.editor ?: return
        if (editor.lineUci.isEmpty()) return
        editorFuture.addFirst(editor.lineUci)
        editorHistory.removeLastOrNull()
        loadEditorLine(editor.startFen, editor.lineUci.dropLast(1))
    }

    fun editorRedo() {
        val editor = _state.value.editor ?: return
        val next = editorFuture.removeFirstOrNull() ?: return
        editorHistory.addLast(editor.lineUci)
        loadEditorLine(editor.startFen, next)
    }

    fun editorReset() {
        val editor = _state.value.editor ?: return
        editorHistory.clear()
        editorFuture.clear()
        loadEditorLine(editor.startFen, emptyList())
    }

    fun editorFlip() = updateEditor { it.copy(flipped = !it.flipped) }

    fun onEditorSquareClick(square: String) {
        val editor = _state.value.editor ?: return
        val position = editor.position ?: return
        val selected = editor.selectedSquare
        if (selected == null) {
            val moves = position.legalMoves.filter { it.fromSquare == square }
            updateEditor {
                it.copy(
                    selectedSquare = if (moves.isEmpty()) null else square,
                    legalDestinations = moves.map { move -> move.toSquare }.toSet(),
                )
            }
            return
        }
        if (selected == square) {
            updateEditor { it.copy(selectedSquare = null, legalDestinations = emptySet()) }
            return
        }
        val move = position.legalMoves.firstOrNull { it.fromSquare == selected && it.toSquare == square }
        if (move == null) {
            updateEditor { it.copy(selectedSquare = null, legalDestinations = emptySet()) }
            onEditorSquareClick(square)
            return
        }
        editorHistory.addLast(editor.lineUci)
        editorFuture.clear()
        loadEditorLine(editor.startFen, editor.lineUci + move.uci)
    }

    /**
     * Saves the typed line. The keys come from the replayed positions: the last move's position
     * and the one before it, which is what the tree uses to attach the line to its parent.
     */
    fun saveEditorLine() {
        val editor = _state.value.editor ?: return
        val name = editor.name.trim()
        if (name.isEmpty()) {
            updateEditor { it.copy(error = "Give the line a name.") }
            return
        }
        if (editor.lineUci.isEmpty()) {
            updateEditor { it.copy(error = "Play at least one move before saving.") }
            return
        }
        editorJob?.cancel()
        editorJob = viewModelScope.launch {
            val replay = chessCore.replayGameLine(initialFen = editor.startFen, movesUci = editor.lineUci)
            val game = replay.getOrNull()
            if (game == null) {
                updateEditor { it.copy(error = "That line is not legal, so it was not saved.") }
                return@launch
            }
            val finalKey = PositionKeys.of(game.currentPosition.fen)
            val parentKey = if (game.appliedMoves.size > 1) {
                PositionKeys.of(game.appliedMoves[game.appliedMoves.size - 2].positionAfter.fen)
            } else {
                PositionKeys.of(game.initialFen)
            }
            if (finalKey == null || parentKey == null) {
                updateEditor { it.copy(error = "That line could not be saved.") }
                return@launch
            }
            store.saveCustomLine(
                repertoireId = editor.repertoireId,
                name = name,
                initialFen = editor.startFen,
                uciMoves = editor.lineUci,
                posKey = finalKey,
                parentKey = parentKey,
                notes = editor.notes,
                labels = RepertoireLines.parseLabelInput(editor.labels),
            )
                .onSuccess { outcome ->
                    val text = when (outcome) {
                        is SaveEntryOutcome.Saved -> "\"$name\" saved."
                        is SaveEntryOutcome.Duplicate -> "That line is already in this repertoire."
                    }
                    _state.update { it.copy(editor = null, message = text) }
                    refreshDetail()
                }
                .onFailure { error ->
                    updateEditor { it.copy(error = error.readable()) }
                }
        }
    }

    private fun loadEditorLine(startFen: String?, line: List<String>) {
        editorJob?.cancel()
        editorJob = viewModelScope.launch {
            val replay = chessCore.replayGameLine(initialFen = startFen, movesUci = line)
            val game = replay.getOrNull()
            if (game == null) {
                updateEditor { it.copy(error = "That line could not be shown on the board.") }
                return@launch
            }
            updateEditor {
                it.copy(
                    position = game.currentPosition,
                    lineUci = line,
                    lineSan = formatSanLine(
                        sanMoves = game.appliedMoves.map { move -> move.san },
                        startingFullMove = 1,
                        whiteToMove = true,
                    ),
                    selectedSquare = null,
                    legalDestinations = emptySet(),
                    canGoBack = line.isNotEmpty(),
                    canGoForward = editorFuture.isNotEmpty(),
                    error = null,
                )
            }
        }
    }

    private fun updateEditor(transform: (LineEditorUi) -> LineEditorUi) {
        _state.update { current ->
            val editor = current.editor ?: return@update current
            current.copy(editor = transform(editor))
        }
    }

    // ------------------------------------------------------------------- compare

    fun openCompare() {
        val detail = _state.value.detail ?: return
        _state.update {
            it.copy(
                compare = CompareUi(
                    repertoireId = detail.repertoire.id,
                    repertoireName = detail.repertoire.name,
                ),
            )
        }
        gamesJob?.cancel()
        gamesJob = viewModelScope.launch {
            val list = runCatching { games.observeSavedGames().first() }
                .getOrElse { error ->
                    Log.w(TAG, "Could not read the saved games", error)
                    emptyList()
                }
            _state.update { current ->
                val compare = current.compare ?: return@update current
                current.copy(compare = compare.copy(games = list, loadingGames = false))
            }
        }
    }

    fun closeCompare() {
        gamesJob?.cancel()
        compareJob?.cancel()
        _state.update { it.copy(compare = null) }
    }

    /**
     * Replays the chosen game and asks the saved lines where it stopped following them. The
     * played and prepared moves are turned into SAN by the core's replay, so the card reads like
     * the rest of the app.
     */
    fun compareGame(gameId: String) {
        val detail = _state.value.detail ?: return
        compareJob?.cancel()
        compareJob = viewModelScope.launch {
            val snapshot = runCatching { games.getGame(gameId) }.getOrNull()
            if (snapshot == null) {
                _state.update { current ->
                    val compare = current.compare ?: return@update current
                    current.copy(compare = compare.copy(error = "That game could not be loaded."))
                }
                return@launch
            }
            val moves = snapshot.moves.sortedBy { it.plyIndex }.map { it.uci }
            val entries = store.entries(detail.repertoire.id)
            val comparison = RepertoireLines.compareGame(moves, entries)
            val replay = chessCore.replayGameLine(initialFen = snapshot.initialFen, movesUci = moves)
                .getOrNull()
            val leftAt = comparison.leftAtPly
            val playedSan = leftAt?.let { index -> replay?.appliedMoves?.getOrNull(index)?.san }
            // Each prepared move is played on the position the game reached, so its SAN comes
            // from the core like every other move in the app.
            val prefix = moves.take(leftAt ?: 0)
            val preparedSan = comparison.repertoireMoves.map { uci ->
                chessCore.replayGameLine(snapshot.initialFen, prefix + uci)
                    .getOrNull()?.appliedMoves?.lastOrNull()?.san ?: uci
            }
            val label = listOf(snapshot.whitePlayerName, snapshot.blackPlayerName)
                .filter { it.isNotBlank() }
                .joinToString(" vs ")
                .ifBlank { "Saved game" }
            _state.update { current ->
                val compare = current.compare ?: return@update current
                current.copy(
                    compare = compare.copy(
                        result = CompareResultUi(
                            gameLabel = label,
                            comparison = comparison,
                            playedSan = playedSan,
                            preparedSan = preparedSan,
                        ),
                        error = null,
                    ),
                )
            }
        }
    }

    private fun Throwable.readable(): String =
        message?.takeIf { it.isNotBlank() } ?: "That did not work. Try again."

    private companion object {
        const val TAG = "RepertoireViewModel"
    }
}
