package com.lokeachess.core.stockfish

enum class EngineLifecycleState {
    STOPPED,
    INITIALIZING,
    READY,
    SEARCHING,
    FAILED,
}

sealed class EngineScore {
    data class Centipawns(val cp: Int) : EngineScore()
    data class Mate(val moves: Int) : EngineScore()
}

data class PrincipalVariation(
    val multiPvIndex: Int,
    val depth: Int,
    val selectiveDepth: Int?,
    val score: EngineScore,
    val nodes: Long?,
    val nps: Long?,
    val timeMs: Long?,
    val pvMovesUci: List<String>,
)

data class EngineSearchResult(
    val bestMoveUci: String,
    val ponderMoveUci: String?,
    val variations: List<PrincipalVariation>,
    val rawBestMoveLine: String,
) {
    val primaryVariation: PrincipalVariation?
        get() = variations.firstOrNull { it.multiPvIndex == 1 } ?: variations.firstOrNull()
}

data class EngineInfo(
    val name: String,
    val author: String,
    val supportedOptions: Set<String>,
    val binaryPath: String,
) {
    val isFairyStockfish: Boolean
        get() = name.contains("fairy", ignoreCase = true)
}

sealed class StockfishError(
    override val message: String,
    override val cause: Throwable? = null,
) : Exception(message, cause) {
    class BinaryNotFound(detail: String) : StockfishError(detail)
    class NotInitialized(detail: String = "Stockfish engine is not initialized") : StockfishError(detail)
    class InitializationFailed(detail: String, cause: Throwable? = null) : StockfishError(detail, cause)
    class ProcessTerminated(detail: String, cause: Throwable? = null) : StockfishError(detail, cause)
    class CommunicationError(detail: String, cause: Throwable? = null) : StockfishError(detail, cause)
    class SearchCancelled(detail: String = "Stockfish search was cancelled") : StockfishError(detail)
    class SearchTimedOut(detail: String) : StockfishError(detail)
    class InvalidResponse(detail: String) : StockfishError(detail)
    class UnsupportedConfiguration(detail: String) : StockfishError(detail)
}
