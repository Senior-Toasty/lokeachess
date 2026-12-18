package com.lokeachess.app.audio

import androidx.annotation.RawRes
import com.lokeachess.app.R
import com.lokeachess.core.chess.game.ChessGameState
import com.lokeachess.core.chess.game.GameStatus
import com.lokeachess.core.chess.game.MoveRecord
import com.lokeachess.core.rust.ChessVariant

/**
 * The sounds the board can make. Each one is an original 16 kHz mono recording synthesised by
 * `scripts/generate_chess_sounds.py`; the mapping is the only place that names assets.
 *
 * A sound may carry several samples: the player rotates through them so repeated events do not
 * replay one file. Only [EXPLOSION] uses more than one.
 */
enum class ChessSound(@RawRes vararg val resourceIds: Int) {
    MOVE(R.raw.chess_move),
    CAPTURE(R.raw.chess_capture),
    CASTLE(R.raw.chess_castle),
    CHECK(R.raw.chess_check),
    CHECKMATE(R.raw.chess_checkmate),
    PROMOTION(R.raw.chess_promotion),
    INVALID(R.raw.chess_invalid),
    GAME_START(R.raw.chess_game_start),
    EXPLOSION(R.raw.chess_explosion_1, R.raw.chess_explosion_2, R.raw.chess_explosion_3),
    ;

    val resourceId: Int get() = resourceIds.first()
}

/**
 * Chooses the sound for a chess event. Kept free of Android types so the rules can be
 * tested directly: the most significant event of a move wins.
 */
object ChessSoundRules {

    fun forMove(move: MoveRecord, status: GameStatus, variant: ChessVariant): ChessSound = when {
        // A mating explosion still announces the end of the game: the blast is drawn on the
        // board, the sound tells the player the game is over.
        move.isCheckmate || status == GameStatus.CHECKMATE || status == GameStatus.VARIANT_WIN ->
            ChessSound.CHECKMATE
        isExplosion(move, variant) -> ChessSound.EXPLOSION
        move.isCheck -> ChessSound.CHECK
        move.promotion != null -> ChessSound.PROMOTION
        move.isCastling -> ChessSound.CASTLE
        move.capturedPiece != null || move.isEnPassant -> ChessSound.CAPTURE
        else -> ChessSound.MOVE
    }

    /**
     * Atomic chess explodes the destination square and its neighbours on every capture, so a
     * capture there is an explosion rather than a piece leaving the board. Every other variant
     * keeps the ordinary capture sound.
     */
    fun isExplosion(move: MoveRecord, variant: ChessVariant): Boolean =
        variant == ChessVariant.ATOMIC && (move.capturedPiece != null || move.isEnPassant)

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
        if (after.moves.size > before.moves.size) {
            return forMove(after.moves.last(), after.status, after.variant)
        }
        return null
    }
}
