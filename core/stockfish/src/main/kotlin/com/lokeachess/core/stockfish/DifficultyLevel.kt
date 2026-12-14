package com.lokeachess.core.stockfish

/**
 * Twelve calibrated Stockfish strength levels. Skill values stay within the
 * official Stockfish 0..20 range so every level works with the bundled engine;
 * non-standard variants are the only configurations that require Fairy-Stockfish.
 */
enum class DifficultyLevel(
    val level: Int,
    val skillLevel: Int,
    val multiPv: Int,
    val moveTimeMs: Long,
    val threads: Int,
    val hashMb: Int,
) {
    LEVEL_1(1, 0, 10, 100L, 1, 16),
    LEVEL_2(2, 1, 8, 150L, 1, 16),
    LEVEL_3(3, 3, 6, 200L, 1, 16),
    LEVEL_4(4, 4, 4, 300L, 1, 24),
    LEVEL_5(5, 6, 3, 400L, 1, 24),
    LEVEL_6(6, 8, 2, 500L, 1, 32),
    LEVEL_7(7, 10, 2, 600L, 1, 32),
    LEVEL_8(8, 12, 1, 750L, 1, 48),
    LEVEL_9(9, 14, 1, 900L, 2, 64),
    LEVEL_10(10, 16, 1, 1_100L, 2, 64),
    LEVEL_11(11, 18, 1, 1_400L, 3, 96),
    LEVEL_12(12, 20, 1, 1_800L, 4, 128),
    ;

    val displayName: String get() = "Level $level"

    fun engineConfig(maxThreads: Int = Runtime.getRuntime().availableProcessors()): EngineConfiguration =
        EngineConfiguration(
            presetName = displayName,
            skillLevel = skillLevel,
            limitStrength = false,
            uciElo = null,
            searchDepth = null,
            moveTimeMs = moveTimeMs,
            threads = threads.coerceIn(1, maxThreads.coerceAtLeast(1)),
            hashMb = hashMb,
            multiPv = multiPv,
            uciVariant = "chess",
        )

    companion object {
        val DEFAULT: DifficultyLevel = LEVEL_4

        fun fromLevel(level: Int): DifficultyLevel =
            entries.firstOrNull { it.level == level } ?: DEFAULT

        fun fromName(name: String?): DifficultyLevel =
            entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
