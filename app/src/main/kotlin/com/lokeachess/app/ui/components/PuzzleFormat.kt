package com.lokeachess.app.ui.components

private val camelBoundary = Regex("([a-z])([A-Z])")
private val mateIn = Regex("(?i)mate\\s*in\\s*(\\d+)")

fun formatPuzzleTheme(theme: String): String {
    mateIn.find(theme)?.let { match ->
        return "Mate in ${match.groupValues[1]}"
    }
    val spaced = theme.replace(camelBoundary, "$1 $2").lowercase()
    return spaced.replaceFirstChar { it.uppercase() }
}
