package com.lokeachess.core.stockfish

/**
 * Twelve calibrated engine levels. Levels 1-2 use Fairy-Stockfish's negative
 * Skill Level support; levels 3-12 run on the bundled official Stockfish.
 */
enum class DifficultyLevel(
    val level: Int,
    val skillLevel: Int,
    val multiPv: Int,
    val moveTimeMs: Long,
    val threads: Int,
    val hashMb: Int,
) {
    LEVEL_1(1, -12, 10, 500L, 1, 16),
    LEVEL_2(2, -6, 8, 500L, 1, 16),
    LEVEL_3(3, 0, 6, 610L, 1, 24),
    LEVEL_4(4, 4, 5, 765L, 1, 24),
    LEVEL_5(5, 7, 5, 920L, 1, 32),
    LEVEL_6(6, 9, 4, 1_075L, 2, 32),
    LEVEL_7(7, 11, 4, 1_225L, 2, 48),
    LEVEL_8(8, 13, 4, 1_380L, 2, 48),
    LEVEL_9(9, 15, 4, 1_535L, 2, 64),
    LEVEL_10(10, 17, 4, 1_690L, 2, 64),
    LEVEL_11(11, 19, 4, 1_845L, 2, 96),
    LEVEL_12(12, 20, 4, 2_000L, 2, 128),
    ;

    val displayName: String get() = "Stockfish level $level"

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
