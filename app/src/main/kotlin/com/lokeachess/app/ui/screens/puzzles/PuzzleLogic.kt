package com.lokeachess.app.ui.screens.puzzles

import com.lokeachess.core.rust.ChessPieceRole

/**
 * Builds a UCI move string from board interaction.
 */
fun buildUciMove(from: String, to: String, promotion: ChessPieceRole?): String {
    val suffix = when (promotion) {
        ChessPieceRole.QUEEN -> "q"
        ChessPieceRole.ROOK -> "r"
        ChessPieceRole.BISHOP -> "b"
        ChessPieceRole.KNIGHT -> "n"
        else -> ""
    }
    return from.lowercase() + to.lowercase() + suffix
}

/**
 * True when the player's attempted move matches the next solution move.
 * Promotion suffixes are compared only when the solution specifies one.
 */
fun isSolutionMove(expectedUci: String, from: String, to: String, promotion: ChessPieceRole?): Boolean {
    val attempt = buildUciMove(from, to, promotion)
    val expected = expectedUci.trim().lowercase()
    return when (expected.length) {
        5 -> attempt == expected
        4 -> attempt.take(4) == expected
        else -> false
    }
}

fun solutionPromotion(expectedUci: String): ChessPieceRole? = when (expectedUci.getOrNull(4)) {
    'q' -> ChessPieceRole.QUEEN
    'r' -> ChessPieceRole.ROOK
    'b' -> ChessPieceRole.BISHOP
    'n' -> ChessPieceRole.KNIGHT
    else -> null
}

fun nextSolutionIndex(currentIndex: Int, solutionSize: Int): Int = (currentIndex + 1).coerceAtMost(solutionSize)
