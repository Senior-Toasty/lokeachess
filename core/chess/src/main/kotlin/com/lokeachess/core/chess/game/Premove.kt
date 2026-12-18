package com.lokeachess.core.chess.game

import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.rust.LegalMoveModel

data class Premove(
    val fromSquare: String,
    val toSquare: String,
    val promotion: ChessPieceRole? = null,
)

/**
 * A square the core offers for a premove. [promotes] is true when the premove lands a pawn on the
 * last rank, so the UI can ask which piece to promote to before queueing.
 */
data class PremoveTarget(
    val square: String,
    val promotes: Boolean,
)

/** How many premoves the player may queue. */
enum class PremoveMode {
    OFF,
    ONE,
    MULTIPLE,
}

/**
 * The premoves queued while the opponent is thinking, in the order they were made. Square names
 * are the board's own, so the queue survives a board flip.
 */
data class PremoveQueue(val moves: List<Premove> = emptyList()) {

    val isEmpty: Boolean get() = moves.isEmpty()

    val size: Int get() = moves.size

    /**
     * Squares a queued premove starts from. The board reads this for all 64 squares on every
     * recomposition, so it is built once per queue instead of once per read. Treat it as
     * read-only: every queue instance hands out the same set.
     */
    val origins: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        moves.mapTo(HashSet(moves.size * 2)) { it.fromSquare }
    }

    /** Destination square to its one-based place in the queue. Built once per queue. */
    val destinations: Map<String, Int> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val map = LinkedHashMap<String, Int>(moves.size * 2)
        moves.forEachIndexed { index, premove -> map[premove.toSquare] = index + 1 }
        map
    }

    /**
     * Adds [premove] when [mode] allows it. In [PremoveMode.ONE] a new premove replaces the queued
     * one, and the same piece cannot be premoved twice in a row, because the second premove would
     * start from a square the piece is about to leave.
     */
    fun enqueue(premove: Premove, mode: PremoveMode): PremoveQueue = when {
        mode == PremoveMode.OFF -> this
        moves.lastOrNull()?.fromSquare == premove.fromSquare && mode == PremoveMode.MULTIPLE -> this
        mode == PremoveMode.ONE -> copy(moves = listOf(premove))
        moves.size >= MAX_QUEUED -> this
        else -> copy(moves = moves + premove)
    }

    fun dropFirst(): PremoveQueue = copy(moves = moves.drop(1))

    companion object {
        const val MAX_QUEUED = 10
    }
}

/** Why premoves are, or are not, available right now. */
enum class PremoveAvailability {
    AVAILABLE,
    TURNED_OFF,
    NO_PREMOVES_IN_THIS_VARIANT,
    NOT_THE_OPPONENTS_TURN,
    ONLY_AGAINST_THE_COMPUTER,
}

/** What to do with the queue once the opponent has moved. */
sealed interface PremoveResolution {
    /** The first queued premove can be played now; the rest stays queued. */
    data class Play(val premove: Premove, val remaining: PremoveQueue) : PremoveResolution

    /** The first queued premove cannot be played, so the whole plan is dropped. */
    data object DropAll : PremoveResolution

    /** Nothing is queued. */
    data object Idle : PremoveResolution
}

object PremoveRules {
    fun matches(move: LegalMoveModel, premove: Premove): Boolean =
        move.fromSquare == premove.fromSquare &&
            move.toSquare == premove.toSquare &&
            move.promotion == premove.promotion

    fun isPlayable(premove: Premove, position: ChessPositionSnapshot): Boolean =
        position.outcome == ChessOutcome.Ongoing &&
            position.legalMoves.any { matches(it, premove) }

    fun targets(targets: List<PremoveTarget>): Set<String> = targets.map { it.square }.toSet()

    /** Promotion choices for a premove that lands on the last rank, otherwise none. */
    fun promotionChoices(target: PremoveTarget?): List<ChessPieceRole> =
        if (target?.promotes == true) PROMOTION_CHOICES else emptyList()

    /**
     * Premoves are played one at a time: only the head of the queue is tried, because the squares
     * of the premoves behind it were chosen against a position that does not exist yet. When the
     * head cannot be played the whole queue is dropped, since the plan it was built for is gone.
     */
    fun resolve(queue: PremoveQueue, position: ChessPositionSnapshot): PremoveResolution {
        val head = queue.moves.firstOrNull() ?: return PremoveResolution.Idle
        return if (isPlayable(head, position)) {
            PremoveResolution.Play(head, queue.dropFirst())
        } else {
            PremoveResolution.DropAll
        }
    }

    /**
     * A premove needs an opponent whose move the player cannot see. Against the computer that is
     * every move of its turn; online play would only allow it while the opponent is on move, and
     * this app has no online play, so the computer is the only opponent. Duck Chess is out
     * because a premove cannot know where the duck will land, and drops are out because a pocket
     * tap is not a board square.
     */
    fun availability(
        mode: PremoveMode,
        isComputerGame: Boolean,
        gameOngoing: Boolean,
        isPlayerTurn: Boolean,
        variant: ChessVariant,
    ): PremoveAvailability = when {
        mode == PremoveMode.OFF -> PremoveAvailability.TURNED_OFF
        variant.isCustomRulesVariant -> PremoveAvailability.NO_PREMOVES_IN_THIS_VARIANT
        !gameOngoing -> PremoveAvailability.NOT_THE_OPPONENTS_TURN
        !isComputerGame -> PremoveAvailability.ONLY_AGAINST_THE_COMPUTER
        isPlayerTurn -> PremoveAvailability.NOT_THE_OPPONENTS_TURN
        else -> PremoveAvailability.AVAILABLE
    }

    /** True when [square] belongs to the queued premoves, so tapping it cancels them. */
    fun isCancelTap(queue: PremoveQueue, square: String): Boolean =
        queue.moves.any { it.fromSquare == square || it.toSquare == square }

    private val PROMOTION_CHOICES = listOf(
        ChessPieceRole.QUEEN,
        ChessPieceRole.ROOK,
        ChessPieceRole.BISHOP,
        ChessPieceRole.KNIGHT,
    )
}
