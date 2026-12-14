package com.lokeachess.app.data

import com.lokeachess.core.stockfish.DifficultyLevel
import com.lokeachess.core.stockfish.EngineConfiguration

/**
 * Stockfish-backed opponents. Ratings map to real UCI_Elo limits where the
 * engine supports them; the strongest bots search at full strength.
 */
data class ChessBot(
    val id: String,
    val name: String,
    val rating: Int,
    val style: String,
    val engineConfig: EngineConfiguration,
) {
    val displayName: String get() = "$name · $rating"

    val suggestedDifficulty: DifficultyLevel
        get() = when {
            rating <= 1_400 -> DifficultyLevel.LEVEL_2
            rating <= 1_500 -> DifficultyLevel.LEVEL_4
            rating <= 1_600 -> DifficultyLevel.LEVEL_5
            rating <= 1_750 -> DifficultyLevel.LEVEL_7
            rating <= 1_900 -> DifficultyLevel.LEVEL_9
            rating <= 2_050 -> DifficultyLevel.LEVEL_10
            rating <= 2_300 -> DifficultyLevel.LEVEL_11
            else -> DifficultyLevel.LEVEL_12
        }
}

object BotCatalog {
    val bots: List<ChessBot> = listOf(
        ChessBot(
            id = "pip",
            name = "Pip",
            rating = 1350,
            style = "Gentle & forgiving",
            engineConfig = EngineConfiguration(
                presetName = "Pip",
                skillLevel = 2,
                limitStrength = true,
                uciElo = 1350,
                searchDepth = 4,
                moveTimeMs = 250L,
                threads = 1,
                hashMb = 16,
                multiPv = 1,
            ),
        ),
        ChessBot(
            id = "clara",
            name = "Clara",
            rating = 1450,
            style = "Calm & positional",
            engineConfig = EngineConfiguration(
                presetName = "Clara",
                skillLevel = 4,
                limitStrength = true,
                uciElo = 1450,
                searchDepth = 5,
                moveTimeMs = 300L,
                threads = 1,
                hashMb = 16,
                multiPv = 1,
            ),
        ),
        ChessBot(
            id = "milo",
            name = "Milo",
            rating = 1550,
            style = "Bright & tactical",
            engineConfig = EngineConfiguration(
                presetName = "Milo",
                skillLevel = 6,
                limitStrength = true,
                uciElo = 1550,
                searchDepth = 6,
                moveTimeMs = 400L,
                threads = 1,
                hashMb = 24,
                multiPv = 1,
            ),
        ),
        ChessBot(
            id = "nora",
            name = "Nora",
            rating = 1700,
            style = "Solid & patient",
            engineConfig = EngineConfiguration(
                presetName = "Nora",
                skillLevel = 8,
                limitStrength = true,
                uciElo = 1700,
                searchDepth = 8,
                moveTimeMs = 500L,
                threads = 1,
                hashMb = 32,
                multiPv = 1,
            ),
        ),
        ChessBot(
            id = "theo",
            name = "Theo",
            rating = 1850,
            style = "Sharp & direct",
            engineConfig = EngineConfiguration(
                presetName = "Theo",
                skillLevel = 10,
                limitStrength = true,
                uciElo = 1850,
                searchDepth = 10,
                moveTimeMs = 700L,
                threads = 1,
                hashMb = 32,
                multiPv = 1,
            ),
        ),
        ChessBot(
            id = "iris",
            name = "Iris",
            rating = 2000,
            style = "Creative & precise",
            engineConfig = EngineConfiguration(
                presetName = "Iris",
                skillLevel = 13,
                limitStrength = true,
                uciElo = 2000,
                searchDepth = 12,
                moveTimeMs = 900L,
                threads = 1,
                hashMb = 48,
                multiPv = 1,
            ),
        ),
        ChessBot(
            id = "atlas",
            name = "Atlas",
            rating = 2200,
            style = "Deep & relentless",
            engineConfig = EngineConfiguration(
                presetName = "Atlas",
                skillLevel = 16,
                limitStrength = false,
                uciElo = null,
                searchDepth = 14,
                moveTimeMs = 1_200L,
                threads = 2,
                hashMb = 64,
                multiPv = 1,
            ),
        ),
        ChessBot(
            id = "vega",
            name = "Vega",
            rating = 2600,
            style = "Full strength",
            engineConfig = EngineConfiguration(
                presetName = "Vega",
                skillLevel = 20,
                limitStrength = false,
                uciElo = null,
                searchDepth = 16,
                moveTimeMs = 1_500L,
                threads = 2,
                hashMb = 64,
                multiPv = 1,
            ),
        ),
    )

    fun byId(id: String): ChessBot = bots.firstOrNull { it.id == id } ?: bots[1]

    fun indexOf(id: String): Int {
        val index = bots.indexOfFirst { it.id == id }
        return if (index >= 0) index else bots.indexOfFirst { it.id == "clara" }.coerceAtLeast(0)
    }
}
