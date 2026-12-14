package com.lokeachess.core.chess.analysis

import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.stockfish.EngineScore
import kotlin.math.exp

/**
 * Move quality categories, ordered by the priority used when classifying.
 * The order is meaningful: earlier entries win ties.
 */
enum class MoveClassification {
    BOOK,
    BRILLIANT,
    GREAT,
    BEST,
    MISS,
    BLUNDER,
    MISTAKE,
    INACCURACY,
    EXCELLENT,
    GOOD,
}

data class EngineVariationEvaluation(
    val moveUci: String,
    val score: EngineScore,
    val depth: Int? = null,
    val pvMovesUci: List<String> = emptyList(),
)

data class PositionEvaluation(
    val score: EngineScore,
    val bestMoveUci: String?,
    val variations: List<EngineVariationEvaluation> = emptyList(),
    val depth: Int? = null,
)

/**
 * Evidence gathered outside the classifier: how much material the mover
 * exposes and whether the opponent can actually take it.
 */
data class SacrificeEvidence(
    val materialLossCp: Int,
    val opponentCanCapture: Boolean,
)

data class MoveClassificationInput(
    val mover: ChessSide,
    val moveUci: String,
    val isBookMove: Boolean,
    val before: PositionEvaluation?,
    val after: PositionEvaluation?,
    val previousOpponentClassification: MoveClassification? = null,
    val sacrifice: SacrificeEvidence? = null,
)

data class ClassifiedMove(
    val classification: MoveClassification,
    val winProbabilityBefore: Double?,
    val winProbabilityAfter: Double?,
    val winProbabilityDrop: Double?,
    val bestMoveUci: String?,
)

/**
 * Classifies a move from the mover's point of view. Win probabilities are
 * percentages (0..100); drops are percentage points, never centipawns.
 *
 * Thresholds are inclusive at the lower bound:
 * - Blunder: drop >= 15
 * - Mistake: 10 <= drop < 15
 * - Inaccuracy: 5 <= drop < 10
 * - Good: 2 <= drop < 5
 * - Excellent: drop < 2 (including negative drops)
 */
object MoveClassifier {
    const val BLUNDER_DROP = 15.0
    const val MISTAKE_DROP = 10.0
    const val INACCURACY_DROP = 5.0
    const val GOOD_DROP = 2.0
    const val GREAT_SECOND_BEST_GAP = 10.0
    const val BRILLIANT_MATERIAL_LOSS_CP = 300
    const val BRILLIANT_MAX_PRE_WIN_PROBABILITY = 90.0

    fun classify(input: MoveClassificationInput): ClassifiedMove? {
        val before = input.before
        val after = input.after
        val bestMove = before?.bestMoveUci ?: before?.variations?.firstOrNull()?.moveUci

        val beforeWin = before?.let {
            winProbability(it.score, forSide = input.mover, sideToMove = input.mover)
        }
        val afterWin = after?.let {
            winProbability(
                it.score,
                forSide = input.mover,
                sideToMove = input.mover.opposite(),
            )
        }
        val drop = if (beforeWin != null && afterWin != null) beforeWin - afterWin else null

        if (input.isBookMove) {
            return ClassifiedMove(
                classification = MoveClassification.BOOK,
                winProbabilityBefore = beforeWin,
                winProbabilityAfter = afterWin,
                winProbabilityDrop = drop,
                bestMoveUci = bestMove,
            )
        }

        if (beforeWin == null || afterWin == null || drop == null || bestMove == null) {
            return null
        }

        val isBest = input.moveUci.equals(bestMove, ignoreCase = true)
        val nearBest = isBest || drop <= GOOD_DROP

        val classification = when {
            isBrilliant(input, beforeWin, nearBest) -> MoveClassification.BRILLIANT
            isGreat(before, input.mover, isBest) -> MoveClassification.GREAT
            isBest -> MoveClassification.BEST
            isMiss(input.previousOpponentClassification, isBest, drop) -> MoveClassification.MISS
            else -> classifyDrop(drop)
        }

        return ClassifiedMove(
            classification = classification,
            winProbabilityBefore = beforeWin,
            winProbabilityAfter = afterWin,
            winProbabilityDrop = drop,
            bestMoveUci = bestMove,
        )
    }

    /** Threshold-only classification used by [classify] and boundary tests. */
    fun classifyDrop(drop: Double): MoveClassification = when {
        drop >= BLUNDER_DROP -> MoveClassification.BLUNDER
        drop >= MISTAKE_DROP -> MoveClassification.MISTAKE
        drop >= INACCURACY_DROP -> MoveClassification.INACCURACY
        drop < GOOD_DROP -> MoveClassification.EXCELLENT
        else -> MoveClassification.GOOD
    }

    fun winProbability(
        score: EngineScore,
        forSide: ChessSide,
        sideToMove: ChessSide,
    ): Double {
        val sign = if (forSide == sideToMove) 1 else -1
        return when (score) {
            is EngineScore.Mate -> if (score.moves * sign > 0) 100.0 else 0.0
            is EngineScore.Centipawns -> {
                val cp = score.cp * sign
                50.0 + 50.0 * (2.0 / (1.0 + exp(-0.00368208 * cp)) - 1.0)
            }
        }
    }

    private fun isBrilliant(
        input: MoveClassificationInput,
        beforeWin: Double,
        nearBest: Boolean,
    ): Boolean {
        val sacrifice = input.sacrifice ?: return false
        return nearBest &&
            sacrifice.opponentCanCapture &&
            sacrifice.materialLossCp >= BRILLIANT_MATERIAL_LOSS_CP &&
            beforeWin < BRILLIANT_MAX_PRE_WIN_PROBABILITY
    }

    private fun isGreat(
        before: PositionEvaluation,
        mover: ChessSide,
        isBest: Boolean,
    ): Boolean {
        if (!isBest || before.variations.size < 2) return false
        val best = before.variations[0]
        val second = before.variations[1]
        val bestWin = winProbability(best.score, forSide = mover, sideToMove = mover)
        val secondWin = winProbability(second.score, forSide = mover, sideToMove = mover)
        return bestWin - secondWin >= GREAT_SECOND_BEST_GAP
    }

    private fun isMiss(
        previousOpponentClassification: MoveClassification?,
        isBest: Boolean,
        drop: Double,
    ): Boolean {
        val opponentErred = previousOpponentClassification == MoveClassification.MISTAKE ||
            previousOpponentClassification == MoveClassification.BLUNDER
        return opponentErred && !isBest && drop >= INACCURACY_DROP
    }
}
