package com.lokeachess.core.rust

import com.lokeachess.rust.uniffi.AppliedMoveResult as UniffiAppliedMoveResult
import com.lokeachess.rust.uniffi.BoardPiece as UniffiBoardPiece
import com.lokeachess.rust.uniffi.ChessColor as UniffiChessColor
import com.lokeachess.rust.uniffi.ChessPiece as UniffiChessPiece
import com.lokeachess.rust.uniffi.ChessVariant as UniffiChessVariant
import com.lokeachess.rust.uniffi.CoreCapability as UniffiCoreCapability
import com.lokeachess.rust.uniffi.CoreMetadata as UniffiCoreMetadata
import com.lokeachess.rust.uniffi.DrawReason as UniffiDrawReason
import com.lokeachess.rust.uniffi.GameOutcome as UniffiGameOutcome
import com.lokeachess.rust.uniffi.GameReplayResult as UniffiGameReplayResult
import com.lokeachess.rust.uniffi.LegalMoveInfo as UniffiLegalMoveInfo
import com.lokeachess.rust.uniffi.LokeachessCore
import com.lokeachess.rust.uniffi.LokeachessCoreException
import com.lokeachess.rust.uniffi.ParsedPgnGame as UniffiParsedPgnGame
import com.lokeachess.rust.uniffi.PgnHeader as UniffiPgnHeader
import com.lokeachess.rust.uniffi.PieceRole as UniffiPieceRole
import com.lokeachess.rust.uniffi.PocketPiece as UniffiPocketPiece
import com.lokeachess.rust.uniffi.PremoveStep as UniffiPremoveStep
import com.lokeachess.rust.uniffi.PremoveTarget as UniffiPremoveTarget
import com.lokeachess.rust.uniffi.PositionSnapshot as UniffiPositionSnapshot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun createChessCoreGateway(): ChessCoreGateway = UniFFiChessCoreGateway()

/**
 * UniFFI-backed implementation of [ChessCoreGateway].
 */
