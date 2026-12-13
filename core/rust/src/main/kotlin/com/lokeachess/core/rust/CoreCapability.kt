package com.lokeachess.core.rust

/**
 * Planned Rust core domain capabilities exposed to Android layers.
 */
enum class CoreCapability(val id: String, val label: String) {
    CHESS_RULES(id = "chess_rules", label = "Chess Rules & Variants"),
    PUZZLE_PROCESSING(id = "puzzle_processing", label = "Puzzle Processing"),
    GAME_ANALYSIS(id = "game_analysis", label = "Game Analysis"),
}
