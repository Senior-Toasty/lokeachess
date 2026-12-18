package com.lokeachess.core.rust

enum class ChessVariant {
    STANDARD,
    CHESS960,
    KING_OF_THE_HILL,
    THREE_CHECK,
    CRAZYHOUSE,
    ANTICHESS,
    ATOMIC,
    HORDE,
    RACING_KINGS,
    FROM_POSITION,
    DUCK_CHESS;

    val displayName: String
        get() = when (this) {
            STANDARD -> "Standard"
            CHESS960 -> "Chess960"
            KING_OF_THE_HILL -> "King of the Hill"
            THREE_CHECK -> "Three-Check"
            CRAZYHOUSE -> "Crazyhouse"
            ANTICHESS -> "Antichess"
            ATOMIC -> "Atomic"
            HORDE -> "Horde"
            RACING_KINGS -> "Racing Kings"
            FROM_POSITION -> "From Position"
            DUCK_CHESS -> "Duck Chess"
        }

    val uciVariant: String
        get() = when (this) {
            STANDARD, CHESS960, FROM_POSITION -> "chess"
            KING_OF_THE_HILL -> "kingofthehill"
            THREE_CHECK -> "3check"
            CRAZYHOUSE -> "crazyhouse"
            ANTICHESS -> "antichess"
            ATOMIC -> "atomic"
            HORDE -> "horde"
            RACING_KINGS -> "racingkings"
            DUCK_CHESS -> "duck"
        }

    val requiresCustomFen: Boolean get() = this == FROM_POSITION

    val isCustomRulesVariant: Boolean get() = this == DUCK_CHESS
}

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

data class PocketPieceModel(
    val side: ChessSide,
    val role: ChessPieceRole,
    val count: Int,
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
    val capturedRole: ChessPieceRole? = null,
    val isDrop: Boolean = false,
    val isDuckMove: Boolean = false,
)

/** One queued premove, handed to the core so a chained premove starts from the assumed squares. */
data class PremoveStepModel(
    val fromSquare: String,
    val toSquare: String,
    val promotion: ChessPieceRole? = null,
)

/** A square the core offers for a premove, and whether that premove promotes. */
data class PremoveTargetModel(
    val square: String,
    val promotes: Boolean,
)

enum class ChessDrawReason {
    STALEMATE,
    INSUFFICIENT_MATERIAL,
    THREEFOLD_REPETITION,
    FIVEFOLD_REPETITION,
    FIFTY_MOVE_RULE,
    SEVENTY_FIVE_MOVE_RULE,
    AGREEMENT,
    VARIANT_DRAW,
}

sealed interface ChessOutcome {
    data object Ongoing : ChessOutcome

    data class Checkmate(val winner: ChessSide) : ChessOutcome

    data class VariantWin(val winner: ChessSide) : ChessOutcome

    data class Draw(val reason: ChessDrawReason) : ChessOutcome
}

data class ChessPositionSnapshot(
    val fen: String,
    val variant: ChessVariant = ChessVariant.STANDARD,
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
    val remainingChecksWhite: Int? = null,
    val remainingChecksBlack: Int? = null,
    val pockets: List<PocketPieceModel> = emptyList(),
    val pieces: List<BoardPieceModel>,
    val legalMoves: List<LegalMoveModel>,
    val outcome: ChessOutcome,
    val duckSquare: String? = null,
    val duckPlacementRequired: Boolean = false,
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
    val isDrop: Boolean = false,
    val isDuckMove: Boolean = false,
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
