package com.lokeachess.core.rust

fun createChessCoreGateway(): ChessCoreGateway = UnavailableChessCoreGateway()

/**
 * Fallback gateway compiled only when native Rust/UniFFI bindings have not been generated
 * in the current build environment (e.g., containers without Cargo/NDK).
 * Reports [CoreError.BridgeUnavailable] honestly rather than faking Rust execution.
 */
class UnavailableChessCoreGateway : ChessCoreGateway {
    private val error = CoreError.BridgeUnavailable(
        detail = "Native Rust core (lokeachess_core) is not compiled in this environment; run ./scripts/build_rust_android.sh with Cargo and Android NDK.",
    )

    override suspend fun getMetadata(): Result<CoreMetadata> = Result.failure(error)

    override suspend fun verifyBridge(echoToken: String): Result<String> = Result.failure(error)

    override suspend fun describeCapability(capability: CoreCapability): Result<String> =
        Result.failure(error)

    override suspend fun getStandardStartFen(): Result<String> = Result.failure(error)

    override suspend fun getVariantStartFen(variant: ChessVariant, seed: Long): Result<String> =
        Result.failure(error)

    override suspend fun inspectPosition(fen: String): Result<ChessPositionSnapshot> =
        Result.failure(error)

    override suspend fun inspectVariantPosition(
        variant: ChessVariant,
        fen: String,
    ): Result<ChessPositionSnapshot> = Result.failure(error)

    override suspend fun applyMove(
        fen: String,
        fromSquare: String,
        toSquare: String,
        promotion: ChessPieceRole?,
    ): Result<AppliedMoveModel> = Result.failure(error)

    override suspend fun applyUciMove(fen: String, uci: String): Result<AppliedMoveModel> =
        Result.failure(error)

    override suspend fun applyVariantMove(
        variant: ChessVariant,
        fen: String,
        fromSquare: String,
        toSquare: String,
        promotion: ChessPieceRole?,
    ): Result<AppliedMoveModel> = Result.failure(error)

    override suspend fun applyVariantUciMove(
        variant: ChessVariant,
        fen: String,
        uci: String,
    ): Result<AppliedMoveModel> = Result.failure(error)

    override suspend fun replayGameLine(
        initialFen: String?,
        movesUci: List<String>,
    ): Result<GameReplayModel> = Result.failure(error)

    override suspend fun replayVariantGameLine(
        variant: ChessVariant,
        initialFen: String?,
        movesUci: List<String>,
    ): Result<GameReplayModel> = Result.failure(error)

    override suspend fun parsePgn(pgn: String): Result<ParsedPgnModel> = Result.failure(error)

    override suspend fun parseVariantPgn(
        variant: ChessVariant,
        pgn: String,
    ): Result<ParsedPgnModel> = Result.failure(error)

    override suspend fun exportPgn(
        headers: List<PgnHeaderModel>,
        initialFen: String?,
        movesUci: List<String>,
        resultOverride: String?,
    ): Result<String> = Result.failure(error)

    override suspend fun exportVariantPgn(
        variant: ChessVariant,
        headers: List<PgnHeaderModel>,
        initialFen: String?,
        movesUci: List<String>,
        resultOverride: String?,
    ): Result<String> = Result.failure(error)
}
