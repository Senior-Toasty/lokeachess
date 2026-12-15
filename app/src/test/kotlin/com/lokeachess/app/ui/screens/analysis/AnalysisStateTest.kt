package com.lokeachess.app.ui.screens.analysis

import com.lokeachess.core.rust.ChessDrawReason
import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisStateTest {

    private fun snapshot(
        fen: String = "start",
        outcome: ChessOutcome = ChessOutcome.Ongoing,
    ) = ChessPositionSnapshot(
        fen = fen,
        turn = ChessSide.WHITE,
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
        pieces = emptyList(),
        legalMoves = emptyList(),
        outcome = outcome,
    )

    private fun node(id: Long, parent: Long?, uci: String?, san: String?, ply: Int, depth: Int) =
        AnalysisNode(
            id = id,
            parentId = parent,
            uci = uci,
            san = san,
            fen = "fen-$id",
            ply = ply,
            depth = depth,
            snapshot = snapshot("fen-$id"),
        )

    private val tree = listOf(
        node(0, null, null, null, 0, 0),
        node(1, 0, "e2e4", "e4", 1, 1),
        node(2, 1, "e7e5", "e5", 2, 2),
        node(3, 1, "c7c5", "c5", 2, 2),
    )

    @Test
    fun currentPathFollowsParents() {
        val state = AnalysisUiState(nodes = tree, currentNodeId = 2)
        assertEquals(listOf(0L, 1L, 2L), state.currentPath.map { it.id })
        assertEquals(listOf("e4", "e5"), state.sanMoves)
        assertTrue(state.canGoBack)
        assertFalse(state.canGoForward)
    }

    @Test
    fun branchChildrenAreExposed() {
        val state = AnalysisUiState(nodes = tree, currentNodeId = 1)
        assertEquals(listOf(2L, 3L), state.childrenOf(1).map { it.id })
        assertTrue(state.canGoForward)
    }

    @Test
    fun lastMoveSquaresIgnoreDrops() {
        assertEquals(
            setOf("e2", "e4"),
            AnalysisUiState(nodes = listOf(node(1, 0, "e2e4", "e4", 1, 1)), currentNodeId = 1).lastMoveSquares,
        )
        assertTrue(
            AnalysisUiState(nodes = listOf(node(1, 0, "P@e4", "P@e4", 1, 1)), currentNodeId = 1).lastMoveSquares.isEmpty(),
        )
    }

    @Test
    fun variantDefaultsToStandard() {
        assertEquals(ChessVariant.STANDARD, AnalysisUiState().variant)
    }

    @Test
    fun finishedGameShowsItsResult() {
        val mate = node(1, 0, "e2e4", "e4", 1, 1).copy(
            snapshot = snapshot("mate", ChessOutcome.Checkmate(ChessSide.BLACK)),
        )
        assertEquals(
            "Black wins by checkmate",
            AnalysisUiState(nodes = listOf(mate), currentNodeId = 1).resultText,
        )
    }

    @Test
    fun loadedResultSurvivesNavigationToEarlierNodes() {
        val state = AnalysisUiState(
            nodes = tree,
            currentNodeId = 1,
            gameResult = "White wins",
        )
        assertEquals("White wins", state.resultText)
    }

    @Test
    fun drawReasonIsReadable() {
        assertEquals(
            "Draw by stalemate",
            ChessOutcome.Draw(ChessDrawReason.STALEMATE).describeOutcome(),
        )
    }
}
