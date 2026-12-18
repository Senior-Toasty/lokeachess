package com.lokeachess.core.chess.game

import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.chess.clock.ChessClockController
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.chess.clock.MonotonicTimeSource
import com.lokeachess.core.rust.ChessCoreGateway
import com.lokeachess.core.rust.ChessDrawReason
import com.lokeachess.core.rust.ChessOutcome
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessPositionSnapshot
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.rust.CoreError
import com.lokeachess.core.rust.LegalMoveModel
import com.lokeachess.core.rust.PgnHeaderModel
import com.lokeachess.core.rust.PremoveStepModel
import com.lokeachess.core.stockfish.DifficultyLevel
import com.lokeachess.core.stockfish.EngineConfiguration
import com.lokeachess.core.stockfish.EngineLifecycleState
import com.lokeachess.core.stockfish.EngineSearchLimits
import com.lokeachess.core.stockfish.EngineSearchResult
import com.lokeachess.core.stockfish.StockfishEngine
import com.lokeachess.core.stockfish.StockfishError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Stable backend contract for local two-player gameplay, move validation,
 * undo/redo, chess clocks, FEN/PGN import-export, and persistent game restoration.
 *
 * UI layers observe [activeGame] and [clockFlow] and delegate all rule checks here.
 */
interface ChessGameEngine {
    val activeGame: StateFlow<ChessGameState?>
    val clockFlow: StateFlow<ClockSnapshot>

    suspend fun createNewGame(
        whitePlayerName: String = "White",
        blackPlayerName: String = "Black",
        clockConfig: ChessClockConfig = ChessClockConfig.DEFAULT,
        initialFen: String? = null,
        startClockImmediately: Boolean = false,
        variant: ChessVariant = ChessVariant.STANDARD,
        difficulty: DifficultyLevel = DifficultyLevel.DEFAULT,
    ): Result<ChessGameState>

    suspend fun loadGame(gameId: String): Result<ChessGameState>

    suspend fun restoreLatestOngoingGame(): Result<ChessGameState?>

    suspend fun submitMove(
        fromSquare: String,
        toSquare: String,
        promotion: ChessPieceRole? = null,
    ): Result<ChessGameState>

    suspend fun submitUciMove(uci: String): Result<ChessGameState>

    suspend fun submitDuckMove(toSquare: String): Result<ChessGameState>

    /**
     * Charges the flat premove cost to [side]. Implementations without a clock report the current
     * snapshot unchanged.
     */
    suspend fun chargePremoveCost(side: ChessSide): Result<ClockSnapshot> =
        Result.success(clockFlow.value)

    fun legalMovesFrom(square: String): List<LegalMoveModel>

    fun legalDuckMoves(): List<LegalMoveModel>

    /**
     * Squares [fromSquare] can be premoved to, given the premoves already queued in [assumed].
     * The list comes from the core and is never generated in the UI.
     */
    suspend fun premoveTargets(
        fromSquare: String,
        assumed: List<Premove> = emptyList(),
    ): Result<List<PremoveTarget>>

    suspend fun undo(): Result<ChessGameState>

    suspend fun redo(): Result<ChessGameState>

    suspend fun importPgn(
        pgn: String,
        clockConfig: ChessClockConfig = ChessClockConfig.UNTIMED,
    ): Result<ChessGameState>

    suspend fun exportPgn(gameId: String? = null): Result<String>

    suspend fun pauseClock(): Result<ChessGameState>

    suspend fun resumeClock(): Result<ChessGameState>

    suspend fun onTimeoutDetected(timedOutSide: ChessSide): Result<ChessGameState>

    suspend fun resign(side: ChessSide): Result<ChessGameState>

    suspend fun offerDraw(side: ChessSide): Result<ChessGameState>

    suspend fun declineDraw(side: ChessSide): Result<ChessGameState>

    suspend fun acceptDrawAgreement(): Result<ChessGameState>

    suspend fun claimThreefoldRepetition(): Result<ChessGameState>

    suspend fun claimFiftyMoveDraw(): Result<ChessGameState>

    suspend fun onAppBackgrounded(): Result<ChessGameState?>

    suspend fun onAppForegrounded(): Result<ChessGameState?>

    fun startClockTicker(scope: CoroutineScope, tickIntervalMs: Long = 100L)

    fun stopClockTicker()

    fun observeSavedGames(): Flow<List<GameSummary>>

    suspend fun deleteGame(gameId: String)

    suspend fun getSettings(): GameSettings

    suspend fun saveSettings(settings: GameSettings)

    suspend fun rematch(): Result<ChessGameState>

    suspend fun requestComputerMove(
        config: EngineConfiguration = EngineConfiguration.CLUB,
    ): Result<EngineMoveOutcome>

    suspend fun requestComputerMove(
        difficulty: DifficultyLevel,
    ): Result<EngineMoveOutcome>

    suspend fun analyzeCurrentPosition(
        limits: EngineSearchLimits,
        config: EngineConfiguration? = null,
    ): Result<EngineSearchResult>

    suspend fun cancelComputerSearch(): Result<Unit>

    suspend fun shutdownEngine()
}

