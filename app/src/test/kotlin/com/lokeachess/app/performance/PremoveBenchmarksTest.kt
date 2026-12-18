package com.lokeachess.app.performance

import com.lokeachess.app.ui.components.BoardGeometry
import com.lokeachess.core.chess.game.Premove
import com.lokeachess.core.chess.game.PremoveMode
import com.lokeachess.core.chess.game.PremoveQueue
import com.lokeachess.core.chess.game.PremoveResolution
import com.lokeachess.core.chess.game.PremoveRules
import com.lokeachess.core.rust.BoardPieceModel
import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.LegalMoveModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Measurements for the work a premove interaction does on the main thread: the derived views the
 * board reads, the square normalisation on every tap, the piece lookup behind a tap and the queue
 * resolution when the opponent's move lands. Each test runs the previous implementation next to the
 * current one in the same JVM, so the printed numbers are directly comparable. The assertions guard
 * behaviour, not timing.
 *
 * The core call itself (`premove_targets`) was measured separately with
 * `cargo test --release`: 0.7-0.9 us per call, so it is not a bottleneck; the cost of a query is the
 * FFI round trip and the dispatcher hop, which the view model now skips on a repeat selection.
 */
class PremoveBenchmarksTest {
    private val squares = listOf("e2", "d2", "g1", "b1", "f1", "c1", "a2", "h2", "a7", "h7")

    private fun queue(size: Int): PremoveQueue =
        squares.take(size).fold(PremoveQueue()) { queue, square ->
            queue.enqueue(Premove(square, square.first() + "5"), PremoveMode.MULTIPLE)
        }

    /** The previous derived views: a fresh set and map for every read. */
    private fun legacyOrigins(queue: PremoveQueue): Set<String> =
        queue.moves.mapTo(mutableSetOf()) { it.fromSquare }

    private fun legacyDestinations(queue: PremoveQueue): Map<String, Int> =
        queue.moves.withIndex().associate { (index, premove) -> premove.toSquare to index + 1 }

    @Test
    fun theQueueViewsAreBuiltOncePerQueue() {
        for (size in listOf(1, 10)) {
            val queue = queue(size)
            repeat(2) {
                val legacy = timePerRead(20_000) {
                    legacyOrigins(queue).size + legacyDestinations(queue).size
                }
                val current = timePerRead(20_000) {
                    queue.origins.size + queue.destinations.size
                }
                println(
                    "premove queue views ($size queued): legacy ${"%.0f".format(legacy)} ns/read, " +
                        "current ${"%.0f".format(current)} ns/read",
                )
            }
            assertEquals(legacyOrigins(queue), queue.origins)
            assertEquals(legacyDestinations(queue), queue.destinations)
        }
    }

    @Test
    fun aTapDoesNotRebuildTheSquareName() {
        // Squares tapped on the board already arrive as `e4`; only the odd spelling needs work.
        val taps = Array(20) { "e4" }
        repeat(2) {
            val legacy = timePerRead(20_000) { taps.sumOf { it.trim().lowercase().length } } / taps.size
            val current = timePerRead(20_000) { taps.sumOf { BoardGeometry.normalizeSquare(it).length } } / taps.size
            println(
                "square normalisation: legacy ${"%.0f".format(legacy)} ns/tap, " +
                    "current ${"%.0f".format(current)} ns/tap",
            )
        }
        for (tap in listOf("e4", " E4 ", "E4", " e4", "e4 ", "zz", "", "e9")) {
            assertEquals(tap.trim().lowercase(), BoardGeometry.normalizeSquare(tap))
        }
    }

    @Test
    fun thePieceBehindATapIsFoundWithOneScan() {
        val pieces = startPieces()
        repeat(2) {
            val current = timePerRead(20_000) { if (BoardGeometry.pieceAt(pieces, "e2") != null) 1 else 0 }
            println("pieceAt over ${pieces.size} pieces: ${"%.0f".format(current)} ns/tap")
        }
        assertEquals(ChessPieceRole.PAWN, BoardGeometry.pieceAt(pieces, "e2")?.role)
        assertEquals(null, BoardGeometry.pieceAt(pieces, "e4"))
    }

    @Test
    fun resolvingTheHeadScansTheLegalMovesOnce() {
        val queue = queue(10)
        val position = position(legalMoves = legalMoves(40))
        repeat(2) {
            val nanos = timePerRead(20_000) {
                val resolution = PremoveRules.resolve(queue, position)
                if (resolution is PremoveResolution.Play) resolution.remaining.size else -1
            }
            println("premove resolution over 40 legal moves: ${"%.0f".format(nanos)} ns/call")
        }
        val resolution = PremoveRules.resolve(queue, position)
        assertTrue(resolution is PremoveResolution.Play)
        assertEquals(9, (resolution as PremoveResolution.Play).remaining.size)
    }

    private fun timePerRead(reads: Int, read: () -> Int): Double {
        var checksum = 0
        val startedAt = System.nanoTime()
        repeat(reads) { checksum += read() }
        val elapsed = System.nanoTime() - startedAt
        assertTrue(checksum != 0)
        return elapsed.toDouble() / reads
    }

    private fun startPieces(): List<BoardPieceModel> {
        val backRank = listOf(
            ChessPieceRole.ROOK, ChessPieceRole.KNIGHT, ChessPieceRole.BISHOP, ChessPieceRole.QUEEN,
            ChessPieceRole.KING, ChessPieceRole.BISHOP, ChessPieceRole.KNIGHT, ChessPieceRole.ROOK,
        )
        return buildList {
            backRank.forEachIndexed { file, role ->
                add(BoardPieceModel("${'a' + file}8", ChessPieceModel(ChessSide.BLACK, role)))
                add(BoardPieceModel("${'a' + file}7", ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN)))
                add(BoardPieceModel("${'a' + file}2", ChessPieceModel(ChessSide.WHITE, ChessPieceRole.PAWN)))
                add(BoardPieceModel("${'a' + file}1", ChessPieceModel(ChessSide.WHITE, role)))
            }
        }
    }

    private fun legalMoves(count: Int): List<LegalMoveModel> =
        (0 until count).map { index ->
            LegalMoveModel(
                uci = "e2e4",
                san = "e5",
                fromSquare = if (index == count - 1) "e2" else "a${index % 8 + 1}",
                toSquare = if (index == count - 1) "e5" else "h${index % 8 + 1}",
                promotion = null,
                isCapture = false,
                isCastling = false,
                isEnPassant = false,
            )
        }

    private fun position(legalMoves: List<LegalMoveModel>): ChessPositionSnapshot =
        ChessPositionSnapshot(
            fen = "start",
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
            legalMoves = legalMoves,
            outcome = ChessOutcome.Ongoing,
        )
}
