package com.lokeachess.core.rust

enum class ChessSide {
    WHITE,
    BLACK;

    fun opposite(): ChessSide = when (this) {
        WHITE -> BLACK
        BLACK -> WHITE
    }
}

enum class ChessPieceRole {
    PAWN,
    KNIGHT,
    BISHOP,
    ROOK,
    QUEEN,
    KING,
}

data class ChessPieceModel(
    val side: ChessSide,
    val role: ChessPieceRole,
)

data class BoardPieceModel(
    val square: String,
    val piece: ChessPieceModel,
)

data class LegalMoveModel(
    val uci: String,
    val san: String,
    val fromSquare: String,
    val toSquare: String,
    val promotion: ChessPieceRole?,
    val isCapture: Boolean,
    val isCastling: Boolean,
    val isEnPassant: Boolean,
    val capturedRole: ChessPieceRole?,
)

enum class ChessDrawReason {
    STALEMATE,
    INSUFFICIENT_MATERIAL,
    THREEFOLD_REPETITION,
    FIVEFOLD_REPETITION,
    FIFTY_MOVE_RULE,
    SEVENTY_FIVE_MOVE_RULE,
    AGREEMENT,
}

sealed interface ChessOutcome {
    data object Ongoing : ChessOutcome

    data class Checkmate(val winner: ChessSide) : ChessOutcome

    data class Draw(val reason: ChessDrawReason) : ChessOutcome
}

data class ChessPositionSnapshot(
    val fen: String,
    val turn: ChessSide,
    val isCheck: Boolean,
    val isCheckmate: Boolean,
    val isStalemate: Boolean,
    val isInsufficientMaterial: Boolean,
    val canClaimThreefoldRepetition: Boolean,
    val isFivefoldRepetition: Boolean,
    val canClaimFiftyMoveRule: Boolean,
    val isSeventyFiveMoveRule: Boolean,
    val halfmoveClock: Int,
    val fullmoveNumber: Int,
    val castlingRights: String,
    val enPassantSquare: String?,
    val pieces: List<BoardPieceModel>,
    val legalMoves: List<LegalMoveModel>,
    val outcome: ChessOutcome,
)

data class AppliedMoveModel(
    val uci: String,
    val san: String,
    val fenBefore: String,
    val fenAfter: String,
    val movedSide: ChessSide,
    val capturedPiece: ChessPieceModel?,
    val promotion: ChessPieceRole?,
    val isCheck: Boolean,
    val isCheckmate: Boolean,
    val isStalemate: Boolean,
    val isCastling: Boolean,
    val isEnPassant: Boolean,
    val positionAfter: ChessPositionSnapshot,
)

data class GameReplayModel(
    val initialFen: String,
    val currentPosition: ChessPositionSnapshot,
    val appliedMoves: List<AppliedMoveModel>,
)

data class PgnHeaderModel(
    val key: String,
    val value: String,
)

data class ParsedPgnModel(
    val headers: List<PgnHeaderModel>,
    val initialFen: String,
    val movesUci: List<String>,
    val movesSan: List<String>,
    val finalFen: String,
    val resultTag: String,
    val outcome: ChessOutcome,
)
