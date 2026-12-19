package com.lokeachess.app.ui.screens.openings

import com.lokeachess.core.rust.AppliedMoveModel
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.rust.CoreCapability
import com.lokeachess.core.rust.CoreError
import com.lokeachess.core.rust.CoreMetadata
import com.lokeachess.core.rust.GameReplayModel
import com.lokeachess.core.rust.LegalMoveModel
import com.lokeachess.core.rust.ParsedPgnModel
import com.lokeachess.core.rust.PgnHeaderModel
import com.lokeachess.core.rust.PremoveStepModel
import com.lokeachess.core.rust.PremoveTargetModel

/** One line the fixture gateway can answer for, written down from the real core's output. */
internal data class FixtureLine(
    val name: String,
    val uci: List<String>,
    val san: List<String>,
    val fens: List<String>,
)

/**
 * Answers the explorer's replay and move calls from the lines the test declares. It plays no
 * chess: the rules live in the Rust core, which cannot load in a JVM test, so every position and
 * SAN in [LINES] was produced by the core and pasted here.
 */
internal class FixtureChessGateway(
    private val lines: List<FixtureLine> = LINES,
) : ChessCoreGateway {

    private val byMoves = lines.associateBy { it.uci.joinToString(" ") }

    /** The declared line for exactly these moves, or the longer declared line they start. */
    private fun lineFor(movesUci: List<String>): FixtureLine? {
        byMoves[movesUci.joinToString(" ")]?.let { return it }
        val longer = lines.firstOrNull {
            it.uci.size > movesUci.size && it.uci.subList(0, movesUci.size) == movesUci
        } ?: return null
        return longer.copy(
            uci = longer.uci.take(movesUci.size),
            san = longer.san.take(movesUci.size),
            fens = longer.fens.take(movesUci.size + 1),
        )
    }
    private val steps: Map<String, List<Step>> = buildMap {
        for (line in lines) {
            line.uci.forEachIndexed { index, uci ->
                val from = line.fens[index]
                put(from, get(from).orEmpty() + Step(uci, line.san[index], line.fens[index + 1]))
            }
        }
    }

    override suspend fun replayGameLine(
        initialFen: String?,
        movesUci: List<String>,
    ): Result<GameReplayModel> {
        val line = lineFor(movesUci)
            ?: return Result.failure(CoreError.InvalidInput("Unknown line $movesUci"))
        return Result.success(
            GameReplayModel(
                initialFen = line.fens.first(),
                currentPosition = snapshot(line.fens.last()),
                appliedMoves = line.uci.mapIndexed { index, uci ->
                    AppliedMoveModel(
                        uci = uci,
                        san = line.san[index],
                        fenBefore = line.fens[index],
                        fenAfter = line.fens[index + 1],
                        movedSide = if (index % 2 == 0) ChessSide.WHITE else ChessSide.BLACK,
                        capturedPiece = null,
                        promotion = null,
                        isCheck = false,
                        isCheckmate = false,
                        isStalemate = false,
                        isCastling = false,
                        isEnPassant = false,
                        positionAfter = snapshot(line.fens[index + 1]),
                    )
                },
            ),
        )
    }

    override suspend fun applyUciMove(fen: String, uci: String): Result<AppliedMoveModel> {
        val step = steps[fen]?.firstOrNull { it.uci == uci }
            ?: return Result.failure(CoreError.IllegalMove("No fixture move $uci from $fen"))
        return Result.success(
            AppliedMoveModel(
                uci = uci,
                san = step.san,
                fenBefore = fen,
                fenAfter = step.fenAfter,
                movedSide = if (fen.split(" ")[1] == "w") ChessSide.WHITE else ChessSide.BLACK,
                capturedPiece = null,
                promotion = null,
                isCheck = false,
                isCheckmate = false,
                isStalemate = false,
                isCastling = false,
                isEnPassant = false,
                positionAfter = snapshot(step.fenAfter),
            ),
        )
    }

    fun snapshot(fen: String): ChessPositionSnapshot = ChessPositionSnapshot(
        fen = fen,
        turn = if (fen.split(" ")[1] == "w") ChessSide.WHITE else ChessSide.BLACK,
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
        castlingRights = "-",
        enPassantSquare = null,
        pieces = emptyList(),
        legalMoves = LEGAL_MOVES[fen].orEmpty(),
        outcome = ChessOutcome.Ongoing,
    )

    override suspend fun getMetadata(): Result<CoreMetadata> = unsupported()

    override suspend fun verifyBridge(echoToken: String): Result<String> = unsupported()

    override suspend fun describeCapability(capability: CoreCapability): Result<String> = unsupported()

    override suspend fun getStandardStartFen(): Result<String> = Result.success(START_FEN)

    override suspend fun inspectPosition(fen: String): Result<ChessPositionSnapshot> =
        Result.success(snapshot(fen))

    override suspend fun premoveTargets(
        variant: ChessVariant,
        fen: String,
        fromSquare: String,
        assumed: List<PremoveStepModel>,
    ): Result<List<PremoveTargetModel>> = unsupported()

    override suspend fun applyMove(
        fen: String,
        fromSquare: String,
        toSquare: String,
        promotion: ChessPieceRole?,
    ): Result<AppliedMoveModel> = unsupported()

    override suspend fun parsePgn(pgn: String): Result<ParsedPgnModel> = unsupported()

    override suspend fun exportPgn(
        headers: List<PgnHeaderModel>,
        initialFen: String?,
        movesUci: List<String>,
        resultOverride: String?,
    ): Result<String> = unsupported()

    private fun <T> unsupported(): Result<T> =
        Result.failure(CoreError.UnsupportedCapability("not used by the explorer"))

    private data class Step(val uci: String, val san: String, val fenAfter: String)

    companion object {
        const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

        private const val AFTER_H3_FEN = "rnbqkbnr/pppppppp/8/8/8/7P/PPPPPPP1/RNBQKBNR b KQkq - 0 1"

        /** The two positions the tests tap moves on. */
        private val LEGAL_MOVES: Map<String, List<LegalMoveModel>> = mapOf(
            START_FEN to listOf("g1h3", "g1f3", "b1c3", "b1a3", "h2h3", "g2g3", "f2f3", "e2e3", "d2d3", "c2c3", "b2b3", "a2a3", "h2h4", "g2g4", "f2f4", "e2e4", "d2d4", "c2c4", "b2b4", "a2a4").map(::legalMove),
            AFTER_H3_FEN to listOf("g8h6", "g8f6", "b8c6", "b8a6", "h7h6", "g7g6", "f7f6", "e7e6", "d7d6", "c7c6", "b7b6", "a7a6", "h7h5", "g7g5", "f7f5", "e7e5", "d7d5", "c7c5", "b7b5", "a7a5").map(::legalMove),
        )

        private fun legalMove(uci: String) = LegalMoveModel(
            uci = uci,
            san = uci,
            fromSquare = uci.take(2),
            toSquare = uci.substring(2, 4),
            promotion = null,
            isCapture = false,
            isCastling = false,
            isEnPassant = false,
        )

        val LINES: List<FixtureLine> = listOf(
        FixtureLine(
            name = "START",
            uci = listOf(),
            san = listOf(),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            ),
        ),
        FixtureLine(
            name = "e4",
            uci = listOf("e2e4"),
            san = listOf("e4"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
            ),
        ),
        FixtureLine(
            name = "e4c5",
            uci = listOf("e2e4", "c7c5"),
            san = listOf("e4", "c5"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
                "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2",
            ),
        ),
        FixtureLine(
            name = "najdorf",
            uci = listOf("e2e4", "c7c5", "g1f3", "d7d6", "d2d4", "c5d4", "f3d4", "g8f6", "b1c3", "a7a6"),
            san = listOf("e4", "c5", "Nf3", "d6", "d4", "cxd4", "Nxd4", "Nf6", "Nc3", "a6"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
                "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2",
                "rnbqkbnr/pp1ppppp/8/2p5/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 1 2",
                "rnbqkbnr/pp2pppp/3p4/2p5/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 0 3",
                "rnbqkbnr/pp2pppp/3p4/2p5/3PP3/5N2/PPP2PPP/RNBQKB1R b KQkq - 0 3",
                "rnbqkbnr/pp2pppp/3p4/8/3pP3/5N2/PPP2PPP/RNBQKB1R w KQkq - 0 4",
                "rnbqkbnr/pp2pppp/3p4/8/3NP3/8/PPP2PPP/RNBQKB1R b KQkq - 0 4",
                "rnbqkb1r/pp2pppp/3p1n2/8/3NP3/8/PPP2PPP/RNBQKB1R w KQkq - 1 5",
                "rnbqkb1r/pp2pppp/3p1n2/8/3NP3/2N5/PPP2PPP/R1BQKB1R b KQkq - 2 5",
                "rnbqkb1r/1p2pppp/p2p1n2/8/3NP3/2N5/PPP2PPP/R1BQKB1R w KQkq - 0 6",
            ),
        ),
        FixtureLine(
            name = "adams",
            uci = listOf("e2e4", "c7c5", "g1f3", "d7d6", "d2d4", "c5d4", "f3d4", "g8f6", "b1c3", "a7a6", "h2h3"),
            san = listOf("e4", "c5", "Nf3", "d6", "d4", "cxd4", "Nxd4", "Nf6", "Nc3", "a6", "h3"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
                "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2",
                "rnbqkbnr/pp1ppppp/8/2p5/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 1 2",
                "rnbqkbnr/pp2pppp/3p4/2p5/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 0 3",
                "rnbqkbnr/pp2pppp/3p4/2p5/3PP3/5N2/PPP2PPP/RNBQKB1R b KQkq - 0 3",
                "rnbqkbnr/pp2pppp/3p4/8/3pP3/5N2/PPP2PPP/RNBQKB1R w KQkq - 0 4",
                "rnbqkbnr/pp2pppp/3p4/8/3NP3/8/PPP2PPP/RNBQKB1R b KQkq - 0 4",
                "rnbqkb1r/pp2pppp/3p1n2/8/3NP3/8/PPP2PPP/RNBQKB1R w KQkq - 1 5",
                "rnbqkb1r/pp2pppp/3p1n2/8/3NP3/2N5/PPP2PPP/R1BQKB1R b KQkq - 2 5",
                "rnbqkb1r/1p2pppp/p2p1n2/8/3NP3/2N5/PPP2PPP/R1BQKB1R w KQkq - 0 6",
                "rnbqkb1r/1p2pppp/p2p1n2/8/3NP3/2N4P/PPP2PP1/R1BQKB1R b KQkq - 0 6",
            ),
        ),
        FixtureLine(
            name = "qgd",
            uci = listOf("d2d4", "d7d5", "c2c4", "e7e6"),
            san = listOf("d4", "d5", "c4", "e6"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/3P4/8/PPP1PPPP/RNBQKBNR b KQkq - 0 1",
                "rnbqkbnr/ppp1pppp/8/3p4/3P4/8/PPP1PPPP/RNBQKBNR w KQkq - 0 2",
                "rnbqkbnr/ppp1pppp/8/3p4/2PP4/8/PP2PPPP/RNBQKBNR b KQkq - 0 2",
                "rnbqkbnr/ppp2ppp/4p3/3p4/2PP4/8/PP2PPPP/RNBQKBNR w KQkq - 0 3",
            ),
        ),
        FixtureLine(
            name = "qgdTransposed",
            uci = listOf("c2c4", "e7e6", "d2d4", "d7d5"),
            san = listOf("c4", "e6", "d4", "d5"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/2P5/8/PP1PPPPP/RNBQKBNR b KQkq - 0 1",
                "rnbqkbnr/pppp1ppp/4p3/8/2P5/8/PP1PPPPP/RNBQKBNR w KQkq - 0 2",
                "rnbqkbnr/pppp1ppp/4p3/8/2PP4/8/PP2PPPP/RNBQKBNR b KQkq - 0 2",
                "rnbqkbnr/ppp2ppp/4p3/3p4/2PP4/8/PP2PPPP/RNBQKBNR w KQkq - 0 3",
            ),
        ),
        FixtureLine(
            name = "anderssen",
            uci = listOf("a2a3"),
            san = listOf("a3"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/8/P7/1PPPPPPP/RNBQKBNR b KQkq - 0 1",
            ),
        ),
        FixtureLine(
            name = "knight",
            uci = listOf("g1f3"),
            san = listOf("Nf3"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/8/5N2/PPPPPPPP/RNBQKB1R b KQkq - 1 1",
            ),
        ),
        FixtureLine(
            name = "clemenz",
            uci = listOf("h2h3"),
            san = listOf("h3"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/8/7P/PPPPPPP1/RNBQKBNR b KQkq - 0 1",
            ),
        ),
        FixtureLine(
            name = "offBook",
            uci = listOf("h2h3", "h7h6"),
            san = listOf("h3", "h6"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/8/7P/PPPPPPP1/RNBQKBNR b KQkq - 0 1",
                "rnbqkbnr/ppppppp1/7p/8/8/7P/PPPPPPP1/RNBQKBNR w KQkq - 0 2",
            ),
        ),
        FixtureLine(
            name = "masonKeres",
            uci = listOf("e2e4", "e7e5", "f2f4", "e5f4", "b1c3"),
            san = listOf("e4", "e5", "f4", "exf4", "Nc3"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
                "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2",
                "rnbqkbnr/pppp1ppp/8/4p3/4PP2/8/PPPP2PP/RNBQKBNR b KQkq - 0 2",
                "rnbqkbnr/pppp1ppp/8/8/4Pp2/8/PPPP2PP/RNBQKBNR w KQkq - 0 3",
                "rnbqkbnr/pppp1ppp/8/8/4Pp2/2N5/PPPP2PP/R1BQKBNR b KQkq - 1 3",
            ),
        ),
        FixtureLine(
            name = "vanGeet",
            uci = listOf("b1c3", "e7e5", "f2f4", "e5f4", "e2e4"),
            san = listOf("Nc3", "e5", "f4", "exf4", "e4"),
            fens = listOf(
                "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
                "rnbqkbnr/pppppppp/8/8/8/2N5/PPPPPPPP/R1BQKBNR b KQkq - 1 1",
                "rnbqkbnr/pppp1ppp/8/4p3/8/2N5/PPPPPPPP/R1BQKBNR w KQkq - 0 2",
                "rnbqkbnr/pppp1ppp/8/4p3/5P2/2N5/PPPPP1PP/R1BQKBNR b KQkq - 0 2",
                "rnbqkbnr/pppp1ppp/8/8/5p2/2N5/PPPPP1PP/R1BQKBNR w KQkq - 0 3",
                "rnbqkbnr/pppp1ppp/8/8/4Pp2/2N5/PPPP2PP/R1BQKBNR b KQkq e3 0 3",
            ),
        ),
        )
    }
}
