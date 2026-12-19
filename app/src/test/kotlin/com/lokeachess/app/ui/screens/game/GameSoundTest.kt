package com.lokeachess.app.ui.screens.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lokeachess.app.audio.ChessSound
import com.lokeachess.app.audio.ChessSoundBackend
import com.lokeachess.app.audio.ChessSoundPlayer
import com.lokeachess.app.data.PlaySessionRepository
import com.lokeachess.app.data.ThemePreferencesRepository
import com.lokeachess.core.chess.catalog.OpeningRecognizer
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.game.MoveRecord
import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.rust.LegalMoveModel
import com.lokeachess.core.stockfish.DifficultyLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Sound wiring through [GameViewModel]: which event plays what, and when the board stays quiet.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GameSoundTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val backend = RecordingSoundBackend()
    private lateinit var engine: FakeChessGameEngine
    private lateinit var preferences: ThemePreferencesRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        engine = FakeChessGameEngine()
        val context = ApplicationProvider.getApplicationContext<Context>()
        preferences = ThemePreferencesRepository(context)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun theFirstStateTheScreenShowsIsSilent() = runTest(dispatcher) {
        engine.activeGame.value = fakeGame(turn = ChessSide.WHITE, moves = listOf(move()))

        viewModel()
        runCurrent()

        assertTrue(backend.played.isEmpty())
    }

    @Test
    fun aPlayedMoveSoundsOnce() = runTest(dispatcher) {
        viewModel()
        runCurrent()

        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK, moves = listOf(move()))
        runCurrent()

        assertEquals(listOf(ChessSound.MOVE), backend.played)
        assertEquals(ChessSoundPlayer.DEFAULT_VOLUME, backend.volumes.single(), 0.0001f)
    }

    @Test
    fun aCaptureAndACheckUseTheirOwnSounds() = runTest(dispatcher) {
        viewModel()
        runCurrent()

        engine.activeGame.value = fakeGame(
            turn = ChessSide.BLACK,
            moves = listOf(
                move(
                    captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN),
                    isCheck = true,
                ),
            ),
        )
        runCurrent()

        assertEquals(listOf(ChessSound.CHECK), backend.played)
    }

    @Test
    fun anAtomicCaptureExplodesOnTheBoard() = runTest(dispatcher) {
        viewModel()
        runCurrent()

        engine.activeGame.value = fakeGame(
            turn = ChessSide.BLACK,
            variant = ChessVariant.ATOMIC,
            moves = listOf(move(captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN))),
        )
        runCurrent()

        assertEquals(listOf(ChessSound.EXPLOSION), backend.played)
    }

    @Test
    fun theSameCaptureInAnotherVariantStaysACapture() = runTest(dispatcher) {
        viewModel()
        runCurrent()

        engine.activeGame.value = fakeGame(
            turn = ChessSide.BLACK,
            moves = listOf(move(captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN))),
        )
        runCurrent()

        assertEquals(listOf(ChessSound.CAPTURE), backend.played)
    }

    @Test
    fun turningExplosionSoundsOffFallsBackToTheCaptureClick() = runTest(dispatcher) {
        viewModel()
        preferences.setExplosionSounds(false)
        runCurrent()

        engine.activeGame.value = fakeGame(
            turn = ChessSide.BLACK,
            variant = ChessVariant.ATOMIC,
            moves = listOf(move(captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN))),
        )
        runCurrent()

        assertEquals(listOf(ChessSound.CAPTURE), backend.played)
    }

    @Test
    fun aNewGamePlaysTheStartSound() = runTest(dispatcher) {
        viewModel()
        runCurrent()

        engine.activeGame.value = fakeGame(turn = ChessSide.WHITE, gameId = "next-game")
        runCurrent()

        assertEquals(listOf(ChessSound.GAME_START), backend.played)
    }

    @Test
    fun tappingAnEnemyPieceThatCannotBeTakenIsAnInvalidAttempt() = runTest(dispatcher) {
        val viewModel = viewModel()
        engine.activeGame.value = fakeGame(
            turn = ChessSide.WHITE,
            legalMoves = listOf(legal("e2", "e4")),
            pieces = listOf(
                BoardPieceModel("e2", ChessPieceModel(ChessSide.WHITE, ChessPieceRole.PAWN)),
                BoardPieceModel("e7", ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN)),
            ),
        )
        runCurrent()
        backend.played.clear()

        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("e7")
        runCurrent()

        assertEquals(listOf(ChessSound.INVALID), backend.played)
    }

    @Test
    fun tappingEmptySpaceToDeselectStaysSilent() = runTest(dispatcher) {
        val viewModel = viewModel()
        engine.activeGame.value = fakeGame(
            turn = ChessSide.WHITE,
            legalMoves = listOf(legal("e2", "e4")),
            pieces = listOf(
                BoardPieceModel("e2", ChessPieceModel(ChessSide.WHITE, ChessPieceRole.PAWN)),
            ),
        )
        runCurrent()
        backend.played.clear()

        viewModel.onSquareClick("e2")
        runCurrent()
        viewModel.onSquareClick("a5")
        runCurrent()

        assertTrue(backend.played.isEmpty())
    }

    @Test
    fun turningSoundsOffKeepsTheBoardQuiet() = runTest(dispatcher) {
        viewModel()
        preferences.setMoveSounds(false)
        runCurrent()

        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK, moves = listOf(move()))
        runCurrent()

        assertTrue(backend.played.isEmpty())
    }

    @Test
    fun theSavedVolumeReachesThePlayer() = runTest(dispatcher) {
        viewModel()
        preferences.setSoundVolume(0.25f)
        runCurrent()

        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK, moves = listOf(move()))
        runCurrent()

        assertEquals(0.25f, backend.volumes.single(), 0.0001f)
    }

    @Test
    fun backgroundingTheAppPausesTheSound() = runTest(dispatcher) {
        val viewModel = viewModel()
        runCurrent()

        viewModel.onAppBackgrounded()
        runCurrent()
        engine.activeGame.value = fakeGame(turn = ChessSide.BLACK, moves = listOf(move()))
        runCurrent()
        assertTrue(backend.played.isEmpty())
        assertEquals(1, backend.pauseCalls)

        viewModel.onAppForegrounded()
        runCurrent()
        engine.activeGame.value = fakeGame(
            turn = ChessSide.WHITE,
            moves = listOf(move(), move(uci = "e7e5")),
        )
        runCurrent()

        assertFalse(backend.played.isEmpty())
        assertEquals(1, backend.resumeCalls)
    }

    private fun viewModel(): GameViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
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
            soundPlayer = ChessSoundPlayer(backend) { 0L },
        )
    }

    private fun move(
        uci: String = "e2e4",
        captured: ChessPieceModel? = null,
        isCheck: Boolean = false,
        isCheckmate: Boolean = false,
    ) = MoveRecord(
        plyIndex = 0,
        uci = uci,
        san = uci,
        fenBefore = "before",
        fenAfter = "after",
        movedSide = ChessSide.WHITE,
        capturedPiece = captured,
        promotion = null,
        isCheck = isCheck,
        isCheckmate = isCheckmate,
        isCastling = false,
        isEnPassant = false,
        whiteRemainingMsBefore = 0,
        blackRemainingMsBefore = 0,
        whiteRemainingMsAfter = 0,
        blackRemainingMsAfter = 0,
    )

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

    private class RecordingSoundBackend : ChessSoundBackend {
        val played = mutableListOf<ChessSound>()
        val volumes = mutableListOf<Float>()
        var pauseCalls = 0
        var resumeCalls = 0

        override fun play(sound: ChessSound, volume: Float) {
            played += sound
            volumes += volume
        }

        override fun pause() {
            pauseCalls++
        }

        override fun resume() {
            resumeCalls++
        }

        override fun release() = Unit
    }
}
