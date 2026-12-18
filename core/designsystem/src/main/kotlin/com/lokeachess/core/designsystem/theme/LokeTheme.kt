package com.lokeachess.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/**
 * A complete, serializable-by-id visual theme. Screens consume only MaterialTheme
 * roles plus [tints] and [boardColors], so changing the theme never requires
 * screen-specific colour branches.
 */
data class LokeTheme(
    val id: String,
    val name: String,
    val category: String,
    val isDark: Boolean,
    val colorScheme: ColorScheme,
    val tints: LokeTints,
    val boardColors: BoardColors,
)

fun lokeThemeFromTokens(
    id: String,
    name: String,
    category: String,
    isDark: Boolean,
    primary: Color,
    accent: Color,
    background: Color,
    surface: Color,
    text: Color,
    boardLight: Color,
    boardDark: Color,
): LokeTheme {
    val onPrimary = contrastOn(primary)
    val onAccent = contrastOn(accent)
    val onBackground = contrastOn(background)
    val onSurface = contrastOn(surface)
    val scheme = if (isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = mix(primary, background, 0.72f),
            onPrimaryContainer = mix(primary, text, 0.12f),
            secondary = accent,
            onSecondary = onAccent,
            secondaryContainer = mix(accent, background, 0.72f),
            onSecondaryContainer = mix(accent, text, 0.12f),
            tertiary = accent,
            onTertiary = onAccent,
            tertiaryContainer = mix(accent, background, 0.6f),
            onTertiaryContainer = onBackground,
            error = LokeachessColors.DarkError,
            onError = LokeachessColors.DarkOnError,
            errorContainer = LokeachessColors.DarkErrorContainer,
            onErrorContainer = LokeachessColors.DarkOnErrorContainer,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = mix(surface, text, 0.12f),
            onSurfaceVariant = mix(text, background, 0.22f),
            surfaceDim = mix(surface, Color.Black, 0.18f),
            surfaceBright = mix(surface, Color.White, 0.14f),
            surfaceContainerLowest = mix(surface, Color.Black, 0.22f),
            surfaceContainerLow = mix(surface, Color.White, 0.04f),
            surfaceContainer = mix(surface, Color.White, 0.08f),
            surfaceContainerHigh = mix(surface, Color.White, 0.12f),
            surfaceContainerHighest = mix(surface, Color.White, 0.18f),
            outline = mix(text, background, 0.46f),
            outlineVariant = mix(text, background, 0.68f),
            inverseSurface = onBackground,
            inverseOnSurface = background,
            inversePrimary = mix(primary, Color.White, 0.25f),
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = mix(primary, background, 0.78f),
            onPrimaryContainer = mix(primary, Color.Black, 0.18f),
            secondary = accent,
            onSecondary = onAccent,
            secondaryContainer = mix(accent, background, 0.78f),
            onSecondaryContainer = mix(accent, Color.Black, 0.18f),
            tertiary = accent,
            onTertiary = onAccent,
            tertiaryContainer = mix(accent, background, 0.7f),
            onTertiaryContainer = onBackground,
            error = LokeachessColors.LightError,
            onError = LokeachessColors.LightOnError,
            errorContainer = LokeachessColors.LightErrorContainer,
            onErrorContainer = LokeachessColors.LightOnErrorContainer,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = mix(surface, text, 0.1f),
            onSurfaceVariant = mix(text, background, 0.24f),
            surfaceDim = mix(surface, Color.Black, 0.08f),
            surfaceBright = mix(surface, Color.White, 0.25f),
            surfaceContainerLowest = mix(surface, Color.White, 0.65f),
            surfaceContainerLow = mix(surface, Color.Black, 0.03f),
            surfaceContainer = mix(surface, Color.Black, 0.06f),
            surfaceContainerHigh = mix(surface, Color.Black, 0.1f),
            surfaceContainerHighest = mix(surface, Color.Black, 0.14f),
            outline = mix(text, background, 0.55f),
            outlineVariant = mix(text, background, 0.78f),
            inverseSurface = onBackground,
            inverseOnSurface = background,
            inversePrimary = mix(primary, Color.White, 0.25f),
        )
    }

    val tints = LokeTints(
        washLilac = mix(primary, background, 0.86f),
        washBlush = mix(accent, background, 0.86f),
        washMint = mix(primary, background, 0.92f),
        washButter = mix(accent, background, 0.92f),
        evalAdvantage = if (isDark) LokeachessColors.EvalAdvantageDark else LokeachessColors.EvalAdvantageLight,
    )
    val boardColors = BoardColors(
        lightSquare = boardLight,
        darkSquare = boardDark,
        highlight = accent,
        selection = primary.copy(alpha = 0.34f),
        lastMove = accent.copy(alpha = 0.5f),
        legalDestination = accent.copy(alpha = 0.5f),
        coordinateOnLight = contrastOn(boardLight),
        coordinateOnDark = contrastOn(boardDark),
        checkGlow = LokeachessColors.LightError.copy(alpha = 0.55f),
        whitePieceFill = Color(0xFFFFFFFF),
        blackPieceFill = Color(0xFF1E2024),
        pieceOutline = Color(0xFF1E2024),
        blackPieceOutline = Color(0xFFF8FAF7),
    ).withThemedPieces(primary).withPremoveColors()
    return LokeTheme(
        id = id,
        name = name,
        category = category,
        isDark = isDark,
        colorScheme = scheme,
        tints = tints,
        boardColors = boardColors,
    )
}

private fun mix(from: Color, to: Color, fraction: Float): Color = lerp(from, to, fraction.coerceIn(0f, 1f))

private fun contrastOn(color: Color): Color =
    if (color.luminance() > 0.55f) Color(0xFF111413) else Color(0xFFF8FAF7)
