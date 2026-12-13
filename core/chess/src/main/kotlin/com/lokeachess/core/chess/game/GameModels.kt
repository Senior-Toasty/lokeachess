package com.lokeachess.core.chess.game

import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.rust.ChessDrawReason
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.stockfish.EngineSearchResult

enum class OpponentMode {
    LOCAL_TWO_PLAYER,
    COMPUTER_STOCKFISH,
}

data class EngineMoveOutcome(
    val gameState: ChessGameState,
    val searchResult: EngineSearchResult,
)

enum class GameStatus {
    ONGOING,
    CHECKMATE,
    DRAW,
    TIMEOUT,
    RESIGNED,
}

data class MoveRecord(
    val plyIndex: Int,
    val uci: String,
    val san: String,
    val fenBefore: String,
    val fenAfter: String,
    val movedSide: ChessSide,
    val capturedPiece: ChessPieceModel?,
    val promotion: ChessPieceRole?,
    val isCheck: Boolean,
    val isCheckmate: Boolean,
    val isCastling: Boolean,
    val isEnPassant: Boolean,
    val whiteRemainingMsBefore: Long,
    val blackRemainingMsBefore: Long,
    val whiteRemainingMsAfter: Long,
    val blackRemainingMsAfter: Long,
)

data class ChessGameState(
    val gameId: String,
    val whitePlayerName: String,
    val blackPlayerName: String,
    val initialFen: String,
    val position: ChessPositionSnapshot,
    val moves: List<MoveRecord>,
    val currentPly: Int,
    val status: GameStatus,
    val winner: ChessSide?,
    val drawReason: ChessDrawReason?,
    val clockConfig: ChessClockConfig,
    val clock: ClockSnapshot,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    val activeMoves: List<MoveRecord>
        get() = moves.take(currentPly)

    val isHistoryLocked: Boolean
        get() = status == GameStatus.RESIGNED ||
            status == GameStatus.TIMEOUT ||
            (
                status == GameStatus.DRAW &&
                    (
                        drawReason == ChessDrawReason.AGREEMENT ||
                            drawReason == ChessDrawReason.THREEFOLD_REPETITION ||
                            drawReason == ChessDrawReason.FIFTY_MOVE_RULE
                        )
                )

    val canUndo: Boolean
        get() = !isHistoryLocked && currentPly > 0

    val canRedo: Boolean
        get() = !isHistoryLocked && currentPly < moves.size

    val lastMove: MoveRecord?
        get() = if (currentPly > 0) moves[currentPly - 1] else null

    val capturedByWhite: List<ChessPieceModel>
        get() = activeMoves
            .filter { it.movedSide == ChessSide.WHITE && it.capturedPiece != null }
            .mapNotNull { it.capturedPiece }

    val capturedByBlack: List<ChessPieceModel>
        get() = activeMoves
            .filter { it.movedSide == ChessSide.BLACK && it.capturedPiece != null }
            .mapNotNull { it.capturedPiece }
}

data class GameSummary(
    val gameId: String,
    val whitePlayerName: String,
    val blackPlayerName: String,
    val currentFen: String,
    val currentPly: Int,
    val status: GameStatus,
    val winner: ChessSide?,
    val drawReason: ChessDrawReason?,
    val clockConfig: ChessClockConfig,
    val whiteRemainingMs: Long,
    val blackRemainingMs: Long,
    val updatedAtEpochMs: Long,
)

data class GameSettings(
    val defaultClockConfig: ChessClockConfig = ChessClockConfig.BLITZ_5_0,
    val defaultWhitePlayerName: String = "White",
    val defaultBlackPlayerName: String = "Black",
    val confirmBeforeAbandon: Boolean = true,
    val autoPromoteToQueen: Boolean = false,
)

data class PersistedGameSnapshot(
    val gameId: String,
    val whitePlayerName: String,
    val blackPlayerName: String,
    val initialFen: String,
    val currentFen: String,
    val currentPly: Int,
    val status: GameStatus,
    val winner: ChessSide?,
    val drawReason: ChessDrawReason?,
    val clockConfig: ChessClockConfig,
    val whiteRemainingMs: Long,
    val blackRemainingMs: Long,
    val activeClockSide: ChessSide?,
    val isClockRunning: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val moves: List<MoveRecord>,
)
