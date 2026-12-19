package com.lokeachess.app.ui.screens.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.app.data.PlaySessionRepository
import com.lokeachess.app.data.ThemePreferencesRepository
import com.lokeachess.core.chess.catalog.CatalogOpeningRecognizer
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.chess.game.MoveRecord
import com.lokeachess.core.database.catalog.SqliteOpeningCatalog
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.stockfish.DifficultyLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The live game surface: a game arriving from the engine must end up named in [GameUiState],
 * without the screen asking for it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GameOpeningTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var engine: FakeChessGameEngine
    private lateinit var catalog: SqliteOpeningCatalog
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        engine = FakeChessGameEngine()
        context = ApplicationProvider.getApplicationContext()
        catalog = SqliteOpeningCatalog(context, ioDispatcher = dispatcher)
    }

    @After
    fun tearDown() {
        catalog.close()
        Dispatchers.resetMain()
    }

    private fun viewModel(): GameViewModel {
        val sessions = PlaySessionRepository(context)
        sessions.startComputerGame(
            playerSide = ChessSide.WHITE,
            clockConfig = ChessClockConfig.UNTIMED,
            difficulty = DifficultyLevel.DEFAULT,
            casual = true,
        )
        return GameViewModel(
            engine = engine,
            sessionRepository = sessions,
            preferences = ThemePreferencesRepository(context),
            openingRecognizer = CatalogOpeningRecognizer(catalog),
        )
    }

    private fun move(plyIndex: Int, uci: String, fenAfter: String) = MoveRecord(
        plyIndex = plyIndex,
        uci = uci,
        san = uci,
        fenBefore = ITALIAN[plyIndex],
        fenAfter = fenAfter,
        movedSide = if (plyIndex % 2 == 0) ChessSide.WHITE else ChessSide.BLACK,
        capturedPiece = null,
        promotion = null,
        isCheck = false,
        isCheckmate = false,
        isCastling = false,
        isEnPassant = false,
        whiteRemainingMsBefore = 0,
        blackRemainingMsBefore = 0,
        whiteRemainingMsAfter = 0,
        blackRemainingMsAfter = 0,
    )

    private fun game(plies: Int): ChessGameState = fakeGame(
        turn = ChessSide.BLACK,
        gameId = "opening-game",
        initialFen = ITALIAN[0],
        moves = (1..plies).map { move(it - 1, UCI[it - 1], ITALIAN[it]) },
    )

    @Test
    fun theOpeningArrivesWithTheGameAndFollowsEachMove() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertNull(viewModel.state.value.opening)

        engine.activeGame.value = game(plies = 5)
        advanceUntilIdle()
        assertEquals("Italian Game", viewModel.state.value.opening?.name)
        assertEquals("C50", viewModel.state.value.opening?.eco)
        assertTrue(viewModel.state.value.opening!!.inBook)

        // The next move leaves the book: the name stays, but the position is no longer in it.
        engine.activeGame.value = game(plies = 7)
        advanceUntilIdle()
        assertEquals("Italian Game: Anti-Fried Liver Defense", viewModel.state.value.opening?.name)
        assertFalse(viewModel.state.value.opening!!.inBook)
    }

    @Test
    fun aNewGameReplacesTheOpening() = runTest(dispatcher) {
        val viewModel = viewModel()
        engine.activeGame.value = game(plies = 5)
        advanceUntilIdle()
        assertEquals("Italian Game", viewModel.state.value.opening?.name)

        engine.activeGame.value = fakeGame(
            turn = ChessSide.BLACK,
            gameId = "another-game",
            initialFen = ITALIAN[0],
            moves = emptyList(),
        )
        advanceUntilIdle()
        assertNull("a fresh game has no opening yet", viewModel.state.value.opening)
    }

    private companion object {
        val UCI = listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "h7h6", "d2d3")

        val ITALIAN = listOf(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -",
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq -",
            "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq -",
            "r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq -",
            "r1bqkbnr/pppp1pp1/2n4p/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq -",
            "r1bqkbnr/pppp1pp1/2n4p/4p3/2B1P3/3P1N2/PPP2PPP/RNBQK2R b KQkq -",
        )
    }
}