class UniFFiChessCoreGateway(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ChessCoreGateway {

    private val coreLock = Any()
    private var coreInstance: LokeachessCore? = null

    override suspend fun getMetadata(): Result<CoreMetadata> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.metadata().toDomain()
        }
    }

    override suspend fun verifyBridge(echoToken: String): Result<String> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.verifyBridge(echoToken)
        }
    }

    override suspend fun describeCapability(capability: CoreCapability): Result<String> =
        withContext(ioDispatcher) {
            runBridgeCall { core ->
                core.describeCapability(capability.toUniffi())
            }
        }

    override suspend fun getStandardStartFen(): Result<String> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.standardStartFen()
        }
    }

    override suspend fun getVariantStartFen(variant: ChessVariant, seed: Long): Result<String> =
        withContext(ioDispatcher) {
            runBridgeCall { core ->
                core.variantStartFen(variant.toUniffi(), seed.toULong())
            }
        }

    override suspend fun inspectPosition(fen: String): Result<ChessPositionSnapshot> =
        withContext(ioDispatcher) {
            runBridgeCall { core ->
                core.inspectPosition(fen).toDomain()
            }
        }

    override suspend fun inspectVariantPosition(
        variant: ChessVariant,
        fen: String,
    ): Result<ChessPositionSnapshot> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.inspectVariantPosition(variant.toUniffi(), fen).toDomain()
        }
    }

    override suspend fun premoveTargets(
        variant: ChessVariant,
        fen: String,
        fromSquare: String,
        assumed: List<PremoveStepModel>,
    ): Result<List<PremoveTargetModel>> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.premoveTargets(
                variant.toUniffi(),
                fen,
                fromSquare,
                assumed.map { step ->
                    UniffiPremoveStep(
                        step.fromSquare,
                        step.toSquare,
                        step.promotion?.toUniffi(),
                    )
                },
            ).map { it.toDomain() }
        }
    }

    override suspend fun applyMove(
        fen: String,
        fromSquare: String,
        toSquare: String,
        promotion: ChessPieceRole?,
    ): Result<AppliedMoveModel> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.applyMoveSquares(fen, fromSquare, toSquare, promotion?.toUniffi()).toDomain()
        }
    }

    override suspend fun applyUciMove(fen: String, uci: String): Result<AppliedMoveModel> =
        withContext(ioDispatcher) {
            runBridgeCall { core ->
                core.applyUciMove(fen, uci).toDomain()
            }
        }

    override suspend fun applyVariantMove(
        variant: ChessVariant,
        fen: String,
        fromSquare: String,
        toSquare: String,
        promotion: ChessPieceRole?,
    ): Result<AppliedMoveModel> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.applyVariantMoveSquares(
                variant = variant.toUniffi(),
                fen = fen,
                fromSquare = fromSquare,
                toSquare = toSquare,
                promotion = promotion?.toUniffi(),
            ).toDomain()
        }
    }

    override suspend fun applyVariantUciMove(
        variant: ChessVariant,
        fen: String,
        uci: String,
    ): Result<AppliedMoveModel> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.applyVariantUciMove(variant.toUniffi(), fen, uci).toDomain()
        }
    }

    override suspend fun replayGameLine(
        initialFen: String?,
        movesUci: List<String>,
    ): Result<GameReplayModel> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.replayGameLine(initialFen, movesUci).toDomain()
        }
    }

    override suspend fun replayVariantGameLine(
        variant: ChessVariant,
        initialFen: String?,
        movesUci: List<String>,
    ): Result<GameReplayModel> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.replayVariantGameLine(variant.toUniffi(), initialFen, movesUci).toDomain()
        }
    }

    override suspend fun parsePgn(pgn: String): Result<ParsedPgnModel> =
        withContext(ioDispatcher) {
            runBridgeCall { core ->
                core.parsePgn(pgn).toDomain()
            }
        }

    override suspend fun parseVariantPgn(
        variant: ChessVariant,
        pgn: String,
    ): Result<ParsedPgnModel> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.parseVariantPgn(variant.toUniffi(), pgn).toDomain()
        }
    }

    override suspend fun exportPgn(
        headers: List<PgnHeaderModel>,
        initialFen: String?,
        movesUci: List<String>,
        resultOverride: String?,
    ): Result<String> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.exportPgn(
                headers = headers.map { UniffiPgnHeader(it.key, it.value) },
                initialFen = initialFen,
                movesUci = movesUci,
                resultOverride = resultOverride,
            )
        }
    }

    override suspend fun exportVariantPgn(
        variant: ChessVariant,
        headers: List<PgnHeaderModel>,
        initialFen: String?,
        movesUci: List<String>,
        resultOverride: String?,
    ): Result<String> = withContext(ioDispatcher) {
        runBridgeCall { core ->
            core.exportVariantPgn(
                variant = variant.toUniffi(),
                headers = headers.map { UniffiPgnHeader(it.key, it.value) },
                initialFen = initialFen,
                movesUci = movesUci,
                resultOverride = resultOverride,
            )
        }
    }

    private inline fun <T> runBridgeCall(block: (LokeachessCore) -> T): Result<T> =
        try {
            val core = synchronized(coreLock) {
                coreInstance ?: LokeachessCore().also { coreInstance = it }
            }
            Result.success(block(core))
        } catch (ex: LokeachessCoreException) {
            Result.failure(ex.toDomain())
        } catch (err: UnsatisfiedLinkError) {
            Result.failure(
                CoreError.BridgeUnavailable(
                    detail = "Native Rust library 'lokeachess_core' failed to load: ${err.message}",
                    cause = err,
                ),
            )
        } catch (t: Throwable) {
            Result.failure(
                CoreError.Internal(
                    reason = t.message ?: "Unexpected failure across UniFFI bridge",
                ),
            )
        }
}

internal fun UniffiCoreCapability.toDomain(): CoreCapability = when (this) {
    UniffiCoreCapability.CHESS_RULES -> CoreCapability.CHESS_RULES
    UniffiCoreCapability.PUZZLE_PROCESSING -> CoreCapability.PUZZLE_PROCESSING
    UniffiCoreCapability.GAME_ANALYSIS -> CoreCapability.GAME_ANALYSIS
}

internal fun CoreCapability.toUniffi(): UniffiCoreCapability = when (this) {
    CoreCapability.CHESS_RULES -> UniffiCoreCapability.CHESS_RULES
    CoreCapability.PUZZLE_PROCESSING -> UniffiCoreCapability.PUZZLE_PROCESSING
    CoreCapability.GAME_ANALYSIS -> UniffiCoreCapability.GAME_ANALYSIS
}

internal fun UniffiCoreMetadata.toDomain(): CoreMetadata = CoreMetadata(
    crateName = crateName,
    crateVersion = crateVersion,
    uniffiContract = uniffiContract,
    plannedCapabilities = plannedCapabilities.map { it.toDomain() },
)

internal fun UniffiChessColor.toDomain(): ChessSide = when (this) {
    UniffiChessColor.WHITE -> ChessSide.WHITE
    UniffiChessColor.BLACK -> ChessSide.BLACK
}

