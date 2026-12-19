package com.lokeachess.app.ui.screens.game

import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.chess.game.ChessGameEngine
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.chess.game.EngineMoveOutcome
import com.lokeachess.core.chess.game.GameSettings
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.chess.game.GameSummary
import com.lokeachess.core.chess.game.MoveRecord
import com.lokeachess.core.chess.game.Premove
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
import com.lokeachess.core.stockfish.EngineConfiguration
import com.lokeachess.core.stockfish.EngineSearchLimits
import com.lokeachess.core.stockfish.EngineSearchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * A [ChessGameEngine] that records what the view model asked for and lets a test push any
 * position into [activeGame]. Shared by the premove and sound tests so the fake stays in one place.
 */
internal class FakeChessGameEngine : ChessGameEngine {
    val submittedMoves = mutableListOf<String>()
    val submittedPromotions = mutableListOf<ChessPieceRole?>()
    val chargedSides = mutableListOf<ChessSide>()
    val premoveTargetQueries = mutableListOf<String>()
    var slowSquare: String? = null
    override val activeGame = MutableStateFlow(fakeGame(turn = ChessSide.WHITE))
    override val clockFlow: StateFlow<ClockSnapshot> = MutableStateFlow(
        ClockSnapshot(ChessClockConfig.UNTIMED, 0, 0, null, false, null),
    )

    override suspend fun createNewGame(
        whitePlayerName: String,
        blackPlayerName: String,
        clockConfig: ChessClockConfig,
        initialFen: String?,
        startClockImmediately: Boolean,
        variant: ChessVariant,
        difficulty: DifficultyLevel,
    ): Result<ChessGameState> = unused()

    override suspend fun loadGame(gameId: String): Result<ChessGameState> = unused()
    override suspend fun restoreLatestOngoingGame(): Result<ChessGameState?> =
        Result.success(activeGame.value)

    override suspend fun submitMove(
        fromSquare: String,
        toSquare: String,
        promotion: ChessPieceRole?,
    ): Result<ChessGameState> {
        submittedMoves += "$fromSquare$toSquare"
        submittedPromotions += promotion
        return Result.success(fakeGame(turn = ChessSide.WHITE))
    }

    override suspend fun submitUciMove(uci: String): Result<ChessGameState> = unused()
    override suspend fun submitDuckMove(toSquare: String): Result<ChessGameState> = unused()
    override fun legalMovesFrom(square: String): List<LegalMoveModel> = emptyList()
    override fun legalDuckMoves(): List<LegalMoveModel> = emptyList()
    override suspend fun premoveTargets(
        fromSquare: String,
        assumed: List<Premove>,
    ): Result<List<PremoveTarget>> {
        premoveTargetQueries += fromSquare
        if (fromSquare == slowSquare) delay(50)
        return Result.success(
            when (fromSquare) {
                "e2" -> listOf(PremoveTarget("e4", promotes = false))
                "d2" -> listOf(PremoveTarget("d4", promotes = false))
                "e7" -> listOf(PremoveTarget("e8", promotes = true))
                else -> emptyList()
            },
        )
    }

    override suspend fun chargePremoveCost(side: ChessSide): Result<ClockSnapshot> {
        chargedSides += side
        return Result.success(clockFlow.value)
    }

    override suspend fun undo(): Result<ChessGameState> =
        Result.success(fakeGame(turn = ChessSide.WHITE))

    override suspend fun redo(): Result<ChessGameState> = unused()
    override suspend fun importPgn(
        pgn: String,
        clockConfig: ChessClockConfig,
    ): Result<ChessGameState> = unused()

