package com.lokeachess.core.stockfish

/**
 * Validated Stockfish UCI engine & search difficulty configuration.
 * All options map directly to official Stockfish UCI parameters.
 */
data class EngineConfiguration(
    val presetName: String? = null,
    val skillLevel: Int = 10,
    val limitStrength: Boolean = false,
    val uciElo: Int? = null,
    val searchDepth: Int? = 12,
    val moveTimeMs: Long? = 1_000L,
    val threads: Int = 1,
    val hashMb: Int = 32,
    val multiPv: Int = 1,
    val uciVariant: String = "chess",
    val chess960: Boolean = false,
) {
    init {
        require(skillLevel in -20..20) { "Stockfish Skill Level must be in -20..20 (was $skillLevel)" }
        require(threads in 1..16) { "Stockfish Threads must be in 1..16 (was $threads)" }
        require(hashMb in 1..512) { "Stockfish Hash MB must be in 1..512 (was $hashMb)" }
        require(multiPv in 1..10) { "Stockfish MultiPV must be in 1..10 (was $multiPv)" }
        require(uciVariant.isNotBlank() && !uciVariant.any { it.isWhitespace() }) {
            "UCI variant must be a non-blank token (was '$uciVariant')"
        }
        require(uciElo == null || uciElo in 1320..3190) {
            "Stockfish UCI_Elo must be in 1320..3190 (was $uciElo)"
        }
        require(!limitStrength || uciElo != null) {
            "uciElo must be specified when limitStrength is enabled"
        }
        require(searchDepth == null || searchDepth in 1..64) {
            "searchDepth must be in 1..64 (was $searchDepth)"
        }
        require(moveTimeMs == null || moveTimeMs in 20L..120_000L) {
            "moveTimeMs must be in 20..120000 ms (was $moveTimeMs)"
        }
    }

    /**
     * Fairy-Stockfish is required for negative Skill Level values and non-standard variants.
     * The bundled Stockfish 17.1 binary intentionally does not claim either capability.
     */
    val requiresFairyStockfish: Boolean
        get() = skillLevel < 0 || uciVariant != "chess"

    fun toSearchLimits(
        whiteTimeMs: Long? = null,
        blackTimeMs: Long? = null,
        whiteIncrementMs: Long? = null,
        blackIncrementMs: Long? = null,
    ): EngineSearchLimits = EngineSearchLimits(
        depth = searchDepth,
        moveTimeMs = moveTimeMs,
        whiteTimeMs = whiteTimeMs,
        blackTimeMs = blackTimeMs,
        whiteIncrementMs = whiteIncrementMs,
        blackIncrementMs = blackIncrementMs,
        multiPv = multiPv,
    )

    companion object {
        val CASUAL = EngineConfiguration(
            presetName = "Casual",
            skillLevel = 2,
            limitStrength = true,
            uciElo = 1350,
            searchDepth = 6,
            moveTimeMs = 300L,
            threads = 1,
            hashMb = 16,
            multiPv = 1,
        )

        val CLUB = EngineConfiguration(
            presetName = "Club",
            skillLevel = 8,
            limitStrength = true,
            uciElo = 1750,
            searchDepth = 10,
            moveTimeMs = 750L,
            threads = 1,
            hashMb = 32,
            multiPv = 1,
        )

        val COMPETITIVE = EngineConfiguration(
            presetName = "Competitive",
            skillLevel = 15,
            limitStrength = false,
            uciElo = null,
            searchDepth = 14,
            moveTimeMs = 1_500L,
            threads = 2,
            hashMb = 64,
            multiPv = 1,
        )

        val MAXIMUM = EngineConfiguration(
            presetName = "Maximum",
            skillLevel = 20,
            limitStrength = false,
            uciElo = null,
            searchDepth = 18,
            moveTimeMs = 3_000L,
            threads = 2,
            hashMb = 64,
            multiPv = 1,
        )

        val ANALYSIS_DEFAULT = EngineConfiguration(
            presetName = "Analysis",
            skillLevel = 20,
            limitStrength = false,
            uciElo = null,
            searchDepth = 16,
            moveTimeMs = 2_500L,
            threads = 2,
            hashMb = 64,
            multiPv = 3,
        )
    }
}

/**
 * Per-search UCI `go` command bounds.
 */
data class EngineSearchLimits(
    val depth: Int? = null,
    val moveTimeMs: Long? = null,
    val nodes: Long? = null,
    val whiteTimeMs: Long? = null,
    val blackTimeMs: Long? = null,
    val whiteIncrementMs: Long? = null,
    val blackIncrementMs: Long? = null,
    val multiPv: Int = 1,
) {
    init {
        require(depth == null || depth in 1..64) { "depth must be in 1..64" }
        require(moveTimeMs == null || moveTimeMs in 10L..300_000L) { "moveTimeMs must be in 10..300000" }
        require(nodes == null || nodes > 0L) { "nodes must be positive" }
        require(multiPv in 1..10) { "multiPv must be in 1..10" }
        require(depth != null || moveTimeMs != null || nodes != null || whiteTimeMs != null || blackTimeMs != null) {
            "At least one search limit (depth, moveTimeMs, nodes, or clock times) is required"
        }
    }
}
