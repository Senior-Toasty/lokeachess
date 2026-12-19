package com.lokeachess.app.ui.screens.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.app.data.PlaySessionRepository
import com.lokeachess.app.data.ThemePreferencesRepository
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.chess.catalog.OpeningRecognizer
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.chess.game.GameSettings
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.chess.game.Premove
import com.lokeachess.core.chess.game.PremoveAvailability
import com.lokeachess.core.chess.game.PremoveMode
import com.lokeachess.core.chess.game.PremoveTarget
import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.rust.CoreError
import com.lokeachess.core.rust.LegalMoveModel
import com.lokeachess.core.stockfish.DifficultyLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GamePremoveTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var engine: FakeChessGameEngine

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        engine = FakeChessGameEngine()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun takebackClearsQueuedPremove() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sessions = PlaySessionRepository(context)
        sessions.startComputerGame(
            playerSide = ChessSide.WHITE,
            clockConfig = ChessClockConfig.UNTIMED,
            difficulty = DifficultyLevel.DEFAULT,
            casual = true,
        )
        val viewModel = GameViewModel(
            engine = engine,
            sessionRepository = sessions,
            preferences = ThemePreferencesRepository(context),
            openingRecognizer = OpeningRecognizer.Disabled,
        )

        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()

        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e4")
        runCurrent()
        assertEquals(listOf(Premove("e2", "e4")), viewModel.state.value.premoves.moves)

        viewModel.undo()
        runCurrent()

        assertTrue(viewModel.state.value.premoves.isEmpty)
    }

    @Test
    fun aNewPremoveReplacesTheQueuedOne() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sessions = PlaySessionRepository(context)
        sessions.startComputerGame(
            playerSide = ChessSide.WHITE,
            clockConfig = ChessClockConfig.UNTIMED,
            difficulty = DifficultyLevel.DEFAULT,
            casual = true,
        )
        val viewModel = GameViewModel(
            engine = engine,
            sessionRepository = sessions,
            preferences = ThemePreferencesRepository(context),
            openingRecognizer = OpeningRecognizer.Disabled,
        )
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()

        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e4")
        runCurrent()
        viewModel.onSquareClick("d2")
        runCurrent()
        viewModel.onSquareClick("d4")
        runCurrent()

        assertEquals(listOf(Premove("d2", "d4")), viewModel.state.value.premoves.moves)
    }

    @Test
    fun premovePlaysWhenItIsLegalAfterTheComputerMove() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sessions = PlaySessionRepository(context)
        sessions.startComputerGame(
            playerSide = ChessSide.WHITE,
            clockConfig = ChessClockConfig.UNTIMED,
            difficulty = DifficultyLevel.DEFAULT,
            casual = true,
        )
        val viewModel = GameViewModel(
            engine = engine,
            sessionRepository = sessions,
            preferences = ThemePreferencesRepository(context),
            openingRecognizer = OpeningRecognizer.Disabled,
        )
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()
        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e4")
        runCurrent()

        engine.activeGame.value = fakeGame(
            turn = ChessSide.WHITE,
            legalMoves = listOf(
                LegalMoveModel(
                    uci = "e2e4",
                    san = "e4",
                    fromSquare = "e2",
                    toSquare = "e4",
                    promotion = null,
                    isCapture = false,
                    isCastling = false,
                    isEnPassant = false,
                ),
            ),
        )
        runCurrent()

        assertEquals(listOf("e2e4"), engine.submittedMoves)
        assertTrue(viewModel.state.value.premoves.isEmpty)
    }

    @Test
    fun illegalPremoveIsDroppedSilently() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sessions = PlaySessionRepository(context)
        sessions.startComputerGame(
            playerSide = ChessSide.WHITE,
            clockConfig = ChessClockConfig.UNTIMED,
            difficulty = DifficultyLevel.DEFAULT,
            casual = true,
        )
        val viewModel = GameViewModel(
            engine = engine,
            sessionRepository = sessions,
            preferences = ThemePreferencesRepository(context),
            openingRecognizer = OpeningRecognizer.Disabled,
        )
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()
        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e4")
        runCurrent()

        engine.activeGame.value = fakeGame(turn = ChessSide.WHITE)
        runCurrent()

        assertEquals(emptyList<String>(), engine.submittedMoves)
        assertTrue(viewModel.state.value.premoves.isEmpty)
        assertNull(viewModel.state.value.errorMessage)
    }

    @Test
    fun multipleModeQueuesPremovesInOrderAndNumbersTheirDestinations() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = ThemePreferencesRepository(context).apply {
            setPremoveMode(PremoveMode.MULTIPLE)
        }
        val viewModel = viewModel(context, preferences)
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()

        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e4")
        runCurrent()
        viewModel.onSquareClick("d2")
        runCurrent()
        viewModel.onSquareClick("d4")
        runCurrent()

        val state = viewModel.state.value
        assertEquals(listOf(Premove("e2", "e4"), Premove("d2", "d4")), state.premoves.moves)
        assertEquals(setOf("e2", "d2"), state.premoveOriginSquares)
        assertEquals(mapOf("e4" to 1, "d4" to 2), state.premoveDestinationSquares)
    }

    @Test
    fun bothQueuedPremovesArePlayedOneAfterTheOther() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = ThemePreferencesRepository(context).apply {
            setPremoveMode(PremoveMode.MULTIPLE)
        }
        val viewModel = viewModel(context, preferences)
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()
        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e4")
        runCurrent()
        viewModel.onSquareClick("d2")
        runCurrent()
        viewModel.onSquareClick("d4")
        runCurrent()

        engine.activeGame.value = fakeGame(turn = ChessSide.WHITE, legalMoves = listOf(legal("e2", "e4")))
        runCurrent()

        assertEquals(listOf("e2e4"), engine.submittedMoves)
        assertEquals(listOf(Premove("d2", "d4")), viewModel.state.value.premoves.moves)

        engine.activeGame.value = fakeGame(turn = ChessSide.WHITE, legalMoves = listOf(legal("d2", "d4")))
        runCurrent()

        assertEquals(listOf("e2e4", "d2d4"), engine.submittedMoves)
        assertTrue(viewModel.state.value.premoves.isEmpty)
    }

    @Test
    fun aPromotionPremoveAsksForThePieceBeforeQueueing() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = viewModel(context, ThemePreferencesRepository(context))
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()

        viewModel.onSquareClick("e7")
        runCurrent()
        viewModel.onSquareClick("e8")
        runCurrent()

        val pending = viewModel.state.value.pendingPromotion
        assertTrue(pending?.isPremove == true)
        assertEquals("e7", pending?.fromSquare)
        assertEquals("e8", pending?.toSquare)
        assertEquals(
            listOf(ChessPieceRole.QUEEN, ChessPieceRole.ROOK, ChessPieceRole.BISHOP, ChessPieceRole.KNIGHT),
            pending?.options,
        )
        viewModel.choosePromotion(ChessPieceRole.KNIGHT)
        runCurrent()

        assertEquals(
            listOf(Premove("e7", "e8", ChessPieceRole.KNIGHT)),
            viewModel.state.value.premoves.moves,
        )
    }

    @Test
    fun tappingTheQueuedPremoveCancelsIt() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = viewModel(context, ThemePreferencesRepository(context))
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()
        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e4")
        runCurrent()

        viewModel.onSquareClick("e4")
        runCurrent()

        assertTrue(viewModel.state.value.premoves.isEmpty)
    }

    @Test
    fun flippingTheBoardKeepsTheQueue() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = viewModel(context, ThemePreferencesRepository(context))
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()
        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e4")
        runCurrent()

        viewModel.toggleFlip()
        runCurrent()

        assertEquals(listOf(Premove("e2", "e4")), viewModel.state.value.premoves.moves)
    }

    @Test
    fun theClockPaysForEveryPlayedPremove() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = viewModel(context, ThemePreferencesRepository(context))
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()
        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e4")
        runCurrent()

        engine.activeGame.value = fakeGame(turn = ChessSide.WHITE, legalMoves = listOf(legal("e2", "e4")))
        runCurrent()

        assertEquals(listOf(ChessSide.WHITE), engine.chargedSides)
        assertEquals(listOf("e2e4"), engine.submittedMoves)
    }

    @Test
    fun noPremoveIsQueuedWhenTheSettingIsOff() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = ThemePreferencesRepository(context).apply {
            setPremoveMode(PremoveMode.OFF)
        }
        val viewModel = viewModel(context, preferences)
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()

        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e4")
        runCurrent()

        assertTrue(viewModel.state.value.premoves.isEmpty)
        assertEquals(emptyList<String>(), engine.submittedMoves)
    }

    @Test
    fun duckChessHasNoPremoves() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = viewModel(context, ThemePreferencesRepository(context))
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK, variant = ChessVariant.DUCK_CHESS)
        runCurrent()

        assertFalse(viewModel.state.value.canPremove)
        assertEquals(
            PremoveAvailability.NO_PREMOVES_IN_THIS_VARIANT,
            viewModel.state.value.premoveAvailability,
        )
    }

    @Test
    fun reselectingAPieceReusesTheCoresAnswer() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = viewModel(context, ThemePreferencesRepository(context))
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()

        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e2")
        runCurrent()

        assertEquals(listOf("e2"), engine.premoveTargetQueries)
        assertEquals("e2", viewModel.state.value.selectedSquare)
        assertEquals(setOf("e4"), viewModel.state.value.legalDestinations)
        assertEquals(listOf("e4"), viewModel.state.value.premoveTargets.map { it.square })
    }

    @Test
    fun rapidOriginTapsKeepOnlyTheLastSelection() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = viewModel(context, ThemePreferencesRepository(context))
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()

        viewModel.onSquareClick("e2")
        viewModel.onSquareClick("d2")
        runCurrent()

        assertEquals("d2", viewModel.state.value.selectedSquare)
        assertEquals(setOf("d4"), viewModel.state.value.legalDestinations)
        assertEquals(listOf("d4"), viewModel.state.value.premoveTargets.map { it.square })
    }

    @Test
    fun aLateAnswerForAnAbandonedSelectionIsIgnored() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = viewModel(context, ThemePreferencesRepository(context))
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()

        engine.slowSquare = "e2"
        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("d2")
        runCurrent()
        advanceTimeBy(100)
        runCurrent()

        assertEquals("d2", viewModel.state.value.selectedSquare)
        assertEquals(setOf("d4"), viewModel.state.value.legalDestinations)
    }

    @Test
    fun aNewGameDropsQueuedPremoves() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = viewModel(context, ThemePreferencesRepository(context))
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()
        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e4")
        runCurrent()
        assertEquals(1, viewModel.state.value.premoves.size)

        viewModel.startNewGame()
        runCurrent()

        assertTrue(viewModel.state.value.premoves.isEmpty)
        assertEquals(emptySet<String>(), viewModel.state.value.premoveOriginSquares)
    }

    @Test
    fun aCapturePremoveIsPlayedWhenTheCaptureIsLegal() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = viewModel(context, ThemePreferencesRepository(context))
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()
        viewModel.onSquareClick("d2")
        runCurrent()
        viewModel.onSquareClick("d4")
        runCurrent()

        engine.activeGame.value = fakeGame(
            turn = ChessSide.WHITE,
            ply = 1,
            legalMoves = listOf(
                LegalMoveModel(
                    uci = "d2d4",
                    san = "dxd4",
                    fromSquare = "d2",
                    toSquare = "d4",
                    promotion = null,
                    isCapture = true,
                    isCastling = false,
                    isEnPassant = false,
                ),
            ),
        )
        runCurrent()

        assertEquals(listOf("d2d4"), engine.submittedMoves)
        assertTrue(viewModel.state.value.premoves.isEmpty)
    }

    @Test
    fun aPromotionPremoveIsPlayedWithTheChosenRole() = runTest(dispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewModel = viewModel(context, ThemePreferencesRepository(context))
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK)
        runCurrent()
        viewModel.onSquareClick("e7")
        runCurrent()
        viewModel.onSquareClick("e8")
        runCurrent()
        viewModel.choosePromotion(ChessPieceRole.KNIGHT)
        runCurrent()

        engine.activeGame.value = fakeGame(
            turn = ChessSide.WHITE,
            ply = 1,
            legalMoves = listOf(
                LegalMoveModel(
                    uci = "e7e8n",
                    san = "e8=N",
                    fromSquare = "e7",
                    toSquare = "e8",
                    promotion = ChessPieceRole.KNIGHT,
                    isCapture = false,
                    isCastling = false,
                    isEnPassant = false,
                ),
            ),
        )
        runCurrent()

        assertEquals(listOf("e7e8"), engine.submittedMoves)
        assertEquals(listOf<ChessPieceRole?>(ChessPieceRole.KNIGHT), engine.submittedPromotions)
    }

    private fun viewModel(context: Context, preferences: ThemePreferencesRepository): GameViewModel {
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
            preferences = preferences,
            openingRecognizer = OpeningRecognizer.Disabled,
        )
    }

    private fun legal(from: String, to: String) = LegalMoveModel(
        uci = "$from$to",
        san = to,
        fromSquare = from,
        toSquare = to,
        promotion = null,
        isCapture = false,
        isCastling = false,
        isEnPassant = false,
    )
}
