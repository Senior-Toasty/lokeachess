package com.lokeachess.core.chess.analysis

import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.stockfish.EngineScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.ln

class MoveClassifierTest {

    private val mover = ChessSide.WHITE

    @Test
    fun winProbabilityUsesMoverPerspective() {
        val cp100 = EngineScore.Centipawns(100)
        val white = MoveClassifier.winProbability(cp100, ChessSide.WHITE, ChessSide.WHITE)
        val black = MoveClassifier.winProbability(cp100, ChessSide.BLACK, ChessSide.WHITE)
        assertEquals(100.0, white + black, 0.0001)
        assertEquals(50.0, MoveClassifier.winProbability(EngineScore.Centipawns(0), ChessSide.WHITE, ChessSide.WHITE), 0.0001)
    }

    @Test
    fun mateScoresAreTerminal() {
        assertEquals(
            100.0,
            MoveClassifier.winProbability(EngineScore.Mate(3), ChessSide.WHITE, ChessSide.WHITE),
            0.0,
        )
        assertEquals(
            0.0,
            MoveClassifier.winProbability(EngineScore.Mate(3), ChessSide.BLACK, ChessSide.WHITE),
            0.0,
        )
    }

    @Test
    fun bookMoveWinsEvenWithoutEngineData() {
        val result = MoveClassifier.classify(
            input(isBook = true, before = null, after = null),
        )
        assertEquals(MoveClassification.BOOK, result?.classification)
    }

    @Test
    fun bestMoveIsClassifiedBest() {
        val result = classifyMove(beforeWin = 60.0, afterWin = 59.0, best = "e2e4", move = "e2e4")
        assertEquals(MoveClassification.BEST, result?.classification)
    }

    @Test
    fun blunderBoundaryIsInclusive() {
        assertEquals(MoveClassification.BLUNDER, MoveClassifier.classifyDrop(15.0))
        assertEquals(MoveClassification.MISTAKE, MoveClassifier.classifyDrop(14.999))
    }

    @Test
    fun mistakeBoundaryIsInclusive() {
        assertEquals(MoveClassification.MISTAKE, MoveClassifier.classifyDrop(10.0))
        assertEquals(MoveClassification.INACCURACY, MoveClassifier.classifyDrop(9.999))
    }

    @Test
    fun inaccuracyBoundaryIsInclusive() {
        assertEquals(MoveClassification.INACCURACY, MoveClassifier.classifyDrop(5.0))
        assertEquals(MoveClassification.GOOD, MoveClassifier.classifyDrop(4.999))
    }

    @Test
    fun goodBoundaryIsInclusive() {
        assertEquals(MoveClassification.GOOD, MoveClassifier.classifyDrop(2.0))
        assertEquals(MoveClassification.EXCELLENT, MoveClassifier.classifyDrop(1.999))
    }

    @Test
    fun negativeDropIsExcellent() {
        assertEquals(MoveClassification.EXCELLENT, classifyMove(50.0, 55.0)?.classification)
    }

    @Test
    fun greatRequiresSecondBestToBeTenPointsWorse() {
        val before = PositionEvaluation(
            score = EngineScore.Centipawns(cpForWin(80.0)),
            bestMoveUci = "e2e4",
            variations = listOf(
                EngineVariationEvaluation("e2e4", EngineScore.Centipawns(cpForWin(80.0))),
                EngineVariationEvaluation("d2d4", EngineScore.Centipawns(cpForWin(69.9))),
            ),
        )
        val result = MoveClassifier.classify(
            MoveClassificationInput(
                mover = mover,
                moveUci = "e2e4",
                isBookMove = false,
                before = before,
                after = afterForMoverWin(79.0),
            ),
        )
        assertEquals(MoveClassification.GREAT, result?.classification)
    }

    @Test
    fun greatIsNotClaimedWithOnlyOneVariation() {
        val before = PositionEvaluation(
            score = EngineScore.Centipawns(cpForWin(80.0)),
            bestMoveUci = "e2e4",
            variations = listOf(
                EngineVariationEvaluation("e2e4", EngineScore.Centipawns(cpForWin(80.0))),
            ),
        )
        val result = MoveClassifier.classify(
            MoveClassificationInput(
                mover = mover,
                moveUci = "e2e4",
                isBookMove = false,
                before = before,
                after = afterForMoverWin(79.0),
            ),
        )
        assertEquals(MoveClassification.BEST, result?.classification)
    }

