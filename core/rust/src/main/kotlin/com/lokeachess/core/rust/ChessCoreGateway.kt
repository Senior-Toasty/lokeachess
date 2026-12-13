package com.lokeachess.core.rust

/**
 * Clean Kotlin gateway abstracting the UniFFI Rust core for the Android application.
 */
interface ChessCoreGateway {
    suspend fun getMetadata(): Result<CoreMetadata>

    suspend fun verifyBridge(echoToken: String): Result<String>

    suspend fun describeCapability(capability: CoreCapability): Result<String>

    suspend fun getStandardStartFen(): Result<String>

    suspend fun inspectPosition(fen: String): Result<ChessPositionSnapshot>

    suspend fun applyMove(
        fen: String,
        fromSquare: String,
        toSquare: String,
        promotion: ChessPieceRole? = null,
    ): Result<AppliedMoveModel>

    suspend fun applyUciMove(fen: String, uci: String): Result<AppliedMoveModel>

    suspend fun replayGameLine(
        initialFen: String? = null,
        movesUci: List<String>,
    ): Result<GameReplayModel>

    suspend fun parsePgn(pgn: String): Result<ParsedPgnModel>

    suspend fun exportPgn(
        headers: List<PgnHeaderModel> = emptyList(),
        initialFen: String? = null,
        movesUci: List<String>,
        resultOverride: String? = null,
    ): Result<String>
}
