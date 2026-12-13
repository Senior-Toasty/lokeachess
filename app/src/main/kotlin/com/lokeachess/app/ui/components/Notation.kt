package com.lokeachess.app.ui.components

/**
 * Renders SAN moves with move numbers, starting from the given full move.
 */
fun formatSanLine(sanMoves: List<String>, startingFullMove: Int, whiteToMove: Boolean): String {
    if (sanMoves.isEmpty()) return ""
    val builder = StringBuilder()
    var number = startingFullMove.coerceAtLeast(1)
    var white = whiteToMove
    sanMoves.forEach { san ->
        if (white) {
            builder.append(number).append(". ")
        } else if (builder.isEmpty()) {
            builder.append(number).append("... ")
        }
        builder.append(san).append(' ')
        if (white) {
            white = false
        } else {
            white = true
            number += 1
        }
    }
    return builder.toString().trim()
}

fun uciSquares(uci: String): Set<String> {
    if (uci.length < 4) return emptySet()
    return setOf(uci.substring(0, 2), uci.substring(2, 4))
}
