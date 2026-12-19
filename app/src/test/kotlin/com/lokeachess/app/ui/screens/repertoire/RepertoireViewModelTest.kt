package com.lokeachess.app.ui.screens.repertoire

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.app.ui.screens.openings.FixtureChessGateway
import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.chess.game.MoveRecord
import com.lokeachess.core.chess.game.PersistedGameSnapshot
import com.lokeachess.core.chess.repertoire.RepertoireColor
import com.lokeachess.core.chess.repertoire.RepertoireEntryKind
import com.lokeachess.core.chess.repertoire.PreparationProgress
import com.lokeachess.core.chess.repertoire.Repertoire
import com.lokeachess.core.chess.repertoire.RepertoireEntry
import com.lokeachess.core.chess.repertoire.RepertoireStore
import com.lokeachess.core.chess.repertoire.SaveEntryOutcome
import com.lokeachess.core.chess.repertoire.StudyEvent
import com.lokeachess.core.chess.repertoire.StudyState
import com.lokeachess.core.database.LokeachessDatabase
import com.lokeachess.core.database.LokeachessMigrations
import com.lokeachess.core.database.RoomGamePersistenceStore
import com.lokeachess.core.database.repertoire.RoomRepertoireStore
import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Before
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The repertoire view model against a real Room database and the fixture chess gateway: the
 * overview, the detail tree, the review board, the editor, the comparison and the dialogs are
 * all driven the way the screens drive them, so what is asserted is what the player sees.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepertoireViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var database: LokeachessDatabase
    private lateinit var trackedStore: TrackedRepertoireStore
    private lateinit var store: RoomRepertoireStore
    private lateinit var games: RoomGamePersistenceStore
    private lateinit var viewModel: RepertoireViewModel
    private var now = 5_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, LokeachessDatabase::class.java)
            .addMigrations(*LokeachessMigrations.ALL)
            .allowMainThreadQueries()
            .build()
        store = RoomRepertoireStore(database.repertoireDao(), clock = { now })
        trackedStore = TrackedRepertoireStore(store)
        games = RoomGamePersistenceStore(database.gameDao())
        viewModel = RepertoireViewModel(
            store = trackedStore,
            chessCore = FixtureChessGateway(),
            games = games,
            clock = { now },
        )
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    // ---------------------------------------------------------------- overview

    @Test
    fun theOverviewListsEveryRepertoireWithItsCounts() = runTest(dispatcher) {
        val white = store.createRepertoire("White main", RepertoireColor.WHITE).getOrThrow()
        store.createRepertoire("Black main", RepertoireColor.BLACK).getOrThrow()
        store.saveCatalogOpening(white.id, sicilian()).getOrThrow()
        settle()

        val state = viewModel.state.value

        assertFalse(state.isLoading)
        assertEquals(listOf("Black main", "White main"), state.rows.map { it.repertoire.name })
        val whiteRow = state.rows.first { it.repertoire.name == "White main" }
        val blackRow = state.rows.first { it.repertoire.name == "Black main" }
        assertEquals(1, whiteRow.progress.totalEntries)
        assertEquals(0, blackRow.progress.totalEntries)
        assertTrue(state.rows.all { it.repertoire.isDefault })
    }

    @Test
    fun creatingARepertoireClosesTheDialogAndShowsIt() = runTest(dispatcher) {
        viewModel.openCreateDialog()
        assertNotNull(viewModel.state.value.dialog)

        viewModel.createRepertoire("Sicilian", RepertoireColor.BLACK, "Tournament", "Sharp lines")
        settle()

        val state = viewModel.state.value
        assertNull(state.dialog)
        assertEquals("\"Sicilian\" is ready.", state.message)
        assertEquals(1, state.rows.size)
        assertEquals(RepertoireColor.BLACK, state.rows.single().repertoire.color)
        assertEquals("Tournament", state.rows.single().repertoire.category)
    }

    @Test
    fun aDuplicateNameIsReportedInPlainWords() = runTest(dispatcher) {
        viewModel.createRepertoire("Sicilian", RepertoireColor.WHITE, "", "")
        settle()

        viewModel.createRepertoire("sicilian", RepertoireColor.BLACK, "", "")
        settle()

        assertEquals(1, viewModel.state.value.rows.size)
        assertTrue(viewModel.state.value.message!!.contains("already", ignoreCase = true))
    }

    // ------------------------------------------------------------------ detail

    @Test
    fun openingARepertoireShowsItsLinesAsATree() = runTest(dispatcher) {
        val white = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        store.saveCatalogOpening(white.id, sicilian()).getOrThrow()
        store.saveCatalogOpening(white.id, sicilianNajdorf()).getOrThrow()
        settle()

        viewModel.openRepertoire(white.id)
        advanceUntilIdle()
        settle()

        val detail = viewModel.state.value.detail!!
        assertEquals("White", detail.repertoire.name)
        assertEquals(2, detail.entries.size)
        assertEquals(listOf(0, 1), detail.lines.map { it.depth })
        assertEquals(2, detail.progress.totalEntries)
        assertEquals(2, detail.progress.catalogEntries)
        assertTrue(detail.lines.map { it.entry.name }.any { it.contains("Najdorf") })
    }

    @Test
    fun theFiltersNarrowTheLinesAndCanBeCleared() = runTest(dispatcher) {
        val white = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val entry = (
            store.saveCatalogOpening(white.id, sicilian()).getOrThrow() as SaveEntryOutcome.Saved
            ).entry
        store.saveCatalogOpening(white.id, sicilianNajdorf()).getOrThrow()
        store.updateEntry(entry.id, labels = listOf("sharp"), favourite = true).getOrThrow()
        settle()
        viewModel.openRepertoire(white.id)
        settle()

        viewModel.toggleFavouritesOnly()
        assertEquals(1, viewModel.state.value.detail!!.lines.size)

        viewModel.toggleFavouritesOnly()
        viewModel.selectLabel("sharp")
        assertEquals(1, viewModel.state.value.detail!!.lines.size)

        viewModel.selectLabel("sharp")
        viewModel.selectState(StudyState.CONFIDENT)
        assertEquals(0, viewModel.state.value.detail!!.lines.size)
        assertTrue(viewModel.state.value.detail!!.filterMatchedNothing)

        viewModel.selectState(StudyState.CONFIDENT)
        viewModel.onFilterQuery("Najdorf")
        assertEquals(1, viewModel.state.value.detail!!.lines.size)
        assertTrue(viewModel.state.value.detail!!.lines.single().entry.name.contains("Najdorf"))
    }

    // ------------------------------------------------------------------ review

    @Test
    fun reviewingALineWalksItForwardAndBackOnTheBoard() = runTest(dispatcher) {
        val (repertoire, entry) = savedLine()
        viewModel.openRepertoire(repertoire)
        settle()

        viewModel.openReview(entry)
        settle()
        val start = viewModel.state.value.review!!
        assertEquals(0, start.lineUci.size)
        assertEquals("", start.lineSan)
        assertTrue(start.canGoBack.not())
        assertNotNull(start.position)

        viewModel.reviewForward()
        settle()
        val afterOne = viewModel.state.value.review!!
        assertEquals(listOf("e2e4"), afterOne.lineUci)
        assertEquals("1. e4", afterOne.lineSan)

        viewModel.reviewForward()
        settle()
        viewModel.reviewForward()
        settle()
        assertEquals(listOf("e2e4", "c7c5", "g1f3"), viewModel.state.value.review!!.lineUci)
        assertEquals("1. e4 c5 2. Nf3", viewModel.state.value.review!!.lineSan)

        viewModel.reviewBack()
        settle()
        assertEquals(listOf("e2e4", "c7c5"), viewModel.state.value.review!!.lineUci)

        viewModel.reviewReset()
        settle()
        assertTrue(viewModel.state.value.review!!.lineUci.isEmpty())
    }

    @Test
    fun tappingTheBoardInReviewPlaysALegalMove() = runTest(dispatcher) {
        val (repertoire, entry) = savedLine()
        viewModel.openRepertoire(repertoire)
        settle()
        viewModel.openReview(entry)
        settle()

        viewModel.onReviewSquareClick("e2")
        assertEquals("e2", viewModel.state.value.review!!.selectedSquare)
        assertTrue(viewModel.state.value.review!!.legalDestinations.contains("e4"))

        viewModel.onReviewSquareClick("e4")
        settle()
        assertEquals(listOf("e2e4"), viewModel.state.value.review!!.lineUci)
    }

    @Test
    fun markingALineConfidentRecordsTheStudyAndTheCounts() = runTest(dispatcher) {
        val (repertoire, entry) = savedLine()
        viewModel.openRepertoire(repertoire)
        settle()
        viewModel.openReview(entry)
        settle()

        viewModel.setStudyState(entry, StudyState.CONFIDENT)
        settle()

        val review = viewModel.state.value.review!!
        assertEquals(StudyState.CONFIDENT, review.entry.studyState)
        assertEquals(1, review.entry.studiedCount)
        assertEquals(now, review.entry.lastStudiedAtEpochMs)
        val detail = viewModel.state.value.detail!!
        assertEquals(1, detail.progress.studiedEntries)
        assertEquals(1, detail.progress.byState[StudyState.CONFIDENT])
        assertEquals(100, detail.progress.studiedPercent)
        assertEquals(1, store.studyEvents(entry).size)
    }

    @Test
    fun resettingAStudiedLineClearsItWithoutLosingTheHistory() = runTest(dispatcher) {
        val (repertoire, entry) = savedLine()
        viewModel.setStudyState(entry, StudyState.LEARNING)
        settle()

        viewModel.setStudyState(entry, StudyState.NOT_STUDIED)
        settle()

        val refreshed = store.entry(entry)!!
        assertEquals(StudyState.NOT_STUDIED, refreshed.studyState)
        assertEquals(0, refreshed.studiedCount)
        assertEquals(1, store.studyEvents(entry).size)
    }

    @Test
    fun notesAndLabelsAreSavedFromTheReview() = runTest(dispatcher) {
        val (repertoire, entry) = savedLine()
        viewModel.openRepertoire(repertoire)
        settle()
        viewModel.openReview(entry)
        settle()

        viewModel.onReviewNotesChange("  Play Nf3 first  ")
        viewModel.onReviewLabelsChange("Sharp, main line, sharp")
        viewModel.saveReviewDetails()
        settle()

        val review = viewModel.state.value.review!!
        assertEquals("Play Nf3 first", review.notesDraft)
        assertEquals(listOf("Sharp", "main line"), review.entry.labels)
        assertEquals("Play Nf3 first", review.entry.notes)
        assertEquals("Line saved.", viewModel.state.value.message)
    }

    @Test
    fun aFavouriteIsToggledFromTheList() = runTest(dispatcher) {
        val (repertoire, entry) = savedLine()
        viewModel.openRepertoire(repertoire)
        settle()

        viewModel.toggleFavourite(entry)
        settle()

        assertTrue(store.entry(entry)!!.isFavourite)
        assertEquals(1, viewModel.state.value.detail!!.progress.favouriteEntries)
    }

    @Test
    fun deletingALineAsksFirstAndThenRemovesIt() = runTest(dispatcher) {
        val (repertoire, entry) = savedLine()
        viewModel.openRepertoire(repertoire)
        settle()

        viewModel.openDeleteEntryDialog(entry)
        assertTrue(viewModel.state.value.dialog is RepertoireDialog.DeleteEntry)
        assertNotNull(store.entry(entry))

        viewModel.deleteEntry()
        settle()

        assertNull(store.entry(entry))
        assertTrue(viewModel.state.value.detail!!.lines.isEmpty())
        assertTrue(viewModel.state.value.message!!.endsWith("was removed."))
    }

    @Test
    fun movingALineTakesItOutOfTheFirstRepertoire() = runTest(dispatcher) {
        val (repertoire, entry) = savedLine()
        val black = store.createRepertoire("Black", RepertoireColor.BLACK).getOrThrow()
        settle()
        viewModel.openRepertoire(repertoire)
        settle()

        viewModel.openMoveEntryDialog(entry)
        viewModel.moveEntry(black.id)
        settle()

        assertNull(viewModel.state.value.dialog)
        assertEquals(black.id, store.entry(entry)!!.repertoireId)
        assertTrue(viewModel.state.value.detail!!.lines.isEmpty())
    }

    // ------------------------------------------------------------------ editor

    @Test
    fun theEditorSavesACustomLineAndReturnsToTheRepertoire() = runTest(dispatcher) {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        settle()
        viewModel.openRepertoire(repertoire.id)
        settle()

        viewModel.openEditor()
        settle()
        assertEquals(RepertoireColor.WHITE, viewModel.state.value.detail!!.repertoire.color)
        viewModel.onEditorSquareClick("e2")
        viewModel.onEditorSquareClick("e4")
        settle()
        viewModel.onEditorNameChange("My e4")
        viewModel.onEditorNotesChange("Keep it simple")
        viewModel.onEditorLabelsChange("main")
        viewModel.saveEditorLine()
        settle()

        assertNull(viewModel.state.value.editor)
        val saved = viewModel.state.value.detail!!.entries.single()
        assertEquals("My e4", saved.name)
        assertEquals(RepertoireEntryKind.CUSTOM, saved.kind)
        assertEquals(listOf("e2e4"), saved.uciMoves)
        assertEquals("Keep it simple", saved.notes)
        assertEquals(listOf("main"), saved.labels)
        assertEquals("\"My e4\" saved.", viewModel.state.value.message)
    }

    @Test
    fun theEditorNeedsANameAndAMove() = runTest(dispatcher) {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        settle()
        viewModel.openRepertoire(repertoire.id)
        settle()
        viewModel.openEditor()
        settle()

        viewModel.onEditorSquareClick("e2")
        viewModel.onEditorSquareClick("e4")
        settle()
        viewModel.saveEditorLine()
        assertEquals("Give the line a name.", viewModel.state.value.editor!!.error)
        assertTrue(store.entries(repertoire.id).isEmpty())

        viewModel.onEditorNameChange("Named")
        viewModel.editorReset()
        settle()
        viewModel.saveEditorLine()
        assertEquals("Play at least one move before saving.", viewModel.state.value.editor!!.error)
        assertTrue(store.entries(repertoire.id).isEmpty())
    }

    @Test
    fun aLineAlreadyInTheRepertoireIsNotSavedTwice() = runTest(dispatcher) {
        val (repertoire, _) = savedLine()
        viewModel.openRepertoire(repertoire)
        settle()
        viewModel.openEditor()
        settle()
        viewModel.onEditorSquareClick("e2")
        viewModel.onEditorSquareClick("e4")
        settle()
        viewModel.onEditorNameChange("My e4")
        viewModel.saveEditorLine()
        settle()

        viewModel.openEditor()
        settle()
        viewModel.onEditorSquareClick("e2")
        viewModel.onEditorSquareClick("e4")
        settle()
        viewModel.onEditorNameChange("My e4 again")
        viewModel.saveEditorLine()
        settle()

        assertEquals(1, store.entries(repertoire).count { it.name.startsWith("My e4") })
        assertTrue(viewModel.state.value.message!!.contains("already"))
    }

    @Test
    fun theEditorKeepsTheTypedStartPosition() = runTest(dispatcher) {
        val repertoire = store.createRepertoire("Black", RepertoireColor.BLACK).getOrThrow()
        settle()
        viewModel.openRepertoire(repertoire.id)
        settle()
        viewModel.openEditor()
        settle()

        val fen = "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 0 1"
        viewModel.onEditorFenChange(fen)
        viewModel.applyEditorFen()
        settle()
        assertEquals(fen, viewModel.state.value.editor!!.startFen)

        viewModel.onEditorSquareClick("d2")
        viewModel.onEditorSquareClick("d4")
        settle()
        viewModel.onEditorNameChange("From a position")
        viewModel.saveEditorLine()
        settle()

        val saved = store.entries(repertoire.id).single()
        assertEquals(fen, saved.initialFen)
        assertEquals(listOf("d2d4"), saved.uciMoves)
    }

    // --------------------------------------------------------------- compare

    @Test
    fun compareFindsWhereAGameLeftTheRepertoire() = runTest(dispatcher) {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        store.saveCatalogOpening(repertoire.id, sicilianNajdorf()).getOrThrow()
        saveGame("g-1", adamsLine)
        settle()
        viewModel.openRepertoire(repertoire.id)
        settle()
        viewModel.openCompare()
        settle()

        val compare = viewModel.state.value.compare!!
        assertFalse(compare.loadingGames)
        assertEquals(1, compare.games.size)

        viewModel.compareGame("g-1")
        settle()

        val result = viewModel.state.value.compare!!.result!!
        assertEquals(10, result.comparison.leftAtPly)
        assertEquals("h3", result.playedSan)
        assertFalse(result.comparison.stayedInRepertoire)
        assertTrue(result.gameLabel.contains("Alice"))
    }

    @Test
    fun compareSaysWhenAGameStayedInsideTheRepertoire() = runTest(dispatcher) {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        store.saveCatalogOpening(repertoire.id, sicilian()).getOrThrow()
        saveGame("g-2", listOf("e2e4", "c7c5"))
        settle()
        viewModel.openRepertoire(repertoire.id)
        settle()
        viewModel.openCompare()
        settle()

        viewModel.compareGame("g-2")
        settle()

        val result = viewModel.state.value.compare!!.result!!
        assertTrue(result.comparison.stayedInRepertoire)
        assertNull(result.comparison.leftAtPly)
    }

    // ------------------------------------------------------------ navigation

    @Test
    fun backUnwindsTheReviewAndThenTheDetail() = runTest(dispatcher) {
        val (repertoire, entry) = savedLine()
        viewModel.openRepertoire(repertoire)
        settle()
        viewModel.openReview(entry)
        settle()
        assertTrue(viewModel.state.value.canNavigateBack)

        viewModel.navigateBack()
        assertNull(viewModel.state.value.review)
        assertNotNull(viewModel.state.value.detail)

        viewModel.navigateBack()
        assertNull(viewModel.state.value.detail)
        assertFalse(viewModel.state.value.canNavigateBack)
    }

    @Test
    fun deletingARepertoireReturnsToTheList() = runTest(dispatcher) {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        settle()
        viewModel.openRepertoire(repertoire.id)
        viewModel.openDeleteDialog()
        settle()

        viewModel.deleteRepertoire()
        settle()

        assertNull(viewModel.state.value.detail)
        assertTrue(viewModel.state.value.rows.isEmpty())
        assertEquals("\"White\" was deleted.", viewModel.state.value.message)
    }

    // --------------------------------------------------------------- helpers
    /**
     * Waits until the view model's state stops changing. The database work runs on its own
     * threads, so the test waits for the screen to settle instead of guessing when the work is
     * done: every action starts its coroutine before it returns, and the state it publishes is
     * what the screen renders.
     */
    /** Runs what the app posted to the main looper, where Robolectric keeps it queued. */
    private fun idleMainLooper() {
        try {
            shadowOf(Looper.getMainLooper()).idle()
        } catch (_: UnsupportedOperationException) {
            // Only the main thread may drain the looper; a call from anywhere else is a no-op.
        }
    }

    private fun TestScope.settle() {
        var previous: RepertoireUiState? = null
        var stableChecks = 0
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            advanceUntilIdle()
            idleMainLooper()
            val current = viewModel.state.value
            val quiet = trackedStore.inFlight.get() == 0
            if (quiet && current === previous) {
                if (++stableChecks >= 4) return
            } else {
                stableChecks = 0
                previous = current
            }
            Thread.sleep(2)
        }
    }


    /** A White repertoire with the ten-ply Najdorf saved, ready for the review tests. */
    private suspend fun savedLine(): Pair<Long, Long> {
        val repertoire = store.createRepertoire("White", RepertoireColor.WHITE).getOrThrow()
        val entry = (
            store.saveCatalogOpening(repertoire.id, sicilianNajdorf()).getOrThrow()
                as SaveEntryOutcome.Saved
            ).entry
        return repertoire.id to entry.id
    }

    private suspend fun saveGame(gameId: String, moves: List<String>) {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        val records = moves.mapIndexed { index, uci ->
            MoveRecord(
                plyIndex = index + 1,
                uci = uci,
                san = uci,
                fenBefore = fen,
                fenAfter = fen,
                movedSide = if (index % 2 == 0) ChessSide.WHITE else ChessSide.BLACK,
                capturedPiece = null,
                promotion = null,
                isCheck = false,
                isCheckmate = false,
                isCastling = false,
                isEnPassant = false,
                whiteRemainingMsBefore = 300_000,
                blackRemainingMsBefore = 300_000,
                whiteRemainingMsAfter = 300_000,
                blackRemainingMsAfter = 300_000,
            )
        }
        games.createGame(
            PersistedGameSnapshot(
                gameId = gameId,
                whitePlayerName = "Alice",
                blackPlayerName = "Bob",
                initialFen = fen,
                currentFen = fen,
                currentPly = moves.size,
                status = GameStatus.ONGOING,
                winner = null,
                drawReason = null,
                clockConfig = ChessClockConfig.RAPID_15_10,
                whiteRemainingMs = 300_000,
                blackRemainingMs = 300_000,
                activeClockSide = null,
                isClockRunning = false,
                createdAtEpochMs = 1_000,
                updatedAtEpochMs = 2_000,
                moves = records,
            ),
        )
    }

    private fun sicilian() = OpeningSummary(
        id = 1,
        eco = "B20",
        ecoVolume = "B",
        family = "Sicilian Defense",
        variation = null,
        name = "Sicilian Defense",
        pgn = "1. e4 c5",
        uciMoves = listOf("e2e4", "c7c5"),
        epd = "epd-1",
        plies = 2,
        posKey = "pos-sicilian",
        parentKey = "pos-e4",
    )

    private fun sicilianNajdorf() = OpeningSummary(
        id = 2,
        eco = "B90",
        ecoVolume = "B",
        family = "Sicilian Defense",
        variation = "Najdorf",
        name = "Sicilian Defense: Najdorf Variation",
        pgn = "1. e4 c5 2. Nf3 d6 3. d4 cxd4 4. Nxd4 Nf6 5. Nc3 a6",
        uciMoves = najdorfLine,
        epd = "epd-2",
        plies = najdorfLine.size,
        posKey = "pos-najdorf",
        parentKey = "pos-sicilian",
    )

    /**
     * The real store, with a count of the calls in progress. The database work finishes on its
     * own threads, so this is what lets a test know the screen has settled.
     */
    private class TrackedRepertoireStore(
        private val delegate: RepertoireStore,
    ) : RepertoireStore by delegate {

        val inFlight = AtomicInteger()

        private suspend fun <T> track(block: suspend () -> T): T {
            inFlight.incrementAndGet()
            try {
                return block()
            } finally {
                inFlight.decrementAndGet()
            }
        }

        override suspend fun createRepertoire(
            name: String,
            color: RepertoireColor,
            category: String?,
            description: String?,
        ): Result<Repertoire> = track { delegate.createRepertoire(name, color, category, description) }

        override suspend fun updateRepertoire(
            id: Long,
            name: String,
            category: String?,
            description: String?,
        ): Result<Unit> = track { delegate.updateRepertoire(id, name, category, description) }

        override suspend fun deleteRepertoire(id: Long): Result<Unit> =
            track { delegate.deleteRepertoire(id) }

        override suspend fun setDefaultRepertoire(id: Long): Result<Unit> =
            track { delegate.setDefaultRepertoire(id) }

        override suspend fun repertoire(id: Long): Repertoire? = track { delegate.repertoire(id) }

        override suspend fun entries(repertoireId: Long): List<RepertoireEntry> =
            track { delegate.entries(repertoireId) }

        override suspend fun entry(entryId: Long): RepertoireEntry? = track { delegate.entry(entryId) }

        override suspend fun saveCatalogOpening(
            repertoireId: Long,
            opening: OpeningSummary,
            notes: String?,
            labels: List<String>,
        ): Result<SaveEntryOutcome> = track {
            delegate.saveCatalogOpening(repertoireId, opening, notes, labels)
        }

        override suspend fun saveCustomLine(
            repertoireId: Long,
            name: String,
            initialFen: String?,
            uciMoves: List<String>,
            posKey: String,
            parentKey: String,
            notes: String?,
            labels: List<String>,
        ): Result<SaveEntryOutcome> = track {
            delegate.saveCustomLine(
                repertoireId = repertoireId,
                name = name,
                initialFen = initialFen,
                uciMoves = uciMoves,
                posKey = posKey,
                parentKey = parentKey,
                notes = notes,
                labels = labels,
            )
        }

        override suspend fun updateEntry(
            id: Long,
            name: String?,
            notes: String?,
            labels: List<String>?,
            favourite: Boolean?,
        ): Result<Unit> = track { delegate.updateEntry(id, name, notes, labels, favourite) }

        override suspend fun deleteEntry(id: Long): Result<Unit> = track { delegate.deleteEntry(id) }

        override suspend fun moveEntry(
            id: Long,
            targetRepertoireId: Long,
        ): Result<SaveEntryOutcome> = track { delegate.moveEntry(id, targetRepertoireId) }

        override suspend fun recordStudy(
            entryId: Long,
            state: StudyState,
            atEpochMs: Long,
        ): Result<Unit> = track { delegate.recordStudy(entryId, state, atEpochMs) }

        override suspend fun resetStudy(entryId: Long): Result<Unit> =
            track { delegate.resetStudy(entryId) }

        override suspend fun studyEvents(entryId: Long): List<StudyEvent> =
            track { delegate.studyEvents(entryId) }

        override suspend fun progress(repertoireId: Long): PreparationProgress =
            track { delegate.progress(repertoireId) }

        override suspend fun progressOfAll(): Map<Long, PreparationProgress> =
            track { delegate.progressOfAll() }
    }

    private companion object {
        val najdorfLine = listOf(
            "e2e4", "c7c5", "g1f3", "d7d6", "d2d4", "c5d4", "f3d4", "g8f6", "b1c3", "a7a6",
        )
        val adamsLine = najdorfLine + "h2h3"
    }
}
