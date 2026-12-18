package com.lokeachess.app.audio

import androidx.annotation.RawRes
import com.lokeachess.app.R
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.chess.game.MoveRecord

/**
 * The sounds the board can make. Each one is an original 16 kHz mono WAV synthesised by
 * `scripts/generate_chess_sounds.py`; the mapping is the only place that names assets.
 */
enum class ChessSound(@RawRes val resourceId: Int) {
    MOVE(R.raw.chess_move),
    CAPTURE(R.raw.chess_capture),
    CASTLE(R.raw.chess_castle),
    CHECK(R.raw.chess_check),
    CHECKMATE(R.raw.chess_checkmate),
    PROMOTION(R.raw.chess_promotion),
    INVALID(R.raw.chess_invalid),
    GAME_START(R.raw.chess_game_start),
}

/**
 * Chooses the sound for a chess event. Kept free of Android types so the rules can be
 * tested directly: the most significant event of a move wins.
 */
object ChessSoundRules {

    fun forMove(move: MoveRecord, status: GameStatus): ChessSound = when {
        move.isCheckmate || status == GameStatus.CHECKMATE || status == GameStatus.VARIANT_WIN ->
            ChessSound.CHECKMATE
        move.isCheck -> ChessSound.CHECK
        move.promotion != null -> ChessSound.PROMOTION
        move.isCastling -> ChessSound.CASTLE
        move.capturedPiece != null || move.isEnPassant -> ChessSound.CAPTURE
        else -> ChessSound.MOVE
    }

    /**
     * Sound for a change of [ChessGameState], or null when the change is not an event worth
     * hearing. [firstEmission] is the state the screen starts with (a restored game or an empty
     * board), which must stay silent; anything else that changes the game id is a new game.
     */
    fun forTransition(
        before: ChessGameState?,
        after: ChessGameState?,
        firstEmission: Boolean,
    ): ChessSound? {
        if (firstEmission || after == null) return null
        if (before == null || before.gameId != after.gameId) return ChessSound.GAME_START
        if (after.moves.size > before.moves.size) return forMove(after.moves.last(), after.status)
        return null
    }
}