class LocalChessGameEngine(
    private val rustCore: ChessCoreGateway,
    private val persistence: GamePersistenceStore,
    timeSource: MonotonicTimeSource,
    private val wallClockMs: () -> Long = { System.currentTimeMillis() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val stockfishEngine: StockfishEngine? = null,
) : ChessGameEngine {

    private val mutex = Mutex()
    private val clockController = ChessClockController(timeSource = timeSource)
    private var lastEngineGameId: String? = null
    private val pendingNewGame = AtomicBoolean(false)

    private suspend fun <T> guardEngine(block: suspend () -> Result<T>): Result<T> =
        try {
            block()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            Result.failure(
                StockfishError.CommunicationError(
                    "Engine operation failed: ${t.message ?: t.javaClass.simpleName}",
                    t,
                ),
            )
        }

    private val _activeGame = MutableStateFlow<ChessGameState?>(null)
    override val activeGame: StateFlow<ChessGameState?> = _activeGame.asStateFlow()

    override val clockFlow: StateFlow<ClockSnapshot> = clockController.clockFlow

    override suspend fun createNewGame(
        whitePlayerName: String,
        blackPlayerName: String,
        clockConfig: ChessClockConfig,
        initialFen: String?,
        startClockImmediately: Boolean,
        variant: ChessVariant,
        difficulty: DifficultyLevel,
    ): Result<ChessGameState> {
        val created = mutex.withLock {
            val explicitFen = initialFen?.trim()?.takeIf { it.isNotEmpty() }
            if (variant.requiresCustomFen && explicitFen == null) {
                return@withLock Result.failure(
                    CoreError.InvalidInput("${variant.displayName} requires an explicit starting FEN"),
                )
            }
            val targetFen = explicitFen ?: rustCore.getVariantStartFen(
                variant = variant,
                seed = idGenerator().hashCode().toLong() and 0xFFFF_FFFFL,
            ).getOrElse { return@withLock Result.failure(it) }

            val snapshot = rustCore.inspectVariantPosition(variant, targetFen)
                .getOrElse { return@withLock Result.failure(it) }

            val nowEpoch = wallClockMs()
            val clockSnap = clockController.reset(
                newConfig = clockConfig,
                startImmediately = startClockImmediately && snapshot.outcome == ChessOutcome.Ongoing,
            )
            val (status, winner, drawReason) = outcomeToStatus(snapshot.outcome)
            val effectiveClock = if (status != GameStatus.ONGOING) {
                clockController.stop()
            } else {
                clockController.restore(
                    newConfig = clockConfig,
                    whiteMs = clockSnap.whiteRemainingMs,
                    blackMs = clockSnap.blackRemainingMs,
                    turnSide = snapshot.turn,
                    shouldRun = clockSnap.isRunning,
                )
            }

            val state = ChessGameState(
                gameId = idGenerator(),
                whitePlayerName = sanitizePlayerName(whitePlayerName, "White"),
                blackPlayerName = sanitizePlayerName(blackPlayerName, "Black"),
                initialFen = snapshot.fen,
                variant = variant,
                difficulty = difficulty,
                position = snapshot,
                moves = emptyList(),
                currentPly = 0,
                status = status,
                winner = winner,
                drawReason = drawReason,
                clockConfig = clockConfig,
                clock = effectiveClock,
                createdAtEpochMs = nowEpoch,
                updatedAtEpochMs = nowEpoch,
            )

            persistence.createGame(state.toPersistedSnapshot())
            _activeGame.value = state
            onGameActivatedLocked(state.gameId)
            Result.success(state)
        }
        if (created.isSuccess) {
            flushPendingNewGameIfEngineReady()
        }
        return created
    }

    override suspend fun loadGame(gameId: String): Result<ChessGameState> {
        val loaded = mutex.withLock {
            val stored = persistence.getGame(gameId)
                ?: return@withLock Result.failure(CoreError.InvalidInput("Game '$gameId' was not found"))
            restoreFromPersisted(stored)
        }
        if (loaded.isSuccess) {
            flushPendingNewGameIfEngineReady()
        }
        return loaded
    }

    override suspend fun restoreLatestOngoingGame(): Result<ChessGameState?> {
        val restored = mutex.withLock {
            val stored = persistence.getLatestOngoingGame() ?: return@withLock Result.success(null)
            restoreFromPersisted(stored).map { it }
        }
        if (restored.getOrNull() != null) {
            flushPendingNewGameIfEngineReady()
        }
        return restored
    }

    override suspend fun submitMove(
        fromSquare: String,
        toSquare: String,
        promotion: ChessPieceRole?,
    ): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))

        submitMoveLocked(current) { fen ->
            rustCore.applyVariantMove(current.variant, fen, fromSquare, toSquare, promotion)
        }
    }

    override suspend fun submitUciMove(uci: String): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))

        submitMoveLocked(current) { fen ->
            rustCore.applyVariantUciMove(current.variant, fen, uci)
        }
    }

    override suspend fun submitDuckMove(toSquare: String): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))
        if (!current.position.duckPlacementRequired) {
            return@withLock Result.failure(CoreError.IllegalMove("No duck placement is pending"))
        }
        val to = toSquare.trim().lowercase()
        submitMoveLocked(current) { fen ->
            rustCore.applyVariantUciMove(current.variant, fen, "D@$to")
        }
    }

    override fun legalMovesFrom(square: String): List<LegalMoveModel> {
        val current = _activeGame.value ?: return emptyList()
        if (current.status != GameStatus.ONGOING) return emptyList()
        val normalized = square.trim().lowercase()
        return current.position.legalMoves.filter {
            !it.isDuckMove && it.fromSquare == normalized
        }
    }

    override fun legalDuckMoves(): List<LegalMoveModel> {
        val current = _activeGame.value ?: return emptyList()
        if (current.status != GameStatus.ONGOING || !current.position.duckPlacementRequired) {
            return emptyList()
        }
        return current.position.legalMoves.filter { it.isDuckMove }
    }

    override suspend fun premoveTargets(
        fromSquare: String,
        assumed: List<Premove>,
    ): Result<List<PremoveTarget>> {
        val current = _activeGame.value
            ?: return Result.failure(CoreError.InvalidInput("No active game loaded"))
        if (current.status != GameStatus.ONGOING || current.variant.isCustomRulesVariant) {
            return Result.success(emptyList())
        }
        return rustCore
            .premoveTargets(
                variant = current.variant,
                fen = current.position.fen,
                fromSquare = fromSquare,
                assumed = assumed.map { PremoveStepModel(it.fromSquare, it.toSquare, it.promotion) },
            )
            .map { targets -> targets.map { PremoveTarget(it.square, it.promotes) } }
    }

    override suspend fun undo(): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))

        if (current.isHistoryLocked) {
            return@withLock Result.failure(
                CoreError.IllegalMove("Cannot undo after game ended by ${current.status}"),
            )
        }
        if (!current.canUndo) {
            return@withLock Result.failure(CoreError.InvalidInput("No move available to undo"))
        }

        var targetPly = current.currentPly - 1
        if (current.variant == ChessVariant.DUCK_CHESS &&
            targetPly > 0 &&
            current.moves[targetPly].isDuckMove
        ) {
            targetPly -= 1
        }
        val undoneMove = current.moves[targetPly]
        val lineUci = current.moves.take(targetPly).map { it.uci }
        val replay = rustCore.replayVariantGameLine(current.variant, current.initialFen, lineUci)
            .getOrElse { return@withLock Result.failure(it) }

        val restoredClock = clockController.restore(
            newConfig = current.clockConfig,
            whiteMs = undoneMove.whiteRemainingMsBefore,
            blackMs = undoneMove.blackRemainingMsBefore,
            turnSide = replay.currentPosition.turn,
            shouldRun = false,
        )

        val (status, winner, drawReason) = outcomeToStatus(replay.currentPosition.outcome)
        val updated = current.copy(
            position = replay.currentPosition,
            currentPly = targetPly,
            status = status,
            winner = winner,
            drawReason = drawReason,
            clock = restoredClock,
            updatedAtEpochMs = wallClockMs(),
        )

        persistence.updateGameState(updated.toPersistedSnapshot())
        _activeGame.value = updated
        Result.success(updated)
    }

    override suspend fun redo(): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))

        if (current.isHistoryLocked) {
            return@withLock Result.failure(
                CoreError.IllegalMove("Cannot redo after game ended by ${current.status}"),
            )
        }
        if (!current.canRedo) {
            return@withLock Result.failure(CoreError.InvalidInput("No move available to redo"))
        }

        var targetPly = current.currentPly + 1
        if (current.variant == ChessVariant.DUCK_CHESS &&
            current.moves.getOrNull(targetPly)?.isDuckMove == true
        ) {
            targetPly += 1
        }
        val redoneMove = current.moves[targetPly - 1]
        val lineUci = current.moves.take(targetPly).map { it.uci }
        val replay = rustCore.replayVariantGameLine(current.variant, current.initialFen, lineUci)
            .getOrElse { return@withLock Result.failure(it) }

        val (status, winner, drawReason) = outcomeToStatus(replay.currentPosition.outcome)
        val restoredClock = clockController.restore(
            newConfig = current.clockConfig,
            whiteMs = redoneMove.whiteRemainingMsAfter,
            blackMs = redoneMove.blackRemainingMsAfter,
            turnSide = if (status == GameStatus.ONGOING) replay.currentPosition.turn else null,
            shouldRun = false,
        )

        val updated = current.copy(
            position = replay.currentPosition,
            currentPly = targetPly,
            status = status,
            winner = winner,
            drawReason = drawReason,
            clock = restoredClock,
            updatedAtEpochMs = wallClockMs(),
        )

        persistence.updateGameState(updated.toPersistedSnapshot())
        _activeGame.value = updated
        Result.success(updated)
    }

    override suspend fun importPgn(
        pgn: String,
        clockConfig: ChessClockConfig,
    ): Result<ChessGameState> {
        val imported = mutex.withLock {
            val variant = detectPgnVariant(pgn)
            val parsed = rustCore.parseVariantPgn(variant, pgn).getOrElse { return@withLock Result.failure(it) }
            val replay = rustCore.replayVariantGameLine(variant, parsed.initialFen, parsed.movesUci)
                .getOrElse { return@withLock Result.failure(it) }

            val headerMap = parsed.headers.associate { it.key.lowercase() to it.value }
            val whiteName = sanitizePlayerName(
                headerMap["white"]?.takeUnless { it == "?" }.orEmpty(),
                "White",
            )
            val blackName = sanitizePlayerName(
                headerMap["black"]?.takeUnless { it == "?" }.orEmpty(),
                "Black",
            )

            val baseMs = clockConfig.baseTimeMs
            val moveRecords = replay.appliedMoves.mapIndexed { index, applied ->
                MoveRecord(
                    plyIndex = index + 1,
                    uci = applied.uci,
                    san = applied.san,
                    fenBefore = applied.fenBefore,
                    fenAfter = applied.fenAfter,
                    movedSide = applied.movedSide,
                    capturedPiece = applied.capturedPiece,
                    promotion = applied.promotion,
                    isCheck = applied.isCheck,
                    isCheckmate = applied.isCheckmate,
                    isCastling = applied.isCastling,
                    isEnPassant = applied.isEnPassant,
                    isDrop = applied.isDrop,
                    isDuckMove = applied.isDuckMove,
                    whiteRemainingMsBefore = baseMs,
                    blackRemainingMsBefore = baseMs,
                    whiteRemainingMsAfter = baseMs,
                    blackRemainingMsAfter = baseMs,
                )
            }

            val (status, winner, drawReason) = outcomeToStatus(replay.currentPosition.outcome)
            val clockSnap = clockController.restore(
                newConfig = clockConfig,
                whiteMs = baseMs,
                blackMs = baseMs,
                turnSide = if (status == GameStatus.ONGOING) replay.currentPosition.turn else null,
                shouldRun = false,
            )
            val nowEpoch = wallClockMs()

            val state = ChessGameState(
                gameId = idGenerator(),
                whitePlayerName = whiteName,
                blackPlayerName = blackName,
                initialFen = replay.initialFen,
                variant = variant,
                position = replay.currentPosition,
                moves = moveRecords,
                currentPly = moveRecords.size,
                status = status,
                winner = winner,
                drawReason = drawReason,
                clockConfig = clockConfig,
                clock = clockSnap,
                createdAtEpochMs = nowEpoch,
                updatedAtEpochMs = nowEpoch,
            )

            persistence.createGame(state.toPersistedSnapshot())
            _activeGame.value = state
            onGameActivatedLocked(state.gameId)
            Result.success(state)
        }
        if (imported.isSuccess) {
            flushPendingNewGameIfEngineReady()
        }
        return imported
    }

    override suspend fun exportPgn(gameId: String?): Result<String> = mutex.withLock {
        val state = when {
            gameId == null -> _activeGame.value
                ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))
            _activeGame.value?.gameId == gameId -> _activeGame.value!!
            else -> {
                val persisted = persistence.getGame(gameId)
                    ?: return@withLock Result.failure(CoreError.InvalidInput("Game '$gameId' was not found"))
                val replay = rustCore.replayVariantGameLine(
                    persisted.variant,
                    persisted.initialFen,
                    persisted.moves.take(persisted.currentPly).map { it.uci },
                ).getOrElse { return@withLock Result.failure(it) }
                ChessGameState(
                    gameId = persisted.gameId,
                    whitePlayerName = persisted.whitePlayerName,
                    blackPlayerName = persisted.blackPlayerName,
                    initialFen = replay.initialFen,
                    variant = persisted.variant,
                    difficulty = persisted.difficulty,
                    drawOfferBy = persisted.drawOfferBy,
                    position = replay.currentPosition,
                    moves = persisted.moves,
                    currentPly = persisted.currentPly,
                    status = persisted.status,
                    winner = persisted.winner,
                    drawReason = persisted.drawReason,
                    clockConfig = persisted.clockConfig,
                    clock = ClockSnapshot(
                        config = persisted.clockConfig,
                        whiteRemainingMs = persisted.whiteRemainingMs,
                        blackRemainingMs = persisted.blackRemainingMs,
                        activeSide = persisted.activeClockSide,
                        isRunning = false,
                        timedOutSide = null,
                    ),
                    createdAtEpochMs = persisted.createdAtEpochMs,
                    updatedAtEpochMs = persisted.updatedAtEpochMs,
                )
            }
        }

        if (state.variant != ChessVariant.STANDARD && !state.variant.isCustomRulesVariant) {
            return@withLock Result.failure(
                CoreError.UnsupportedCapability(
                    "PGN export for ${state.variant.displayName} is not available yet",
                ),
            )
        }

        val resultTag = when (state.status) {
            GameStatus.ONGOING -> "*"
            GameStatus.CHECKMATE, GameStatus.VARIANT_WIN, GameStatus.TIMEOUT, GameStatus.RESIGNED ->
                if (state.winner == ChessSide.WHITE) "1-0" else "0-1"
            GameStatus.DRAW -> "1/2-1/2"
        }

        val headers = listOf(
            PgnHeaderModel("Event", "Lokeachess Local Match"),
            PgnHeaderModel("Site", "Lokeachess Android"),
            PgnHeaderModel("Round", "-"),
            PgnHeaderModel("White", state.whitePlayerName),
            PgnHeaderModel("Black", state.blackPlayerName),
            PgnHeaderModel("Result", resultTag),
            PgnHeaderModel("Variant", state.variant.displayName),
        )

        rustCore.exportVariantPgn(
            variant = state.variant,
            headers = headers,
            initialFen = state.initialFen,
            movesUci = state.activeMoves.map { it.uci },
            resultOverride = resultTag,
        )
    }

    override suspend fun chargePremoveCost(side: ChessSide): Result<ClockSnapshot> = mutex.withLock {
        Result.success(clockController.chargePremoveCost(side))
    }

    override suspend fun pauseClock(): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))
        val snap = clockController.pause()
        val updated = applyClockSnapshotAndPersist(current, snap)
        Result.success(updated)
    }

    override suspend fun resumeClock(): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))
        if (current.status != GameStatus.ONGOING) {
            return@withLock Result.failure(CoreError.IllegalMove("Cannot resume clock after game ended"))
        }
        val snap = clockController.startOrResume(current.position.turn)
        val updated = applyClockSnapshotAndPersist(current, snap)
        Result.success(updated)
    }

    override suspend fun onTimeoutDetected(timedOutSide: ChessSide): Result<ChessGameState> =
        mutex.withLock {
            val current = _activeGame.value
                ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))
            if (current.status != GameStatus.ONGOING) {
                return@withLock Result.success(current)
            }
            cancelActiveSearchBestEffort()
            val snap = clockController.stop()
            val updated = current.copy(
                status = GameStatus.TIMEOUT,
                winner = timedOutSide.opposite(),
                drawReason = null,
                clock = snap.copy(timedOutSide = timedOutSide),
                updatedAtEpochMs = wallClockMs(),
            )
            persistence.updateGameState(updated.toPersistedSnapshot())
            _activeGame.value = updated
            Result.success(updated)
        }

    override suspend fun resign(side: ChessSide): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))
        if (current.status != GameStatus.ONGOING) {
            return@withLock Result.failure(CoreError.IllegalMove("Game has already ended"))
        }
        cancelActiveSearchBestEffort()
        val snap = clockController.stop()
        val updated = current.copy(
            status = GameStatus.RESIGNED,
            winner = side.opposite(),
            drawReason = null,
            drawOfferBy = null,
            clock = snap,
            updatedAtEpochMs = wallClockMs(),
        )
        persistence.updateGameState(updated.toPersistedSnapshot())
        _activeGame.value = updated
        Result.success(updated)
    }

    override suspend fun offerDraw(side: ChessSide): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))
        if (current.status != GameStatus.ONGOING) {
            return@withLock Result.failure(CoreError.IllegalMove("Game has already ended"))
        }
        if (current.position.turn != side) {
            return@withLock Result.failure(
                CoreError.IllegalMove("Only the side to move may offer a draw"),
            )
        }
        val updated = current.copy(
            drawOfferBy = side,
            updatedAtEpochMs = wallClockMs(),
        )
        persistence.updateGameState(updated.toPersistedSnapshot())
        _activeGame.value = updated
        Result.success(updated)
    }

    override suspend fun declineDraw(side: ChessSide): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))
        if (current.drawOfferBy == null) {
            return@withLock Result.failure(CoreError.InvalidInput("No draw offer is pending"))
        }
        if (current.drawOfferBy == side) {
            return@withLock Result.failure(CoreError.IllegalMove("The offering side cannot decline"))
        }
        val updated = current.copy(
            drawOfferBy = null,
            updatedAtEpochMs = wallClockMs(),
        )
        persistence.updateGameState(updated.toPersistedSnapshot())
        _activeGame.value = updated
        Result.success(updated)
    }

    override suspend fun rematch(): Result<ChessGameState> {
        val current = mutex.withLock { _activeGame.value }
            ?: return Result.failure(CoreError.InvalidInput("No active game loaded"))
        return createNewGame(
            whitePlayerName = current.blackPlayerName,
            blackPlayerName = current.whitePlayerName,
            clockConfig = current.clockConfig,
            initialFen = current.initialFen.takeIf { current.variant == ChessVariant.FROM_POSITION },
            startClockImmediately = true,
            variant = current.variant,
            difficulty = current.difficulty,
        )
    }

    override suspend fun acceptDrawAgreement(): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))
        if (current.status != GameStatus.ONGOING) {
            return@withLock Result.failure(CoreError.IllegalMove("Game has already ended"))
        }
        cancelActiveSearchBestEffort()
        val snap = clockController.stop()
        val updated = current.copy(
            status = GameStatus.DRAW,
            winner = null,
            drawReason = ChessDrawReason.AGREEMENT,
            drawOfferBy = null,
            clock = snap,
            updatedAtEpochMs = wallClockMs(),
        )
        persistence.updateGameState(updated.toPersistedSnapshot())
        _activeGame.value = updated
        Result.success(updated)
    }

    override suspend fun claimThreefoldRepetition(): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))
        if (current.status != GameStatus.ONGOING) {
            return@withLock Result.failure(CoreError.IllegalMove("Game has already ended"))
        }
        if (!current.position.canClaimThreefoldRepetition) {
            return@withLock Result.failure(
                CoreError.IllegalMove("Threefold repetition draw condition is not met"),
            )
        }
        cancelActiveSearchBestEffort()
        val snap = clockController.stop()
        val updated = current.copy(
            status = GameStatus.DRAW,
            winner = null,
            drawReason = ChessDrawReason.THREEFOLD_REPETITION,
            drawOfferBy = null,
            clock = snap,
            updatedAtEpochMs = wallClockMs(),
        )
        persistence.updateGameState(updated.toPersistedSnapshot())
        _activeGame.value = updated
        Result.success(updated)
    }

    override suspend fun claimFiftyMoveDraw(): Result<ChessGameState> = mutex.withLock {
        val current = _activeGame.value
            ?: return@withLock Result.failure(CoreError.InvalidInput("No active game loaded"))
        if (current.status != GameStatus.ONGOING) {
            return@withLock Result.failure(CoreError.IllegalMove("Game has already ended"))
        }
        if (!current.position.canClaimFiftyMoveRule) {
            return@withLock Result.failure(
                CoreError.IllegalMove("Fifty-move rule draw condition is not met"),
            )
        }
        cancelActiveSearchBestEffort()
        val snap = clockController.stop()
        val updated = current.copy(
            status = GameStatus.DRAW,
            winner = null,
            drawReason = ChessDrawReason.FIFTY_MOVE_RULE,
            drawOfferBy = null,
            clock = snap,
            updatedAtEpochMs = wallClockMs(),
        )
        persistence.updateGameState(updated.toPersistedSnapshot())
        _activeGame.value = updated
        Result.success(updated)
    }

    override suspend fun onAppBackgrounded(): Result<ChessGameState?> = mutex.withLock {
        val current = _activeGame.value ?: return@withLock Result.success(null)
        if (current.status != GameStatus.ONGOING) {
            return@withLock Result.success(current)
        }
        val snap = clockController.onAppBackgrounded()
        val updated = applyClockSnapshotAndPersist(current, snap)
        Result.success(updated)
    }

    override suspend fun onAppForegrounded(): Result<ChessGameState?> = mutex.withLock {
        val current = _activeGame.value ?: return@withLock Result.success(null)
        if (current.status != GameStatus.ONGOING) {
            return@withLock Result.success(current)
        }
        val snap = clockController.onAppForegrounded()
        val updated = applyClockSnapshotAndPersist(current, snap)
        Result.success(updated)
    }

    override fun startClockTicker(scope: CoroutineScope, tickIntervalMs: Long) {
        clockController.startTicker(
            scope = scope,
            tickIntervalMs = tickIntervalMs,
            onTimeout = { timedOutSide ->
                val expectedGameId = _activeGame.value?.gameId
                scope.launch {
                    if (expectedGameId == null || _activeGame.value?.gameId == expectedGameId) {
                        if (clockController.currentSnapshot().timedOutSide == timedOutSide) {
                            onTimeoutDetected(timedOutSide)
                        }
                    }
                }
            },
        )
    }

    override fun stopClockTicker() {
        clockController.stopTicker()
    }

    override fun observeSavedGames(): Flow<List<GameSummary>> = persistence.observeSavedGames()

    override suspend fun deleteGame(gameId: String) {
        mutex.withLock {
            persistence.deleteGame(gameId)
            if (_activeGame.value?.gameId == gameId) {
                cancelActiveSearchBestEffort()
                clockController.stop()
                _activeGame.value = null
            }
        }
    }

    override suspend fun getSettings(): GameSettings = persistence.getSettings()

    override suspend fun saveSettings(settings: GameSettings) {
        persistence.saveSettings(settings)
    }

    override suspend fun requestComputerMove(
        difficulty: DifficultyLevel,
    ): Result<EngineMoveOutcome> = requestComputerMove(difficulty.engineConfig())

    override suspend fun requestComputerMove(
        config: EngineConfiguration,
    ): Result<EngineMoveOutcome> {
        val engine = stockfishEngine
            ?: return Result.failure(
                CoreError.UnsupportedCapability("Stockfish engine is not configured"),
            )

        val snapshot = mutex.withLock {
            val current = _activeGame.value
                ?: return@withLock null to Result.failure<ChessGameState>(
                    CoreError.InvalidInput("No active game loaded"),
                )
            if (current.position.duckPlacementRequired) {
                return@withLock null to Result.failure<ChessGameState>(
                    CoreError.IllegalMove("Waiting for the duck placement"),
                )
            }
            if (current.status != GameStatus.ONGOING) {
                return@withLock null to Result.failure<ChessGameState>(
                    CoreError.IllegalMove("Cannot request computer move: game is ${current.status}"),
                )
            }
            val clockNow = clockController.currentSnapshot()
            if (clockNow.timedOutSide != null) {
                return@withLock null to Result.failure<ChessGameState>(
                    CoreError.IllegalMove("${clockNow.timedOutSide.name} ran out of time"),
                )
            }
            (current to clockNow) to null
        }

        val (captured, failureResult) = snapshot
        if (captured == null) {
            return Result.failure(failureResult!!.exceptionOrNull()!!)
        }
        val (gameBeforeSearch, clockNow) = captured
        val baseConfig = config.copy(
            uciVariant = gameBeforeSearch.variant.uciVariant,
            chess960 = gameBeforeSearch.variant == ChessVariant.CHESS960,
        )

        guardEngine { engine.initialize(baseConfig) }.getOrElse { err ->
            return Result.failure(err)
        }
        guardEngine { prepareEngineForGame(engine, gameBeforeSearch.gameId) }.getOrElse { err ->
            return Result.failure(err)
        }

        val configuredMoveTimeMs = baseConfig.moveTimeMs
        val effectiveConfig = if (!gameBeforeSearch.clockConfig.isUntimed && configuredMoveTimeMs != null) {
            val sideRemaining = if (gameBeforeSearch.position.turn == ChessSide.WHITE) {
                clockNow.whiteRemainingMs
            } else {
                clockNow.blackRemainingMs
            }
            val cappedMoveMs = if (sideRemaining < configuredMoveTimeMs) {
                (sideRemaining * 2L / 3L).coerceAtLeast(20L)
            } else {
                configuredMoveTimeMs
            }
            baseConfig.copy(moveTimeMs = cappedMoveMs)
        } else if (gameBeforeSearch.clockConfig.isUntimed && baseConfig.searchDepth == null && configuredMoveTimeMs == null) {
            baseConfig.copy(moveTimeMs = 1_000L)
        } else {
            baseConfig
        }

        val searchResult = guardEngine {
            engine.findBestMove(
                fen = gameBeforeSearch.position.fen,
                config = effectiveConfig,
                clockWhiteMs = if (!gameBeforeSearch.clockConfig.isUntimed && effectiveConfig.moveTimeMs == null) {
                    clockNow.whiteRemainingMs
                } else {
                    null
                },
                clockBlackMs = if (!gameBeforeSearch.clockConfig.isUntimed && effectiveConfig.moveTimeMs == null) {
                    clockNow.blackRemainingMs
                } else {
                    null
                },
                clockWhiteIncMs = if (!gameBeforeSearch.clockConfig.isUntimed && effectiveConfig.moveTimeMs == null) {
                    gameBeforeSearch.clockConfig.incrementMs
                } else {
                    null
                },
                clockBlackIncMs = if (!gameBeforeSearch.clockConfig.isUntimed && effectiveConfig.moveTimeMs == null) {
                    gameBeforeSearch.clockConfig.incrementMs
                } else {
                    null
                },
            )
        }.getOrElse { err ->
            return Result.failure(err)
        }

        // Re-acquire lock and validate Stockfish's UCI move authoritatively through Rust/Shakmaty.
        return mutex.withLock {
            val latest = _activeGame.value
                ?: return@withLock Result.failure(CoreError.InvalidInput("Active game cleared during search"))
            if (latest.status != GameStatus.ONGOING) {
                return@withLock Result.failure(
                    StockfishError.SearchCancelled("Game ended (${latest.status}) while Stockfish was searching"),
                )
            }
            if (latest.gameId != gameBeforeSearch.gameId ||
                latest.currentPly != gameBeforeSearch.currentPly ||
                latest.position.fen != gameBeforeSearch.position.fen
            ) {
                return@withLock Result.failure(
                    StockfishError.SearchCancelled("Game state changed while Stockfish was searching"),
                )
            }

            val updatedState = submitMoveLocked(latest) { fen ->
                rustCore.applyVariantUciMove(latest.variant, fen, searchResult.bestMoveUci)
            }.getOrElse { err ->
                return@withLock Result.failure(err)
            }

            Result.success(
                EngineMoveOutcome(
                    gameState = updatedState,
                    searchResult = searchResult,
                ),
            )
        }
    }

    override suspend fun analyzeCurrentPosition(
        limits: EngineSearchLimits,
        config: EngineConfiguration?,
    ): Result<EngineSearchResult> {
        val engine = stockfishEngine
            ?: return Result.failure(
                CoreError.UnsupportedCapability("Stockfish engine is not configured"),
            )
        val (gameId, fen, variant) = mutex.withLock {
            val active = _activeGame.value ?: return@withLock null
            Triple(active.gameId, active.position.fen, active.variant)
        } ?: return Result.failure(CoreError.InvalidInput("No active game loaded"))
        if (variant.isCustomRulesVariant) {
            return Result.failure(
                CoreError.UnsupportedCapability(
                    "Engine analysis is not available for ${variant.displayName}",
                ),
            )
        }

        guardEngine {
            engine.initialize(
                (config ?: EngineConfiguration.ANALYSIS_DEFAULT).copy(
                    multiPv = limits.multiPv,
                    uciVariant = variant.uciVariant,
                    chess960 = variant == ChessVariant.CHESS960,
                ),
            )
        }.getOrElse { return Result.failure(it) }
        guardEngine { prepareEngineForGame(engine, gameId) }.getOrElse { return Result.failure(it) }
        return guardEngine { engine.analyzePosition(fen = fen, limits = limits) }
    }

    override suspend fun cancelComputerSearch(): Result<Unit> {
        val engine = stockfishEngine ?: return Result.success(Unit)
        return engine.cancelSearch()
    }

    override suspend fun shutdownEngine() {
        stockfishEngine?.shutdown()
    }

    private suspend fun submitMoveLocked(
        current: ChessGameState,
        applyMoveFn: suspend (String) -> Result<com.lokeachess.core.rust.AppliedMoveModel>,
    ): Result<ChessGameState> {
        if (current.status != GameStatus.ONGOING) {
            return Result.failure(CoreError.IllegalMove("Cannot submit move: game is ${current.status}"))
        }

        val clockBefore = clockController.currentSnapshot()
        val preTimeout = clockBefore.timedOutSide
        if (preTimeout != null) {
            val timedOutState = current.copy(
                status = GameStatus.TIMEOUT,
                winner = preTimeout.opposite(),
                drawReason = null,
                drawOfferBy = null,
                clock = clockController.stop().copy(timedOutSide = preTimeout),
                updatedAtEpochMs = wallClockMs(),
            )
            persistence.updateGameState(timedOutState.toPersistedSnapshot())
            _activeGame.value = timedOutState
            return Result.failure(CoreError.IllegalMove("${preTimeout.name} ran out of time"))
        }

        val applied = applyMoveFn(current.position.fen)
            .getOrElse { return Result.failure(it) }

        val prefixMoves = current.moves.take(current.currentPly)
        val newUciLine = prefixMoves.map { it.uci } + applied.uci
        val replay = rustCore.replayVariantGameLine(current.variant, current.initialFen, newUciLine)
            .getOrElse { return Result.failure(it) }

        val nextPosition = replay.currentPosition
        val (status, winner, drawReason) = outcomeToStatus(nextPosition.outcome)
        val clockAfter = when {
            status != GameStatus.ONGOING -> clockController.stop()
            nextPosition.duckPlacementRequired -> clockController.currentSnapshot()
            else -> clockController.switchTurnAfterValidMove(
                movedSide = applied.movedSide,
                keepRunning = !current.clockConfig.isUntimed,
            )
        }

        val turnStartWhiteMs = prefixMoves.lastOrNull()?.whiteRemainingMsAfter
            ?: current.clockConfig.baseTimeMs
        val turnStartBlackMs = prefixMoves.lastOrNull()?.blackRemainingMsAfter
            ?: current.clockConfig.baseTimeMs

        val newPly = current.currentPly + 1
        val moveRecord = MoveRecord(
            plyIndex = newPly,
            uci = applied.uci,
            san = applied.san,
            fenBefore = applied.fenBefore,
            fenAfter = applied.fenAfter,
            movedSide = applied.movedSide,
            capturedPiece = applied.capturedPiece,
            promotion = applied.promotion,
            isCheck = applied.isCheck,
            isCheckmate = applied.isCheckmate,
            isCastling = applied.isCastling,
            isEnPassant = applied.isEnPassant,
            isDrop = applied.isDrop,
            isDuckMove = applied.isDuckMove,
            whiteRemainingMsBefore = turnStartWhiteMs,
            blackRemainingMsBefore = turnStartBlackMs,
            whiteRemainingMsAfter = clockAfter.whiteRemainingMs,
            blackRemainingMsAfter = clockAfter.blackRemainingMs,
        )

        val updated = current.copy(
            position = nextPosition,
            moves = prefixMoves + moveRecord,
            currentPly = newPly,
            status = status,
            winner = winner,
            drawReason = drawReason,
            drawOfferBy = null,
            clock = clockAfter,
            updatedAtEpochMs = wallClockMs(),
        )

        persistence.recordMove(
            updatedGame = updated.toPersistedSnapshot(),
            newMove = moveRecord,
            truncateFromPly = current.currentPly,
        )
        _activeGame.value = updated
        return Result.success(updated)
    }

    private suspend fun restoreFromPersisted(
        stored: PersistedGameSnapshot,
    ): Result<ChessGameState> {
        val activeUci = stored.moves.take(stored.currentPly).map { it.uci }
        val replay = rustCore.replayVariantGameLine(stored.variant, stored.initialFen, activeUci)
            .getOrElse { return Result.failure(it) }

        val clockSnap = clockController.restore(
            newConfig = stored.clockConfig,
            whiteMs = stored.whiteRemainingMs,
            blackMs = stored.blackRemainingMs,
            turnSide = if (stored.status == GameStatus.ONGOING) replay.currentPosition.turn else null,
            shouldRun = false,
        )

        val timedOutOnRestore = if (stored.status == GameStatus.ONGOING) clockSnap.timedOutSide else null
        val resolvedStatus: GameStatus
        val resolvedWinner: ChessSide?
        val resolvedDrawReason: ChessDrawReason?
        val resolvedClock: ClockSnapshot
        val resolvedUpdatedAt: Long
        if (timedOutOnRestore != null) {
            resolvedStatus = GameStatus.TIMEOUT
            resolvedWinner = timedOutOnRestore.opposite()
            resolvedDrawReason = null
            resolvedClock = clockController.stop().copy(timedOutSide = timedOutOnRestore)
            resolvedUpdatedAt = wallClockMs()
        } else {
            resolvedStatus = stored.status
            resolvedWinner = stored.winner
            resolvedDrawReason = stored.drawReason
            resolvedClock = clockSnap
            resolvedUpdatedAt = stored.updatedAtEpochMs
        }

        val state = ChessGameState(
            gameId = stored.gameId,
            whitePlayerName = stored.whitePlayerName,
            blackPlayerName = stored.blackPlayerName,
            initialFen = replay.initialFen,
            variant = stored.variant,
            difficulty = stored.difficulty,
            drawOfferBy = stored.drawOfferBy,
            position = replay.currentPosition,
            moves = stored.moves,
            currentPly = stored.currentPly,
            status = resolvedStatus,
            winner = resolvedWinner,
            drawReason = resolvedDrawReason,
            clockConfig = stored.clockConfig,
            clock = resolvedClock,
            createdAtEpochMs = stored.createdAtEpochMs,
            updatedAtEpochMs = resolvedUpdatedAt,
        )
        if (timedOutOnRestore != null) {
            persistence.updateGameState(state.toPersistedSnapshot())
        }
        _activeGame.value = state
        onGameActivatedLocked(state.gameId)
        return Result.success(state)
    }

    private suspend fun applyClockSnapshotAndPersist(
        current: ChessGameState,
        clockSnapshot: ClockSnapshot,
    ): ChessGameState {
        val updated = if (clockSnapshot.timedOutSide != null && current.status == GameStatus.ONGOING) {
            cancelActiveSearchBestEffort()
            current.copy(
                status = GameStatus.TIMEOUT,
                winner = clockSnapshot.timedOutSide.opposite(),
                drawReason = null,
                drawOfferBy = null,
                clock = clockController.stop().copy(timedOutSide = clockSnapshot.timedOutSide),
                updatedAtEpochMs = wallClockMs(),
            )
        } else {
            current.copy(
                clock = clockSnapshot,
                updatedAtEpochMs = wallClockMs(),
            )
        }
        persistence.updateGameState(updated.toPersistedSnapshot())
        _activeGame.value = updated
        return updated
    }

    private suspend fun onGameActivatedLocked(gameId: String) {
        cancelActiveSearchBestEffort()
        val prev = lastEngineGameId
        if (prev != null && prev != gameId) {
            pendingNewGame.set(true)
            lastEngineGameId = gameId
        }
    }

    private suspend fun flushPendingNewGameIfEngineReady() {
        val engine = stockfishEngine ?: return
        val lifecycle = engine.lifecycleState.value
        if (lifecycle == EngineLifecycleState.STOPPED || lifecycle == EngineLifecycleState.FAILED) {
            return
        }
        if (pendingNewGame.compareAndSet(true, false)) {
            if (engine.newGame().isFailure) {
                pendingNewGame.set(true)
            }
        }
    }

    private suspend fun prepareEngineForGame(
        engine: StockfishEngine,
        gameId: String,
    ): Result<Unit> {
        val switchedGame = mutex.withLock {
            val prev = lastEngineGameId
            lastEngineGameId = gameId
            prev != null && prev != gameId
        }
        if (switchedGame || pendingNewGame.compareAndSet(true, false)) {
            val res = engine.newGame()
            if (res.isFailure) {
                pendingNewGame.set(true)
                return res
            }
            pendingNewGame.set(false)
        }
        return Result.success(Unit)
    }

    private suspend fun cancelActiveSearchBestEffort() {
        val engine = stockfishEngine ?: return
        runCatching { engine.cancelSearch() }
    }

    private fun sanitizePlayerName(raw: String, fallback: String): String =
        raw.replace(Regex("[\\r\\n\\u0000]"), " ").trim().ifBlank { fallback }

    private fun outcomeToStatus(
        outcome: ChessOutcome,
    ): Triple<GameStatus, ChessSide?, ChessDrawReason?> = when (outcome) {
        ChessOutcome.Ongoing -> Triple(GameStatus.ONGOING, null, null)
        is ChessOutcome.Checkmate -> Triple(GameStatus.CHECKMATE, outcome.winner, null)
        is ChessOutcome.VariantWin -> Triple(GameStatus.VARIANT_WIN, outcome.winner, null)
        is ChessOutcome.Draw -> Triple(GameStatus.DRAW, null, outcome.reason)
    }

    private fun ChessGameState.toPersistedSnapshot(): PersistedGameSnapshot =
        PersistedGameSnapshot(
            gameId = gameId,
            whitePlayerName = whitePlayerName,
            blackPlayerName = blackPlayerName,
            initialFen = initialFen,
            currentFen = position.fen,
            currentPly = currentPly,
            status = status,
            winner = winner,
            drawReason = drawReason,
            variant = variant,
            difficulty = difficulty,
            drawOfferBy = drawOfferBy,
            clockConfig = clockConfig,
            whiteRemainingMs = clock.whiteRemainingMs,
            blackRemainingMs = clock.blackRemainingMs,
            activeClockSide = clock.activeSide,
            isClockRunning = clock.isRunning,
            createdAtEpochMs = createdAtEpochMs,
            updatedAtEpochMs = updatedAtEpochMs,
            moves = moves,
        )
}

private fun detectPgnVariant(pgn: String): ChessVariant {
    val normalized = pgn.trimStart('\uFEFF')
    val tag = Regex("""(?im)^\s*\[\s*Variant\s+"([^"]*)"\s*]""")
        .find(normalized)
        ?.groupValues
        ?.get(1)
        ?.trim()
        ?: return if (Regex("""\bD@[a-h][1-8]""").containsMatchIn(normalized)) {
            ChessVariant.DUCK_CHESS
        } else {
            ChessVariant.STANDARD
        }
    when (tag.lowercase().replace('-', ' ')) {
        "duck", "duck chess", "duckchess" -> return ChessVariant.DUCK_CHESS
    }
    return ChessVariant.entries.firstOrNull { variant ->
        variant.displayName.equals(tag, ignoreCase = true) ||
            variant.name.equals(tag.replace('-', '_'), ignoreCase = true) ||
            variant.uciVariant.equals(tag, ignoreCase = true)
    } ?: if (Regex("""\bD@[a-h][1-8]""").containsMatchIn(normalized)) {
        ChessVariant.DUCK_CHESS
    } else {
        ChessVariant.STANDARD
    }
}