internal fun UniffiChessVariant.toDomain(): ChessVariant = when (this) {
    UniffiChessVariant.STANDARD -> ChessVariant.STANDARD
    UniffiChessVariant.CHESS960 -> ChessVariant.CHESS960
    UniffiChessVariant.KING_OF_THE_HILL -> ChessVariant.KING_OF_THE_HILL
    UniffiChessVariant.THREE_CHECK -> ChessVariant.THREE_CHECK
    UniffiChessVariant.CRAZYHOUSE -> ChessVariant.CRAZYHOUSE
    UniffiChessVariant.ANTICHESS -> ChessVariant.ANTICHESS
    UniffiChessVariant.ATOMIC -> ChessVariant.ATOMIC
    UniffiChessVariant.HORDE -> ChessVariant.HORDE
    UniffiChessVariant.RACING_KINGS -> ChessVariant.RACING_KINGS
    UniffiChessVariant.FROM_POSITION -> ChessVariant.FROM_POSITION
    UniffiChessVariant.DUCK_CHESS -> ChessVariant.DUCK_CHESS
}

internal fun ChessVariant.toUniffi(): UniffiChessVariant = when (this) {
    ChessVariant.STANDARD -> UniffiChessVariant.STANDARD
    ChessVariant.CHESS960 -> UniffiChessVariant.CHESS960
    ChessVariant.KING_OF_THE_HILL -> UniffiChessVariant.KING_OF_THE_HILL
    ChessVariant.THREE_CHECK -> UniffiChessVariant.THREE_CHECK
    ChessVariant.CRAZYHOUSE -> UniffiChessVariant.CRAZYHOUSE
    ChessVariant.ANTICHESS -> UniffiChessVariant.ANTICHESS
    ChessVariant.ATOMIC -> UniffiChessVariant.ATOMIC
    ChessVariant.HORDE -> UniffiChessVariant.HORDE
    ChessVariant.RACING_KINGS -> UniffiChessVariant.RACING_KINGS
    ChessVariant.FROM_POSITION -> UniffiChessVariant.FROM_POSITION
    ChessVariant.DUCK_CHESS -> UniffiChessVariant.DUCK_CHESS
}

internal fun UniffiPieceRole.toDomain(): ChessPieceRole = when (this) {
    UniffiPieceRole.PAWN -> ChessPieceRole.PAWN
    UniffiPieceRole.KNIGHT -> ChessPieceRole.KNIGHT
    UniffiPieceRole.BISHOP -> ChessPieceRole.BISHOP
    UniffiPieceRole.ROOK -> ChessPieceRole.ROOK
    UniffiPieceRole.QUEEN -> ChessPieceRole.QUEEN
    UniffiPieceRole.KING -> ChessPieceRole.KING
}

internal fun ChessPieceRole.toUniffi(): UniffiPieceRole = when (this) {
    ChessPieceRole.PAWN -> UniffiPieceRole.PAWN
    ChessPieceRole.KNIGHT -> UniffiPieceRole.KNIGHT
    ChessPieceRole.BISHOP -> UniffiPieceRole.BISHOP
    ChessPieceRole.ROOK -> UniffiPieceRole.ROOK
    ChessPieceRole.QUEEN -> UniffiPieceRole.QUEEN
    ChessPieceRole.KING -> UniffiPieceRole.KING
}

internal fun UniffiChessPiece.toDomain(): ChessPieceModel = ChessPieceModel(
    side = color.toDomain(),
    role = role.toDomain(),
)

internal fun UniffiBoardPiece.toDomain(): BoardPieceModel = BoardPieceModel(
    square = square,
    piece = piece.toDomain(),
)

internal fun UniffiPocketPiece.toDomain(): PocketPieceModel = PocketPieceModel(
    side = color.toDomain(),
    role = role.toDomain(),
    count = count.toInt(),
)

internal fun UniffiLegalMoveInfo.toDomain(): LegalMoveModel = LegalMoveModel(
    uci = uci,
    san = san,
    fromSquare = fromSquare,
    toSquare = toSquare,
    promotion = promotion?.toDomain(),
    isCapture = isCapture,
    isCastling = isCastling,
    isEnPassant = isEnPassant,
    isDrop = isDrop,
    isDuckMove = isDuckMove,
    capturedRole = capturedRole?.toDomain(),
)

internal fun UniffiPremoveTarget.toDomain(): PremoveTargetModel =
    PremoveTargetModel(square = square, promotes = promotes)