    @Test
    fun brilliantRequiresSoundSacrificeAndNotAlreadyWinning() {
        val result = classifyMove(
            beforeWin = 60.0,
            afterWin = 59.0,
            best = "g1f3",
            move = "g1f3",
            sacrifice = SacrificeEvidence(materialLossCp = 320, opponentCanCapture = true),
        )
        assertEquals(MoveClassification.BRILLIANT, result?.classification)
    }

    @Test
    fun brilliantIsRejectedWhenAlreadyWinningEasily() {
        val result = classifyMove(
            beforeWin = 95.0,
            afterWin = 94.0,
            best = "g1f3",
            move = "g1f3",
            sacrifice = SacrificeEvidence(materialLossCp = 320, opponentCanCapture = true),
        )
        assertEquals(MoveClassification.BEST, result?.classification)
    }

    @Test
    fun brilliantIsRejectedWhenOpponentCannotCapture() {
        val result = classifyMove(
            beforeWin = 60.0,
            afterWin = 59.0,
            best = "g1f3",
            move = "g1f3",
            sacrifice = SacrificeEvidence(materialLossCp = 320, opponentCanCapture = false),
        )
        assertEquals(MoveClassification.BEST, result?.classification)
    }

    @Test
    fun missRequiresPreviousOpponentErrorAndDrop() {
        val result = classifyMove(
            beforeWin = 70.0,
            afterWin = 62.0,
            best = "e2e4",
            move = "d2d4",
            previous = MoveClassification.BLUNDER,
        )
        assertEquals(MoveClassification.MISS, result?.classification)
    }

    @Test
    fun missDoesNotOverrideBestMove() {
        val result = classifyMove(
            beforeWin = 70.0,
            afterWin = 69.0,
            best = "e2e4",
            move = "e2e4",
            previous = MoveClassification.BLUNDER,
        )
        assertEquals(MoveClassification.BEST, result?.classification)
    }

    @Test
    fun missingEngineInformationReturnsNull() {
        assertNull(classifyMove(beforeWin = null, afterWin = 60.0))
        assertNull(classifyMove(beforeWin = 60.0, afterWin = null))
        assertNull(
            MoveClassifier.classify(
                MoveClassificationInput(
                    mover = mover,
                    moveUci = "e2e4",
                    isBookMove = false,
                    before = PositionEvaluation(EngineScore.Centipawns(0), bestMoveUci = null),
                    after = afterForMoverWin(50.0),
                ),
            ),
        )
    }

    @Test
    fun losingMateIsBlunder() {
        val before = PositionEvaluation(
            score = EngineScore.Mate(3),
            bestMoveUci = "e2e4",
            variations = listOf(EngineVariationEvaluation("e2e4", EngineScore.Mate(3))),
        )
        val after = PositionEvaluation(
            score = EngineScore.Mate(2),
            bestMoveUci = "e7e5",
        )
        val result = MoveClassifier.classify(
            MoveClassificationInput(
                mover = mover,
                moveUci = "d2d4",
                isBookMove = false,
                before = before,
                after = after,
            ),
        )
        assertEquals(MoveClassification.BLUNDER, result?.classification)
    }

    private fun classifyMove(
        beforeWin: Double?,
        afterWin: Double?,
        best: String = "e2e4",
        move: String = "d2d4",
        previous: MoveClassification? = null,
        sacrifice: SacrificeEvidence? = null,
    ): ClassifiedMove? = MoveClassifier.classify(
        MoveClassificationInput(
            mover = mover,
            moveUci = move,
            isBookMove = false,
            before = beforeWin?.let { evaluationForMoverWin(it, best) },
            after = afterWin?.let { afterForMoverWin(it) },
            previousOpponentClassification = previous,
            sacrifice = sacrifice,
        ),
    )

    private fun input(
        isBook: Boolean,
        before: PositionEvaluation?,
        after: PositionEvaluation?,
    ) = MoveClassificationInput(
        mover = mover,
        moveUci = "e2e4",
        isBookMove = isBook,
        before = before,
        after = after,
    )

    private fun evaluationForMoverWin(win: Double, best: String) = PositionEvaluation(
        score = EngineScore.Centipawns(cpForWin(win)),
        bestMoveUci = best,
        variations = listOf(EngineVariationEvaluation(best, EngineScore.Centipawns(cpForWin(win)))),
    )

    private fun afterForMoverWin(win: Double) = PositionEvaluation(
        score = EngineScore.Centipawns(cpForWin(100.0 - win)),
        bestMoveUci = "e7e5",
    )

    private fun cpForWin(win: Double): Int {
        val p = (win - 50.0) / 50.0
        return (ln((1.0 - p) / (1.0 + p)) / -0.00368208).toInt()
    }
}
