package com.lokeachess.core.rust

/**
 * Clean Kotlin gateway abstracting the UniFFI Rust core for the Android application.
 */
interface ChessCoreGateway {
    suspend fun getMetadata(): Result<CoreMetadata>

    suspend fun verifyBridge(echoToken: String): Result<String>

    suspend fun describeCapability(capability: CoreCapability): Result<String>

    suspend fun getStandardStartFen(): Result<String>

    suspend fun getVariantStartFen(variant: ChessVariant, seed: Long = 0L): Result<String> =
        if (variant == ChessVariant.STANDARD) {
            getStandardStartFen()
        } else {
            Result.failure(CoreError.UnsupportedCapability("Variant starts require the UniFFI core"))
        }

    suspend fun inspectPosition(fen: String): Result<ChessPositionSnapshot>

    suspend fun inspectVariantPosition(
        variant: ChessVariant,
        fen: String,
    ): Result<ChessPositionSnapshot> =
        if (variant == ChessVariant.STANDARD) {
            inspectPosition(fen)
        } else {
            Result.failure(CoreError.UnsupportedCapability("Variant inspection requires the UniFFI core"))
        }

    /**
     * Squares [fromSquare] can be premoved to. [assumed] is the premove queue already built, so a
     * chained premove is generated from where the player's own pieces will stand.
     */
    suspend fun premoveTargets(
        variant: ChessVariant,
        fen: String,
        fromSquare: String,
        assumed: List<PremoveStepModel>,
    ): Result<List<PremoveTargetModel>> =
        Result.failure(CoreError.UnsupportedCapability("Premove targets require the UniFFI core"))

    suspend fun applyMove(
        fen: String,
        fromSquare: String,
        toSquare: String,
        promotion: ChessPieceRole? = null,
    ): Result<AppliedMoveModel>

    suspend fun applyUciMove(fen: String, uci: String): Result<AppliedMoveModel>

    suspend fun applyVariantMove(
        variant: ChessVariant,
        fen: String,
        fromSquare: String,
        toSquare: String,
        promotion: ChessPieceRole? = null,
    ): Result<AppliedMoveModel> =
        if (variant == ChessVariant.STANDARD) {
            applyMove(fen, fromSquare, toSquare, promotion)
        } else {
            Result.failure(CoreError.UnsupportedCapability("Variant moves require the UniFFI core"))
        }

    suspend fun applyVariantUciMove(
        variant: ChessVariant,
        fen: String,
        uci: String,
    ): Result<AppliedMoveModel> =
        if (variant == ChessVariant.STANDARD) {
            applyUciMove(fen, uci)
        } else {
            Result.failure(CoreError.UnsupportedCapability("Variant moves require the UniFFI core"))
        }

    suspend fun replayGameLine(
        initialFen: String? = null,
        movesUci: List<String>,
    ): Result<GameReplayModel>

    suspend fun replayVariantGameLine(
        variant: ChessVariant,
        initialFen: String? = null,
        movesUci: List<String>,
    ): Result<GameReplayModel> =
        if (variant == ChessVariant.STANDARD) {
            replayGameLine(initialFen, movesUci)
        } else {
            Result.failure(CoreError.UnsupportedCapability("Variant replays require the UniFFI core"))
        }

    suspend fun parsePgn(pgn: String): Result<ParsedPgnModel>

    suspend fun parseVariantPgn(
        variant: ChessVariant,
        pgn: String,
    ): Result<ParsedPgnModel> = parsePgn(pgn)

    suspend fun exportPgn(
        headers: List<PgnHeaderModel> = emptyList(),
        initialFen: String? = null,
        movesUci: List<String>,
        resultOverride: String? = null,
    ): Result<String>

    suspend fun exportVariantPgn(
        variant: ChessVariant,
        headers: List<PgnHeaderModel> = emptyList(),
        initialFen: String? = null,
        movesUci: List<String>,
        resultOverride: String? = null,
    ): Result<String> = exportPgn(headers, initialFen, movesUci, resultOverride)
}