    override suspend fun exportPgn(gameId: String?): Result<String> = unused()
    override suspend fun pauseClock(): Result<ChessGameState> = unused()
    override suspend fun resumeClock(): Result<ChessGameState> = unused()
    override suspend fun onTimeoutDetected(timedOutSide: ChessSide): Result<ChessGameState> = unused()
    override suspend fun resign(side: ChessSide): Result<ChessGameState> = unused()
    override suspend fun offerDraw(side: ChessSide): Result<ChessGameState> = unused()
    override suspend fun declineDraw(side: ChessSide): Result<ChessGameState> = unused()
    override suspend fun acceptDrawAgreement(): Result<ChessGameState> = unused()
    override suspend fun claimThreefoldRepetition(): Result<ChessGameState> = unused()
    override suspend fun claimFiftyMoveDraw(): Result<ChessGameState> = unused()
    override suspend fun onAppBackgrounded(): Result<ChessGameState?> = unused()
    override suspend fun onAppForegrounded(): Result<ChessGameState?> = unused()
    override fun startClockTicker(scope: kotlinx.coroutines.CoroutineScope, tickIntervalMs: Long) = Unit
    override fun stopClockTicker() = Unit
    override fun observeSavedGames(): Flow<List<com.lokeachess.core.chess.game.GameSummary>> = emptyFlow()
    override suspend fun deleteGame(gameId: String) = Unit
    override suspend fun getSettings(): GameSettings = GameSettings()
    override suspend fun saveSettings(settings: GameSettings) = Unit
    override suspend fun rematch(): Result<ChessGameState> = unused()
    override suspend fun requestComputerMove(
        config: com.lokeachess.core.stockfish.EngineConfiguration,
    ): Result<com.lokeachess.core.chess.game.EngineMoveOutcome> = unused()

    override suspend fun requestComputerMove(
        difficulty: DifficultyLevel,
    ): Result<com.lokeachess.core.chess.game.EngineMoveOutcome> = unused()

    override suspend fun analyzeCurrentPosition(
        limits: com.lokeachess.core.stockfish.EngineSearchLimits,
        config: com.lokeachess.core.stockfish.EngineConfiguration?,
    ): Result<com.lokeachess.core.stockfish.EngineSearchResult> = unused()

    override suspend fun cancelComputerSearch(): Result<Unit> = unused()
    override suspend fun shutdownEngine() = Unit

    private fun <T> unused(): Result<T> =
        Result.failure(CoreError.UnsupportedCapability("not used by this test"))
}

internal fun fakeGame(
    turn: ChessSide,
    legalMoves: List<LegalMoveModel> = emptyList(),
    variant: ChessVariant = ChessVariant.STANDARD,
    ply: Int = 0,
    gameId: String = "fake-game",
    initialFen: String = "start",
    moves: List<MoveRecord> = emptyList(),
    status: GameStatus = GameStatus.ONGOING,
    pieces: List<BoardPieceModel> = listOf(
        BoardPieceModel("e2", ChessPieceModel(ChessSide.WHITE, ChessPieceRole.PAWN)),
        BoardPieceModel("d2", ChessPieceModel(ChessSide.WHITE, ChessPieceRole.PAWN)),
        BoardPieceModel("e7", ChessPieceModel(ChessSide.WHITE, ChessPieceRole.PAWN)),
    ),
): ChessGameState = ChessGameState(
    gameId = gameId,
    whitePlayerName = "You",
    blackPlayerName = "Computer",
    initialFen = initialFen,
    variant = variant,
    difficulty = DifficultyLevel.DEFAULT,
    position = ChessPositionSnapshot(
        fen = "start",
        turn = turn,
        isCheck = false,
        isCheckmate = false,
        isStalemate = false,
        isInsufficientMaterial = false,
        canClaimThreefoldRepetition = false,
        isFivefoldRepetition = false,
        canClaimFiftyMoveRule = false,
        isSeventyFiveMoveRule = false,
        halfmoveClock = 0,
        fullmoveNumber = 1,
        castlingRights = "KQkq",
        enPassantSquare = null,
        pieces = pieces,
        legalMoves = legalMoves,
        outcome = ChessOutcome.Ongoing,
    ),
    moves = moves,
    currentPly = if (moves.isEmpty()) ply else moves.size,
    status = status,
    winner = null,
    drawReason = null,
    clockConfig = ChessClockConfig.UNTIMED,
    clock = ClockSnapshot(
        config = ChessClockConfig.UNTIMED,
        whiteRemainingMs = 0,
        blackRemainingMs = 0,
        activeSide = null,
        isRunning = false,
        timedOutSide = null,
    ),
    createdAtEpochMs = 0,
    updatedAtEpochMs = 0,
)