internal fun UniffiDrawReason.toDomain(): ChessDrawReason = when (this) {
    UniffiDrawReason.STALEMATE -> ChessDrawReason.STALEMATE
    UniffiDrawReason.INSUFFICIENT_MATERIAL -> ChessDrawReason.INSUFFICIENT_MATERIAL
    UniffiDrawReason.THREEFOLD_REPETITION -> ChessDrawReason.THREEFOLD_REPETITION
    UniffiDrawReason.FIVEFOLD_REPETITION -> ChessDrawReason.FIVEFOLD_REPETITION
    UniffiDrawReason.FIFTY_MOVE_RULE -> ChessDrawReason.FIFTY_MOVE_RULE
    UniffiDrawReason.SEVENTY_FIVE_MOVE_RULE -> ChessDrawReason.SEVENTY_FIVE_MOVE_RULE
    UniffiDrawReason.AGREEMENT -> ChessDrawReason.AGREEMENT
    UniffiDrawReason.VARIANT_DRAW -> ChessDrawReason.VARIANT_DRAW
}

internal fun UniffiGameOutcome.toDomain(): ChessOutcome = when (this) {
    is UniffiGameOutcome.Ongoing -> ChessOutcome.Ongoing
    is UniffiGameOutcome.Checkmate -> ChessOutcome.Checkmate(winner = winner.toDomain())
    is UniffiGameOutcome.VariantWin -> ChessOutcome.VariantWin(winner = winner.toDomain())
    is UniffiGameOutcome.Draw -> ChessOutcome.Draw(reason = reason.toDomain())
}

internal fun UniffiPositionSnapshot.toDomain(): ChessPositionSnapshot = ChessPositionSnapshot(
    fen = fen,
    variant = variant.toDomain(),
    turn = turn.toDomain(),
    isCheck = isCheck,
    isCheckmate = isCheckmate,
    isStalemate = isStalemate,
    isInsufficientMaterial = isInsufficientMaterial,
    canClaimThreefoldRepetition = canClaimThreefoldRepetition,
    isFivefoldRepetition = isFivefoldRepetition,
    canClaimFiftyMoveRule = canClaimFiftyMoveRule,
    isSeventyFiveMoveRule = isSeventyFiveMoveRule,
    halfmoveClock = halfmoveClock.toInt(),
    fullmoveNumber = fullmoveNumber.toInt(),
    castlingRights = castlingRights,
    enPassantSquare = enPassantSquare,
    remainingChecksWhite = remainingChecksWhite?.toInt(),
    remainingChecksBlack = remainingChecksBlack?.toInt(),
    pockets = pockets.map { it.toDomain() },
    pieces = pieces.map { it.toDomain() },
    legalMoves = legalMoves.map { it.toDomain() },
    outcome = outcome.toDomain(),
    duckSquare = duckSquare,
    duckPlacementRequired = duckPlacementRequired,
)

internal fun UniffiAppliedMoveResult.toDomain(): AppliedMoveModel = AppliedMoveModel(
    uci = uci,
    san = san,
    fenBefore = fenBefore,
    fenAfter = fenAfter,
    movedSide = movedSide.toDomain(),
    capturedPiece = capturedPiece?.toDomain(),
    promotion = promotion?.toDomain(),
    isCheck = isCheck,
    isCheckmate = isCheckmate,
    isStalemate = isStalemate,
    isCastling = isCastling,
    isEnPassant = isEnPassant,
    isDrop = isDrop,
    isDuckMove = isDuckMove,
    positionAfter = positionAfter.toDomain(),
)

internal fun UniffiGameReplayResult.toDomain(): GameReplayModel = GameReplayModel(
    initialFen = initialFen,
    currentPosition = currentPosition.toDomain(),
    appliedMoves = appliedMoves.map { it.toDomain() },
)

internal fun UniffiParsedPgnGame.toDomain(): ParsedPgnModel = ParsedPgnModel(
    headers = headers.map { PgnHeaderModel(it.key, it.value) },
    initialFen = initialFen,
    movesUci = movesUci,
    movesSan = movesSan,
    finalFen = finalFen,
    resultTag = resultTag,
    outcome = outcome.toDomain(),
)

internal fun LokeachessCoreException.toDomain(): CoreError = when (this) {
    is LokeachessCoreException.InvalidInput -> CoreError.InvalidInput(detail)
    is LokeachessCoreException.InvalidFen -> CoreError.InvalidFen(detail)
    is LokeachessCoreException.InvalidPgn -> CoreError.InvalidPgn(detail)
    is LokeachessCoreException.IllegalMove -> CoreError.IllegalMove(detail)
    is LokeachessCoreException.InvalidSquare -> CoreError.InvalidSquare(detail)
    is LokeachessCoreException.UnsupportedCapability -> CoreError.UnsupportedCapability(capability)
    is LokeachessCoreException.Internal -> CoreError.Internal(reason)
}
