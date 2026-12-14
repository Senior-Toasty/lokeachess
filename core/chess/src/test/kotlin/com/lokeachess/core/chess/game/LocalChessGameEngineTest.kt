package com.lokeachess.core.chess.game

import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.clock.MonotonicTimeSource
import com.lokeachess.core.rust.AppliedMoveModel
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessDrawReason
import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPieceModel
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
import com.lokeachess.core.stockfish.DifficultyLevel
import com.lokeachess.core.stockfish.EngineConfiguration
import com.lokeachess.core.stockfish.EngineInfo
import com.lokeachess.core.stockfish.EngineLifecycleState
import com.lokeachess.core.stockfish.EngineScore
import com.lokeachess.core.stockfish.EngineSearchLimits
import com.lokeachess.core.stockfish.EngineSearchResult
import com.lokeachess.core.stockfish.PrincipalVariation
import com.lokeachess.core.stockfish.StockfishEngine
import com.lokeachess.core.stockfish.StockfishError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalChessGameEngineTest {

    private class FakeTimeSource(var nowMs: Long = 1_000L) : MonotonicTimeSource {
        override fun elapsedRealtimeMs(): Long = nowMs
    }

    private class InMemoryPersistenceStore : GamePersistenceStore {
        private val games = LinkedHashMap<String, PersistedGameSnapshot>()
        private val gamesFlow = MutableStateFlow<List<GameSummary>>(emptyList())
        private var settings = GameSettings()

        override suspend fun createGame(snapshot: PersistedGameSnapshot) {
            games[snapshot.gameId] = snapshot
            publish()
        }

        override suspend fun recordMove(
            updatedGame: PersistedGameSnapshot,
            newMove: MoveRecord,
            truncateFromPly: Int,
        ) {
            val existing = games[updatedGame.gameId]?.moves.orEmpty()
            val updatedMoves = existing.filter { it.plyIndex <= truncateFromPly } + newMove
            games[updatedGame.gameId] = updatedGame.copy(moves = updatedMoves)
            publish()
        }

        override suspend fun updateGameState(updatedGame: PersistedGameSnapshot) {
            val existingMoves = games[updatedGame.gameId]?.moves ?: updatedGame.moves
            games[updatedGame.gameId] = updatedGame.copy(moves = existingMoves)
            publish()
        }

        override suspend fun getGame(gameId: String): PersistedGameSnapshot? = games[gameId]

        override suspend fun getLatestOngoingGame(): PersistedGameSnapshot? =
            games.values.filter { it.status == GameStatus.ONGOING }.maxByOrNull { it.updatedAtEpochMs }

        override fun observeSavedGames(): Flow<List<GameSummary>> = gamesFlow

        override suspend fun deleteGame(gameId: String) {
            games.remove(gameId)
            publish()
        }

        override suspend fun getSettings(): GameSettings = settings

        override suspend fun saveSettings(settings: GameSettings) {
            this.settings = settings
        }

        private fun publish() {
            gamesFlow.value = games.values.map {
                GameSummary(
                    gameId = it.gameId,
                    whitePlayerName = it.whitePlayerName,
                    blackPlayerName = it.blackPlayerName,
                    currentFen = it.currentFen,
                    currentPly = it.currentPly,
                    status = it.status,
                    winner = it.winner,
                    drawReason = it.drawReason,
                    clockConfig = it.clockConfig,
                    whiteRemainingMs = it.whiteRemainingMs,
                    blackRemainingMs = it.blackRemainingMs,
                    updatedAtEpochMs = it.updatedAtEpochMs,
                )
            }
        }
    }

    /**
     * Deterministic rule-table fake gateway modeling real chess state transitions for JVM engine tests
     * (authoritative shakmaty rules are verified separately by `cargo test`).
     */
    private class ScriptedRuleGateway : ChessCoreGateway {
        private val startFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        private val afterE4 = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"
        private val afterE5 = "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2"
        private val afterNf3 = "rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 1 2"
        private val afterD4 = "rnbqkbnr/pppp1ppp/8/4p3/3PP3/8/PPP2PPP/RNBQKBNR b KQkq - 0 2"

        override suspend fun getMetadata(): Result<CoreMetadata> =
            Result.failure(CoreError.UnsupportedCapability("test"))

        override suspend fun verifyBridge(echoToken: String): Result<String> =
            Result.success(echoToken)

        override suspend fun describeCapability(capability: CoreCapability): Result<String> =
            Result.success(capability.id)

        override suspend fun getStandardStartFen(): Result<String> = Result.success(startFen)

        override suspend fun inspectPosition(fen: String): Result<ChessPositionSnapshot> =
            Result.success(snapshotFor(fen))

        override suspend fun getVariantStartFen(variant: ChessVariant, seed: Long): Result<String> =
            Result.success(startFen)

        override suspend fun inspectVariantPosition(
            variant: ChessVariant,
            fen: String,
        ): Result<ChessPositionSnapshot> = Result.success(snapshotFor(fen).copy(variant = variant))

        override suspend fun applyVariantMove(
            variant: ChessVariant,
            fen: String,
            fromSquare: String,
            toSquare: String,
            promotion: ChessPieceRole?,
        ): Result<AppliedMoveModel> = applyMove(fen, fromSquare, toSquare, promotion)

        override suspend fun applyVariantUciMove(
            variant: ChessVariant,
            fen: String,
            uci: String,
        ): Result<AppliedMoveModel> = applyUciMove(fen, uci)

        override suspend fun replayVariantGameLine(
            variant: ChessVariant,
            initialFen: String?,
            movesUci: List<String>,
        ): Result<GameReplayModel> = replayGameLine(initialFen, movesUci)

        override suspend fun applyMove(
            fen: String,
            fromSquare: String,
            toSquare: String,
            promotion: ChessPieceRole?,
        ): Result<AppliedMoveModel> {
            val uci = "$fromSquare$toSquare"
            return applyUciMove(fen, uci)
        }

        override suspend fun applyUciMove(fen: String, uci: String): Result<AppliedMoveModel> {
            return when (fen to uci) {
                startFen to "e2e4" -> Result.success(
                    moveResult(
                        uci = "e2e4",
                        san = "e4",
                        before = fen,
                        after = afterE4,
                        side = ChessSide.WHITE,
                        captured = null,
                    ),
                )
                afterE4 to "e7e5" -> Result.success(
                    moveResult(
                        uci = "e7e5",
                        san = "e5",
                        before = fen,
                        after = afterE5,
                        side = ChessSide.BLACK,
                        captured = null,
                    ),
                )
                afterE5 to "g1f3" -> Result.success(
                    moveResult(
                        uci = "g1f3",
                        san = "Nf3",
                        before = fen,
                        after = afterNf3,
                        side = ChessSide.WHITE,
                        captured = null,
                    ),
                )
                afterE5 to "d2d4" -> Result.success(
                    moveResult(
                        uci = "d2d4",
                        san = "d4",
                        before = fen,
                        after = afterD4,
                        side = ChessSide.WHITE,
                        captured = ChessPieceModel(ChessSide.BLACK, ChessPieceRole.PAWN),
                    ),
                )
                else -> Result.failure(CoreError.IllegalMove("Illegal move '$uci' at '$fen'"))
            }
        }

        override suspend fun replayGameLine(
            initialFen: String?,
            movesUci: List<String>,
        ): Result<GameReplayModel> {
            var currentFen = initialFen ?: startFen
            val applied = mutableListOf<AppliedMoveModel>()
            for (uci in movesUci) {
                val res = applyUciMove(currentFen, uci).getOrElse { return Result.failure(it) }
                applied.add(res)
                currentFen = res.fenAfter
            }
            return Result.success(
                GameReplayModel(
                    initialFen = initialFen ?: startFen,
                    currentPosition = snapshotFor(currentFen),
                    appliedMoves = applied,
                ),
            )
        }

        override suspend fun parsePgn(pgn: String): Result<ParsedPgnModel> =
            if (pgn.contains("1. e4 e5")) {
                Result.success(
                    ParsedPgnModel(
                        headers = listOf(
                            PgnHeaderModel("White", "Kasparov"),
                            PgnHeaderModel("Black", "Karpov"),
                        ),
                        initialFen = startFen,
                        movesUci = listOf("e2e4", "e7e5"),
                        movesSan = listOf("e4", "e5"),
                        finalFen = afterE5,
                        resultTag = "*",
                        outcome = ChessOutcome.Ongoing,
                    ),
                )
            } else {
                Result.failure(CoreError.InvalidPgn("Invalid PGN"))
            }

        override suspend fun exportPgn(
            headers: List<PgnHeaderModel>,
            initialFen: String?,
            movesUci: List<String>,
            resultOverride: String?,
        ): Result<String> = Result.success(movesUci.joinToString(" "))

        private fun moveResult(
            uci: String,
            san: String,
            before: String,
            after: String,
            side: ChessSide,
            captured: ChessPieceModel?,
        ) = AppliedMoveModel(
            uci = uci,
            san = san,
            fenBefore = before,
            fenAfter = after,
            movedSide = side,
            capturedPiece = captured,
            promotion = null,
            isCheck = false,
            isCheckmate = false,
            isStalemate = false,
            isCastling = false,
            isEnPassant = false,
            positionAfter = snapshotFor(after),
        )

        private fun snapshotFor(fen: String): ChessPositionSnapshot {
            val turn = if (fen.contains(" w ")) ChessSide.WHITE else ChessSide.BLACK
            val legalMoves = when (fen) {
                startFen -> listOf(
                    LegalMoveModel("e2e4", "e4", "e2", "e4", null, false, false, false, null),
                )
                afterE4 -> listOf(
                    LegalMoveModel("e7e5", "e5", "e7", "e5", null, false, false, false, null),
                )
                afterE5 -> listOf(
                    LegalMoveModel("g1f3", "Nf3", "g1", "f3", null, false, false, false, null),
                    LegalMoveModel("d2d4", "d4", "d2", "d4", null, true, false, false, ChessPieceRole.PAWN),
                )
                else -> emptyList()
            }
            return ChessPositionSnapshot(
                fen = fen,
                turn = turn,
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
    }

    @Test
    fun turnSwitchingUndoRedoAndBranchingRestoreFullStateAndClocks() = runTest {
        val timeSource = FakeTimeSource(0L)
        val store = InMemoryPersistenceStore()
        val engine = LocalChessGameEngine(
            rustCore = ScriptedRuleGateway(),
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
            idGenerator = { "game-1" },
        )

        val created = engine.createNewGame(
            whitePlayerName = "Alice",
            blackPlayerName = "Bob",
            clockConfig = ChessClockConfig(baseTimeMs = 60_000L, incrementMs = 1_000L),
            startClockImmediately = true,
        ).getOrThrow()
        assertEquals(ChessSide.WHITE, created.position.turn)
        assertFalse(created.canUndo)

        // Illegal move is rejected without mutating state
        val illegal = engine.submitMove("e2", "e5")
        assertTrue(illegal.isFailure)
        assertEquals(0, engine.activeGame.value?.currentPly)

        // Ply 1: White spends 2s -> 60_000 - 2_000 + 1_000 = 59_000
        timeSource.nowMs = 2_000L
        val after1 = engine.submitMove("e2", "e4").getOrThrow()
        assertEquals(1, after1.currentPly)
        assertEquals(ChessSide.BLACK, after1.position.turn)
        assertEquals(59_000L, after1.clock.whiteRemainingMs)
        assertEquals(60_000L, after1.clock.blackRemainingMs)

        // Ply 2: Black spends 3s -> 60_000 - 3_000 + 1_000 = 58_000
        timeSource.nowMs = 5_000L
        val after2 = engine.submitMove("e7", "e5").getOrThrow()
        assertEquals(2, after2.currentPly)
        assertEquals(ChessSide.WHITE, after2.position.turn)
        assertEquals(59_000L, after2.clock.whiteRemainingMs)
        assertEquals(58_000L, after2.clock.blackRemainingMs)

        // Undo ply 2 -> restores exact clock before Black moved (59_000 / 60_000) and Black's turn
        val afterUndo = engine.undo().getOrThrow()
        assertEquals(1, afterUndo.currentPly)
        assertEquals(ChessSide.BLACK, afterUndo.position.turn)
        assertEquals(59_000L, afterUndo.clock.whiteRemainingMs)
        assertEquals(60_000L, afterUndo.clock.blackRemainingMs)
        assertTrue(afterUndo.canRedo)

        // Undo ply 1 -> restores exact initial clocks (60_000 / 60_000) and White's turn
        val afterUndoToStart = engine.undo().getOrThrow()
        assertEquals(0, afterUndoToStart.currentPly)
        assertEquals(ChessSide.WHITE, afterUndoToStart.position.turn)
        assertEquals(60_000L, afterUndoToStart.clock.whiteRemainingMs)
        assertEquals(60_000L, afterUndoToStart.clock.blackRemainingMs)
        assertFalse(afterUndoToStart.canUndo)
        assertTrue(afterUndoToStart.canRedo)

        // Redo ply 1 then ply 2 -> restores 59_000 / 58_000 and White's turn
        val afterRedo1 = engine.redo().getOrThrow()
        assertEquals(1, afterRedo1.currentPly)
        assertEquals(59_000L, afterRedo1.clock.whiteRemainingMs)
        assertEquals(60_000L, afterRedo1.clock.blackRemainingMs)
        val afterRedo = engine.redo().getOrThrow()
        assertEquals(2, afterRedo.currentPly)
        assertEquals(ChessSide.WHITE, afterRedo.position.turn)
        assertEquals(59_000L, afterRedo.clock.whiteRemainingMs)
        assertEquals(58_000L, afterRedo.clock.blackRemainingMs)
        assertFalse(afterRedo.canRedo)

        // Ply 3: g1f3, then undo back to ply 2 and play d2d4 -> truncates redo tail
        engine.submitMove("g1", "f3").getOrThrow()
        engine.undo().getOrThrow()
        val branched = engine.submitMove("d2", "d4").getOrThrow()
        assertEquals(3, branched.currentPly)
        assertEquals("d4", branched.lastMove?.san)
        assertFalse(branched.canRedo)
        assertEquals(1, branched.capturedByWhite.size)
    }

    @Test
    fun restartRestorationAndTimeoutAndResignWorkCorrectly() = runTest {
        val timeSource = FakeTimeSource(0L)
        val store = InMemoryPersistenceStore()
        val engine1 = LocalChessGameEngine(
            rustCore = ScriptedRuleGateway(),
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
            idGenerator = { "game-restart" },
        )

        engine1.createNewGame(
            clockConfig = ChessClockConfig(baseTimeMs = 10_000L, incrementMs = 0L),
            startClockImmediately = true,
        ).getOrThrow()
        timeSource.nowMs = 3_000L
        engine1.submitMove("e2", "e4").getOrThrow()

        // Simulate new engine instance after app restart reading from shared persistence store
        val engine2 = LocalChessGameEngine(
            rustCore = ScriptedRuleGateway(),
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
        )
        val restored = engine2.restoreLatestOngoingGame().getOrThrow()!!
        assertEquals("game-restart", restored.gameId)
        assertEquals(1, restored.currentPly)
        assertEquals(7_000L, restored.clock.whiteRemainingMs)
        assertEquals(10_000L, restored.clock.blackRemainingMs)
        assertFalse(restored.clock.isRunning)

        // Timeout handling
        val timedOut = engine2.onTimeoutDetected(ChessSide.BLACK).getOrThrow()
        assertEquals(GameStatus.TIMEOUT, timedOut.status)
        assertEquals(ChessSide.WHITE, timedOut.winner)
        assertNull(timedOut.drawReason)
        assertTrue(engine2.submitMove("e7", "e5").isFailure)

        // Draw by agreement on a fresh game
        engine2.createNewGame(clockConfig = ChessClockConfig.UNTIMED).getOrThrow()
        val agreedDraw = engine2.acceptDrawAgreement().getOrThrow()
        assertEquals(GameStatus.DRAW, agreedDraw.status)
        assertEquals(ChessDrawReason.AGREEMENT, agreedDraw.drawReason)
    }

    @Test
    fun importPgnExportPgnResignAndLifecycleWorkCorrectly() = runTest {
        val timeSource = FakeTimeSource(10_000L)
        val store = InMemoryPersistenceStore()
        val engine = LocalChessGameEngine(
            rustCore = ScriptedRuleGateway(),
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
            idGenerator = { "game-pgn" },
        )

        val imported = engine.importPgn(
            pgn = "[White \"Kasparov\"]\n[Black \"Karpov\"]\n\n1. e4 e5 *",
            clockConfig = ChessClockConfig.BLITZ_5_0,
        ).getOrThrow()
        assertEquals("Kasparov", imported.whitePlayerName)
        assertEquals("Karpov", imported.blackPlayerName)
        assertEquals(2, imported.currentPly)
        assertFalse(imported.clock.isRunning)

        // Legal moves filter on current position (afterE5 -> g1f3, d2d4)
        assertEquals(listOf("g1f3"), engine.legalMovesFrom("G1").map { it.uci })
        assertTrue(engine.legalMovesFrom("a1").isEmpty())

        // Background pauses running clock, foreground resumes it cleanly
        val resumed = engine.resumeClock().getOrThrow()
        assertTrue(resumed.clock.isRunning)
        timeSource.nowMs = 12_000L
        val backgrounded = engine.onAppBackgrounded().getOrThrow()!!
        assertFalse(backgrounded.clock.isRunning)
        assertEquals(298_000L, backgrounded.clock.whiteRemainingMs)

        // Idle time while backgrounded must not deduct clock time
        timeSource.nowMs = 20_000L
        val foregrounded = engine.onAppForegrounded().getOrThrow()!!
        assertTrue(foregrounded.clock.isRunning)
        assertEquals(298_000L, foregrounded.clock.whiteRemainingMs)

        // Resign ends game and exportPgn preserves result
        val resigned = engine.resign(ChessSide.WHITE).getOrThrow()
        assertEquals(GameStatus.RESIGNED, resigned.status)
        assertEquals(ChessSide.BLACK, resigned.winner)
        val pgnText = engine.exportPgn("game-pgn").getOrThrow()
        assertEquals("e2e4 e7e5", pgnText)
    }

    private class StubStockfishEngine(
        private val onFindBestMove: suspend (
            fen: String,
            config: EngineConfiguration,
        ) -> Result<EngineSearchResult>,
        private val onAnalyze: suspend (
            fen: String,
            limits: EngineSearchLimits,
        ) -> Result<EngineSearchResult> = { _, _ ->
            Result.failure(StockfishError.InvalidResponse("Unused in test"))
        },
    ) : StockfishEngine {
        private val state = MutableStateFlow(EngineLifecycleState.STOPPED)
        override val lifecycleState: StateFlow<EngineLifecycleState> = state
        var cancelCalls = 0
        var shutdownCalls = 0
        var newGameCalls = 0

        override suspend fun initialize(config: EngineConfiguration): Result<EngineInfo> {
            state.value = EngineLifecycleState.READY
            return Result.success(
                EngineInfo(
                    name = "Stockfish 17.1",
                    author = "the Stockfish developers",
                    supportedOptions = setOf("Skill Level", "UCI_LimitStrength", "UCI_Elo", "MultiPV"),
                    binaryPath = "/test/libstockfish.so",
                ),
            )
        }

        override suspend fun configure(config: EngineConfiguration): Result<Unit> = Result.success(Unit)

        override suspend fun newGame(): Result<Unit> {
            newGameCalls += 1
            return Result.success(Unit)
        }

        override suspend fun analyzePosition(
            fen: String,
            movesUci: List<String>,
            limits: EngineSearchLimits,
        ): Result<EngineSearchResult> = onAnalyze(fen, limits)

        override suspend fun findBestMove(
            fen: String,
            movesUci: List<String>,
            config: EngineConfiguration,
            clockWhiteMs: Long?,
            clockBlackMs: Long?,
            clockWhiteIncMs: Long?,
            clockBlackIncMs: Long?,
        ): Result<EngineSearchResult> = onFindBestMove(fen, config)

        override suspend fun cancelSearch(): Result<Unit> {
            cancelCalls += 1
            return Result.success(Unit)
        }

        override suspend fun shutdown() {
            shutdownCalls += 1
            state.value = EngineLifecycleState.STOPPED
        }
    }

    @Test
    fun computerMoveValidatesThroughRustCoreSwitchesClockAndPersists() = runTest {
        val timeSource = FakeTimeSource(0L)
        val store = InMemoryPersistenceStore()
        var recordedConfig: EngineConfiguration? = null
        val stubStockfish = StubStockfishEngine(
            onFindBestMove = { _, config ->
                recordedConfig = config
                Result.success(
                    EngineSearchResult(
                        bestMoveUci = "e7e5",
                        ponderMoveUci = "g1f3",
                        variations = listOf(
                            PrincipalVariation(
                                multiPvIndex = 1,
                                depth = 10,
                                selectiveDepth = 14,
                                score = EngineScore.Centipawns(15),
                                nodes = 5_000L,
                                nps = 100_000L,
                                timeMs = 50L,
                                pvMovesUci = listOf("e7e5", "g1f3"),
                            ),
                        ),
                        rawBestMoveLine = "bestmove e7e5 ponder g1f3",
                    ),
                )
            },
            onAnalyze = { _, limits ->
                Result.success(
                    EngineSearchResult(
                        bestMoveUci = "g1f3",
                        ponderMoveUci = null,
                        variations = listOf(
                            PrincipalVariation(
                                multiPvIndex = 1,
                                depth = limits.depth ?: 12,
                                selectiveDepth = 16,
                                score = EngineScore.Centipawns(28),
                                nodes = 12_000L,
                                nps = 120_000L,
                                timeMs = 100L,
                                pvMovesUci = listOf("g1f3", "b8c6"),
                            ),
                        ),
                        rawBestMoveLine = "bestmove g1f3",
                    ),
                )
            },
        )

        val engine = LocalChessGameEngine(
            rustCore = ScriptedRuleGateway(),
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
            idGenerator = { "game-vs-sf" },
            stockfishEngine = stubStockfish,
        )

        engine.createNewGame(
            whitePlayerName = "Human",
            blackPlayerName = "Stockfish",
            clockConfig = ChessClockConfig(baseTimeMs = 60_000L, incrementMs = 1_000L),
            startClockImmediately = true,
        ).getOrThrow()

        // Human plays e2-e4 after 1s -> 60_000 - 1_000 + 1_000 = 60_000
        timeSource.nowMs = 1_000L
        engine.submitMove("e2", "e4").getOrThrow()

        // Stockfish thinks for 500ms -> 60_000 - 500 + 1_000 = 60_500, switches turn back to WHITE
        timeSource.nowMs = 1_500L
        val outcome = engine.requestComputerMove(EngineConfiguration.CASUAL).getOrThrow()
        assertEquals(EngineConfiguration.CASUAL, recordedConfig)
        assertEquals("e7e5", outcome.searchResult.bestMoveUci)
        assertEquals(2, outcome.gameState.currentPly)
        assertEquals("e5", outcome.gameState.lastMove?.san)
        assertEquals(ChessSide.WHITE, outcome.gameState.position.turn)
        assertEquals(60_500L, outcome.gameState.clock.blackRemainingMs)
        assertTrue(outcome.gameState.clock.isRunning)

        // Verify persisted state in store reflects Stockfish move
        val persisted = store.getGame("game-vs-sf")!!
        assertEquals(2, persisted.currentPly)
        assertEquals("e7e5", persisted.moves.last().uci)

        // Analysis returns PV from current position without mutating game state
        val evalResult = engine.analyzeCurrentPosition(EngineSearchLimits(depth = 12, multiPv = 1)).getOrThrow()
        assertEquals("g1f3", evalResult.bestMoveUci)
        assertEquals(2, engine.activeGame.value?.currentPly)

        stubStockfish.cancelCalls = 0
        engine.cancelComputerSearch().getOrThrow()
        assertEquals(1, stubStockfish.cancelCalls)

        engine.shutdownEngine()
        assertEquals(1, stubStockfish.shutdownCalls)
    }

    @Test
    fun illegalComputerMoveFromEngineIsRejectedWithoutMutatingGameState() = runTest {
        val timeSource = FakeTimeSource(0L)
        val store = InMemoryPersistenceStore()
        val rogueStockfish = StubStockfishEngine(
            onFindBestMove = { _, _ ->
                Result.success(
                    EngineSearchResult(
                        bestMoveUci = "e7e1", // illegal move intentionally returned
                        ponderMoveUci = null,
                        variations = emptyList(),
                        rawBestMoveLine = "bestmove e7e1",
                    ),
                )
            },
        )

        val engine = LocalChessGameEngine(
            rustCore = ScriptedRuleGateway(),
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
            idGenerator = { "game-illegal-sf" },
            stockfishEngine = rogueStockfish,
        )

        engine.createNewGame(clockConfig = ChessClockConfig.UNTIMED).getOrThrow()
        engine.submitMove("e2", "e4").getOrThrow()

        val result = engine.requestComputerMove(EngineConfiguration.CLUB)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is CoreError.IllegalMove)
        // Game must remain untouched at ply 1 (Black to move)
        assertEquals(1, engine.activeGame.value?.currentPly)
        assertEquals(ChessSide.BLACK, engine.activeGame.value?.position?.turn)
        assertEquals(1, store.getGame("game-illegal-sf")?.currentPly)
    }

    @Test
    fun missingStockfishEngineReturnsUnsupportedCapability() = runTest {
        val timeSource = FakeTimeSource(0L)
        val store = InMemoryPersistenceStore()
        val engine = LocalChessGameEngine(
            rustCore = ScriptedRuleGateway(),
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
            stockfishEngine = null,
        )
        engine.createNewGame().getOrThrow()

        val moveResult = engine.requestComputerMove()
        assertTrue(moveResult.isFailure)
        assertTrue(moveResult.exceptionOrNull() is CoreError.UnsupportedCapability)

        val analysisResult = engine.analyzeCurrentPosition(EngineSearchLimits(depth = 8))
        assertTrue(analysisResult.isFailure)
        assertTrue(analysisResult.exceptionOrNull() is CoreError.UnsupportedCapability)
    }

    @Test
    fun concurrentGameChangeMidSearchAbortsComputerMoveApplication() = runTest {
        val timeSource = FakeTimeSource(0L)
        val store = InMemoryPersistenceStore()
        lateinit var engine: LocalChessGameEngine

        val mutatingStockfish = StubStockfishEngine(
            onFindBestMove = { _, _ ->
                // Simulate player pressing undo while Stockfish is thinking
                engine.undo().getOrThrow()
                Result.success(
                    EngineSearchResult(
                        bestMoveUci = "e7e5",
                        ponderMoveUci = null,
                        variations = emptyList(),
                        rawBestMoveLine = "bestmove e7e5",
                    ),
                )
            },
        )

        engine = LocalChessGameEngine(
            rustCore = ScriptedRuleGateway(),
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
            idGenerator = { "game-concurrent" },
            stockfishEngine = mutatingStockfish,
        )

        engine.createNewGame(clockConfig = ChessClockConfig.UNTIMED).getOrThrow()
        engine.submitMove("e2", "e4").getOrThrow()

        val result = engine.requestComputerMove(EngineConfiguration.CLUB)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is StockfishError.SearchCancelled)
        assertEquals(0, engine.activeGame.value?.currentPly)
        assertEquals(ChessSide.WHITE, engine.activeGame.value?.position?.turn)
    }

    @Test
    fun clockTickerFlagFallAutomaticallySavesGameAsTimeout() = runTest {
        val timeSource = FakeTimeSource(0L)
        val store = InMemoryPersistenceStore()
        val engine = LocalChessGameEngine(
            rustCore = ScriptedRuleGateway(),
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
            idGenerator = { "game-flag-fall" },
        )

        engine.createNewGame(
            clockConfig = ChessClockConfig(baseTimeMs = 1_000L, incrementMs = 0L),
            startClockImmediately = true,
        ).getOrThrow()

        engine.startClockTicker(backgroundScope, tickIntervalMs = 50L)
        runCurrent()

        timeSource.nowMs = 1_200L
        advanceTimeBy(100L)
        runCurrent()

        val active = engine.activeGame.value!!
        assertEquals(GameStatus.TIMEOUT, active.status)
        assertEquals(ChessSide.BLACK, active.winner)
        assertEquals(ChessSide.WHITE, active.clock.timedOutSide)
        assertFalse(active.clock.isRunning)

        val persisted = store.getGame("game-flag-fall")!!
        assertEquals(GameStatus.TIMEOUT, persisted.status)
        assertEquals(ChessSide.BLACK, persisted.winner)
        engine.stopClockTicker()
    }

    @Test
    fun restoredOngoingGameWithExpiredClockTransitionsToTimeoutAndPersists() = runTest {
        val startFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        val afterE4 = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"
        val store = InMemoryPersistenceStore()
        store.createGame(
            PersistedGameSnapshot(
                gameId = "game-expired-restore",
                whitePlayerName = "White",
                blackPlayerName = "Black",
                initialFen = startFen,
                currentFen = afterE4,
                currentPly = 1,
                status = GameStatus.ONGOING,
                winner = null,
                drawReason = null,
                clockConfig = ChessClockConfig(baseTimeMs = 60_000L, incrementMs = 0L),
                whiteRemainingMs = 25_000L,
                blackRemainingMs = 0L,
                activeClockSide = ChessSide.BLACK,
                isClockRunning = true,
                createdAtEpochMs = 1_000L,
                updatedAtEpochMs = 2_000L,
                moves = listOf(
                    MoveRecord(
                        plyIndex = 1,
                        uci = "e2e4",
                        san = "e4",
                        fenBefore = startFen,
                        fenAfter = afterE4,
                        movedSide = ChessSide.WHITE,
                        capturedPiece = null,
                        promotion = null,
                        isCheck = false,
                        isCheckmate = false,
                        isCastling = false,
                        isEnPassant = false,
                        whiteRemainingMsBefore = 60_000L,
                        blackRemainingMsBefore = 60_000L,
                        whiteRemainingMsAfter = 25_000L,
                        blackRemainingMsAfter = 0L,
                    ),
                ),
            ),
        )

        val timeSource = FakeTimeSource(50_000L)
        val engine = LocalChessGameEngine(
            rustCore = ScriptedRuleGateway(),
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
        )

        val restored = engine.restoreLatestOngoingGame().getOrThrow()!!
        assertEquals(GameStatus.TIMEOUT, restored.status)
        assertEquals(ChessSide.WHITE, restored.winner)
        assertEquals(ChessSide.BLACK, restored.clock.timedOutSide)
        assertFalse(restored.clock.isRunning)
        assertTrue(restored.isHistoryLocked)
        assertFalse(restored.canUndo)

        val persistedAfter = store.getGame("game-expired-restore")!!
        assertEquals(GameStatus.TIMEOUT, persistedAfter.status)
        assertEquals(ChessSide.WHITE, persistedAfter.winner)
        assertNull(store.getLatestOngoingGame())
    }

    @Test
    fun undoRedoLockedAfterResignTimeoutAndAgreedOrClaimedDrawsButAllowedAfterCheckmateAndStalemate() = runTest {
        val timeSource = FakeTimeSource(0L)
        val store = InMemoryPersistenceStore()

        // Custom rule stub supporting claimable threefold/fifty-move, checkmate, and stalemate
        val startFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        val mateFen = "mate-fen"
        val stalemateFen = "stalemate-fen"
        val drawClaimFen = "claim-fen"

        val gateway = object : ChessCoreGateway {
            private val base = ScriptedRuleGateway()
            override suspend fun getMetadata() = base.getMetadata()
            override suspend fun verifyBridge(echoToken: String) = base.verifyBridge(echoToken)
            override suspend fun describeCapability(capability: CoreCapability) = base.describeCapability(capability)
            override suspend fun getStandardStartFen() = Result.success(startFen)
            override suspend fun inspectPosition(fen: String) = Result.success(buildSnapshot(fen))
            override suspend fun applyMove(fen: String, fromSquare: String, toSquare: String, promotion: ChessPieceRole?) =
                applyUciMove(fen, "$fromSquare$toSquare")

            override suspend fun applyUciMove(fen: String, uci: String): Result<AppliedMoveModel> {
                val after = when (fen to uci) {
                    startFen to "h2h4" -> mateFen
                    startFen to "a2a4" -> stalemateFen
                    startFen to "b2b4" -> drawClaimFen
                    else -> return base.applyUciMove(fen, uci)
                }
                val snap = buildSnapshot(after)
                return Result.success(
                    AppliedMoveModel(
                        uci = uci,
                        san = uci,
                        fenBefore = fen,
                        fenAfter = after,
                        movedSide = ChessSide.WHITE,
                        capturedPiece = null,
                        promotion = null,
                        isCheck = after == mateFen,
                        isCheckmate = after == mateFen,
                        isStalemate = after == stalemateFen,
                        isCastling = false,
                        isEnPassant = false,
                        positionAfter = snap,
                    ),
                )
            }

            override suspend fun replayGameLine(initialFen: String?, movesUci: List<String>): Result<GameReplayModel> {
                var fen = initialFen ?: startFen
                val applied = mutableListOf<AppliedMoveModel>()
                for (uci in movesUci) {
                    val step = applyUciMove(fen, uci).getOrElse { return Result.failure(it) }
                    applied += step
                    fen = step.fenAfter
                }
                return Result.success(GameReplayModel(initialFen ?: startFen, buildSnapshot(fen), applied))
            }

            override suspend fun parsePgn(pgn: String) = base.parsePgn(pgn)
            override suspend fun exportPgn(headers: List<PgnHeaderModel>, initialFen: String?, movesUci: List<String>, resultOverride: String?) =
                base.exportPgn(headers, initialFen, movesUci, resultOverride)

            private fun buildSnapshot(fen: String): ChessPositionSnapshot = when (fen) {
                mateFen -> ChessPositionSnapshot(
                    fen = mateFen,
                    turn = ChessSide.BLACK,
                    isCheck = true,
                    isCheckmate = true,
                    isStalemate = false,
                    isInsufficientMaterial = false,
                    canClaimThreefoldRepetition = false,
                    isFivefoldRepetition = false,
                    canClaimFiftyMoveRule = false,
                    isSeventyFiveMoveRule = false,
                    halfmoveClock = 0,
                    fullmoveNumber = 1,
                    castlingRights = "",
                    enPassantSquare = null,
                    pieces = emptyList(),
                    legalMoves = emptyList(),
                    outcome = ChessOutcome.Checkmate(ChessSide.WHITE),
                )
                stalemateFen -> ChessPositionSnapshot(
                    fen = stalemateFen,
                    turn = ChessSide.BLACK,
                    isCheck = false,
                    isCheckmate = false,
                    isStalemate = true,
                    isInsufficientMaterial = false,
                    canClaimThreefoldRepetition = false,
                    isFivefoldRepetition = false,
                    canClaimFiftyMoveRule = false,
                    isSeventyFiveMoveRule = false,
                    halfmoveClock = 0,
                    fullmoveNumber = 1,
                    castlingRights = "",
                    enPassantSquare = null,
                    pieces = emptyList(),
                    legalMoves = emptyList(),
                    outcome = ChessOutcome.Draw(ChessDrawReason.STALEMATE),
                )
                drawClaimFen -> ChessPositionSnapshot(
                    fen = drawClaimFen,
                    turn = ChessSide.BLACK,
                    isCheck = false,
                    isCheckmate = false,
                    isStalemate = false,
                    isInsufficientMaterial = false,
                    canClaimThreefoldRepetition = true,
                    isFivefoldRepetition = false,
                    canClaimFiftyMoveRule = true,
                    isSeventyFiveMoveRule = false,
                    halfmoveClock = 100,
                    fullmoveNumber = 50,
                    castlingRights = "",
                    enPassantSquare = null,
                    pieces = emptyList(),
                    legalMoves = emptyList(),
                    outcome = ChessOutcome.Ongoing,
                )
                else -> ChessPositionSnapshot(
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
                    outcome = ChessOutcome.Ongoing,
                )
            }
        }

        var seq = 0
        val engine = LocalChessGameEngine(
            rustCore = gateway,
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
            idGenerator = { "g-${++seq}" },
        )

        // 1. Resign locks undo/redo
        engine.createNewGame(clockConfig = ChessClockConfig.UNTIMED).getOrThrow()
        engine.submitMove("e2", "e4").getOrThrow()
        engine.undo().getOrThrow()
        engine.redo().getOrThrow()
        val resigned = engine.resign(ChessSide.BLACK).getOrThrow()
        assertFalse(resigned.canUndo)
        assertFalse(resigned.canRedo)
        assertTrue(engine.undo().exceptionOrNull() is CoreError.IllegalMove)

        // 2. Timeout locks undo/redo
        engine.createNewGame(clockConfig = ChessClockConfig.BLITZ_5_0).getOrThrow()
        engine.submitMove("e2", "e4").getOrThrow()
        val timedOut = engine.onTimeoutDetected(ChessSide.BLACK).getOrThrow()
        assertFalse(timedOut.canUndo)
        assertTrue(engine.undo().exceptionOrNull() is CoreError.IllegalMove)

        // 3. Agreed draw locks undo/redo
        engine.createNewGame(clockConfig = ChessClockConfig.UNTIMED).getOrThrow()
        engine.submitMove("e2", "e4").getOrThrow()
        val agreed = engine.acceptDrawAgreement().getOrThrow()
        assertFalse(agreed.canUndo)
        assertTrue(engine.undo().exceptionOrNull() is CoreError.IllegalMove)

        // 4. Threefold repetition claim locks undo/redo
        engine.createNewGame(clockConfig = ChessClockConfig.UNTIMED).getOrThrow()
        engine.submitMove("b2", "b4").getOrThrow()
        val threefold = engine.claimThreefoldRepetition().getOrThrow()
        assertFalse(threefold.canUndo)
        assertTrue(engine.undo().exceptionOrNull() is CoreError.IllegalMove)

        // 5. Fifty-move claim locks undo/redo
        engine.createNewGame(clockConfig = ChessClockConfig.UNTIMED).getOrThrow()
        engine.submitMove("b2", "b4").getOrThrow()
        val fiftyMove = engine.claimFiftyMoveDraw().getOrThrow()
        assertFalse(fiftyMove.canUndo)
        assertTrue(engine.undo().exceptionOrNull() is CoreError.IllegalMove)

        // 6. Checkmate leaves undo/redo unchanged
        engine.createNewGame(clockConfig = ChessClockConfig.UNTIMED).getOrThrow()
        val mated = engine.submitMove("h2", "h4").getOrThrow()
        assertEquals(GameStatus.CHECKMATE, mated.status)
        assertTrue(mated.canUndo)
        val undoneMate = engine.undo().getOrThrow()
        assertEquals(GameStatus.ONGOING, undoneMate.status)
        assertEquals(GameStatus.CHECKMATE, engine.redo().getOrThrow().status)

        // 7. Stalemate leaves undo/redo unchanged
        engine.createNewGame(clockConfig = ChessClockConfig.UNTIMED).getOrThrow()
        val stalemated = engine.submitMove("a2", "a4").getOrThrow()
        assertEquals(GameStatus.DRAW, stalemated.status)
        assertEquals(ChessDrawReason.STALEMATE, stalemated.drawReason)
        assertTrue(stalemated.canUndo)
        assertEquals(GameStatus.ONGOING, engine.undo().getOrThrow().status)
        assertEquals(GameStatus.DRAW, engine.redo().getOrThrow().status)
    }

    @Test
    fun gameEndingMidSearchPreventsComputerMoveAndSendsUcinewgameOnSwitch() = runTest {
        val timeSource = FakeTimeSource(0L)
        val store = InMemoryPersistenceStore()
        lateinit var engine: LocalChessGameEngine

        val stubStockfish = StubStockfishEngine(
            onFindBestMove = { fen, _ ->
                if (fen.contains(" b ")) {
                    // End the game via resignation while Stockfish is searching without changing ply/FEN
                    engine.resign(ChessSide.WHITE).getOrThrow()
                }
                Result.success(
                    EngineSearchResult(
                        bestMoveUci = "e7e5",
                        ponderMoveUci = null,
                        variations = emptyList(),
                        rawBestMoveLine = "bestmove e7e5",
                    ),
                )
            },
        )

        var seq = 0
        engine = LocalChessGameEngine(
            rustCore = ScriptedRuleGateway(),
            persistence = store,
            timeSource = timeSource,
            wallClockMs = { timeSource.nowMs },
            idGenerator = { "game-switch-${++seq}" },
            stockfishEngine = stubStockfish,
        )

        val g1 = engine.createNewGame(clockConfig = ChessClockConfig.UNTIMED).getOrThrow()
        assertEquals(0, stubStockfish.newGameCalls)
        engine.submitMove("e2", "e4").getOrThrow()

        val aborted = engine.requestComputerMove(EngineConfiguration.CLUB)
        assertTrue(aborted.isFailure)
        assertTrue(aborted.exceptionOrNull() is StockfishError.SearchCancelled)
        assertEquals(GameStatus.RESIGNED, engine.activeGame.value?.status)
        assertEquals(1, engine.activeGame.value?.currentPly)
        assertTrue(stubStockfish.cancelCalls >= 1)

        // Switching to a new game sends ucinewgame to Stockfish
        engine.createNewGame(clockConfig = ChessClockConfig.UNTIMED).getOrThrow()
        assertEquals(1, stubStockfish.newGameCalls)

        // Switching back to the saved first game sends ucinewgame again
        engine.loadGame(g1.gameId).getOrThrow()
        assertEquals(2, stubStockfish.newGameCalls)

        // Importing a PGN game switches games and sends ucinewgame again
        engine.importPgn("[White \"A\"]\n[Black \"B\"]\n\n1. e4 e5 *", ChessClockConfig.UNTIMED).getOrThrow()
        assertEquals(3, stubStockfish.newGameCalls)
    }
    @Test
    fun variantGamePreservesVariantAndDifficultyAndUsesVariantCoreCalls() = runTest {
        val gateway = ScriptedRuleGateway()
        val engine = LocalChessGameEngine(
            rustCore = gateway,
            persistence = InMemoryPersistenceStore(),
            timeSource = FakeTimeSource(),
            wallClockMs = { 1_000L },
            idGenerator = { "variant-game" },
        )

        val game = engine.createNewGame(
            clockConfig = ChessClockConfig.BLITZ_5_3,
            variant = ChessVariant.KING_OF_THE_HILL,
            difficulty = DifficultyLevel.LEVEL_8,
        ).getOrThrow()

        assertEquals(ChessVariant.KING_OF_THE_HILL, game.variant)
        assertEquals(DifficultyLevel.LEVEL_8, game.difficulty)
        assertEquals(ChessVariant.KING_OF_THE_HILL, game.position.variant)
        assertEquals(ChessClockConfig.BLITZ_5_3, game.clockConfig)
    }

}
