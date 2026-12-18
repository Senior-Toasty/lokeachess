package com.lokeachess.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

private val DarkColorScheme = darkColorScheme(
    primary = LokeachessColors.DarkPrimary,
    onPrimary = LokeachessColors.DarkOnPrimary,
    primaryContainer = LokeachessColors.DarkPrimaryContainer,
    onPrimaryContainer = LokeachessColors.DarkOnPrimaryContainer,
    secondary = LokeachessColors.DarkSecondary,
    onSecondary = LokeachessColors.DarkOnSecondary,
    secondaryContainer = LokeachessColors.DarkSecondaryContainer,
    onSecondaryContainer = LokeachessColors.DarkOnSecondaryContainer,
    tertiary = LokeachessColors.DarkTertiary,
    onTertiary = LokeachessColors.DarkOnTertiary,
    tertiaryContainer = LokeachessColors.DarkTertiaryContainer,
    onTertiaryContainer = LokeachessColors.DarkOnTertiaryContainer,
    error = LokeachessColors.DarkError,
    onError = LokeachessColors.DarkOnError,
    errorContainer = LokeachessColors.DarkErrorContainer,
    onErrorContainer = LokeachessColors.DarkOnErrorContainer,
    background = LokeachessColors.DarkBackground,
    onBackground = LokeachessColors.DarkOnBackground,
    surface = LokeachessColors.DarkSurface,
    onSurface = LokeachessColors.DarkOnSurface,
    surfaceVariant = LokeachessColors.DarkSurfaceVariant,
    onSurfaceVariant = LokeachessColors.DarkOnSurfaceVariant,
    surfaceDim = LokeachessColors.DarkSurfaceDim,
    surfaceBright = LokeachessColors.DarkSurfaceBright,
    surfaceContainerLowest = LokeachessColors.DarkSurfaceContainerLowest,
    surfaceContainerLow = LokeachessColors.DarkSurfaceContainerLow,
    surfaceContainer = LokeachessColors.DarkSurfaceContainer,
    surfaceContainerHigh = LokeachessColors.DarkSurfaceContainerHigh,
    surfaceContainerHighest = LokeachessColors.DarkSurfaceContainerHighest,
    outline = LokeachessColors.DarkOutline,
    outlineVariant = LokeachessColors.DarkOutlineVariant,
    inverseSurface = LokeachessColors.DarkInverseSurface,
    inverseOnSurface = LokeachessColors.DarkInverseOnSurface,
    inversePrimary = LokeachessColors.DarkInversePrimary,
)

private val LightColorScheme = lightColorScheme(
    primary = LokeachessColors.LightPrimary,
    onPrimary = LokeachessColors.LightOnPrimary,
    primaryContainer = LokeachessColors.LightPrimaryContainer,
    onPrimaryContainer = LokeachessColors.LightOnPrimaryContainer,
    secondary = LokeachessColors.LightSecondary,
    onSecondary = LokeachessColors.LightOnSecondary,
    secondaryContainer = LokeachessColors.LightSecondaryContainer,
    onSecondaryContainer = LokeachessColors.LightOnSecondaryContainer,
    tertiary = LokeachessColors.LightTertiary,
    onTertiary = LokeachessColors.LightOnTertiary,
    tertiaryContainer = LokeachessColors.LightTertiaryContainer,
    onTertiaryContainer = LokeachessColors.LightOnTertiaryContainer,
    error = LokeachessColors.LightError,
    onError = LokeachessColors.LightOnError,
    errorContainer = LokeachessColors.LightErrorContainer,
    onErrorContainer = LokeachessColors.LightOnErrorContainer,
    background = LokeachessColors.LightBackground,
    onBackground = LokeachessColors.LightOnBackground,
    surface = LokeachessColors.LightSurface,
    onSurface = LokeachessColors.LightOnSurface,
    surfaceVariant = LokeachessColors.LightSurfaceVariant,
    onSurfaceVariant = LokeachessColors.LightOnSurfaceVariant,
    surfaceDim = LokeachessColors.LightSurfaceDim,
    surfaceBright = LokeachessColors.LightSurfaceBright,
    surfaceContainerLowest = LokeachessColors.LightSurfaceContainerLowest,
    surfaceContainerLow = LokeachessColors.LightSurfaceContainerLow,
    surfaceContainer = LokeachessColors.LightSurfaceContainer,
    surfaceContainerHigh = LokeachessColors.LightSurfaceContainerHigh,
    surfaceContainerHighest = LokeachessColors.LightSurfaceContainerHighest,
    outline = LokeachessColors.LightOutline,
    outlineVariant = LokeachessColors.LightOutlineVariant,
    inverseSurface = LokeachessColors.LightInverseSurface,
    inverseOnSurface = LokeachessColors.LightInverseOnSurface,
    inversePrimary = LokeachessColors.LightInversePrimary,
)

val LocalLokeTheme = staticCompositionLocalOf<LokeTheme?> { null }

val LocalLokeTints = staticCompositionLocalOf {
    LokeTints(
        washLilac = LokeachessColors.WashLilacLight,
        washBlush = LokeachessColors.WashBlushLight,
        washMint = LokeachessColors.WashMintLight,
        washButter = LokeachessColors.WashButterLight,
        evalAdvantage = LokeachessColors.EvalAdvantageLight,
    )
}

val LocalBoardColors = staticCompositionLocalOf {
    BoardColors(
        lightSquare = LokeachessColors.BoardLightDefault,
        darkSquare = LokeachessColors.BoardDarkDefault,
        highlight = LokeachessColors.BoardHighlightDefault,
        selection = LokeachessColors.LightPrimary.copy(alpha = 0.35f),
        lastMove = LokeachessColors.BoardHighlightDefault.copy(alpha = 0.55f),
        legalDestination = LokeachessColors.LightPrimary.copy(alpha = 0.45f),
        coordinateOnLight = LokeachessColors.LightOnSurfaceVariant,
        coordinateOnDark = LokeachessColors.LightOnSurface.copy(alpha = 0.72f),
        checkGlow = LokeachessColors.LightError.copy(alpha = 0.55f),
        whitePieceFill = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        blackPieceFill = androidx.compose.ui.graphics.Color(0xFF1E2024),
        pieceOutline = androidx.compose.ui.graphics.Color(0xFF1E2024),
        blackPieceOutline = androidx.compose.ui.graphics.Color(0xFFF8FAF7),
    ).withPremoveColors()
}

/**
 * Applies the Lokeachess colour scheme, typography and shapes.
 *
 * [boardColors] lets the theme picker restyle boards without touching screen code.
 */
@Composable
fun LokeachessTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    boardColors: BoardColors? = null,
    lokeTheme: LokeTheme? = null,
    content: @Composable () -> Unit,
) {
    if (lokeTheme != null) {
        CompositionLocalProvider(
            LocalLokeTheme provides lokeTheme,
            LocalLokeTints provides lokeTheme.tints,
            LocalBoardColors provides (boardColors ?: lokeTheme.boardColors),
            LocalMinimumInteractiveComponentSize provides LokeTouchTargets.MinHeight,
        ) {
            MaterialTheme(
                colorScheme = lokeTheme.colorScheme,
                typography = LokeachessTypography,
                shapes = LokeachessShapes,
                content = content,
            )
        }
        return
    }
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val tints = if (darkTheme) {
        LokeTints(
            washLilac = LokeachessColors.WashLilacDark,
            washBlush = LokeachessColors.WashBlushDark,
            washMint = LokeachessColors.WashMintDark,
            washButter = LokeachessColors.WashButterDark,
            evalAdvantage = LokeachessColors.EvalAdvantageDark,
        )
    } else {
        LokeTints(
            washLilac = LokeachessColors.WashLilacLight,
            washBlush = LokeachessColors.WashBlushLight,
            washMint = LokeachessColors.WashMintLight,
            washButter = LokeachessColors.WashButterLight,
            evalAdvantage = LokeachessColors.EvalAdvantageLight,
        )
    }
    val resolvedBoard = boardColors ?: defaultBoardColors(darkTheme)

    CompositionLocalProvider(
        LocalLokeTheme provides null,
        LocalLokeTints provides tints,
        LocalBoardColors provides resolvedBoard,
        LocalMinimumInteractiveComponentSize provides LokeTouchTargets.MinHeight,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LokeachessTypography,
            shapes = LokeachessShapes,
            content = content,
        )
    }
}

fun defaultBoardColors(darkTheme: Boolean): BoardColors = BoardColors(
    lightSquare = if (darkTheme) LokeachessColors.LightSurfaceContainerLow else LokeachessColors.BoardLightDefault,
    darkSquare = LokeachessColors.BoardDarkDefault,
    highlight = LokeachessColors.BoardHighlightDefault,
    selection = LokeachessColors.LightPrimary.copy(alpha = 0.35f),
    lastMove = LokeachessColors.BoardHighlightDefault.copy(alpha = 0.55f),
    legalDestination = LokeachessColors.LightPrimary.copy(alpha = 0.45f),
    coordinateOnLight = LokeachessColors.LightOnSurfaceVariant,
    coordinateOnDark = LokeachessColors.LightOnSurface.copy(alpha = 0.72f),
    checkGlow = LokeachessColors.LightError.copy(alpha = 0.55f),
    whitePieceFill = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    blackPieceFill = androidx.compose.ui.graphics.Color(0xFF1E2024),
    pieceOutline = androidx.compose.ui.graphics.Color(0xFF1E2024),
).withThemedPieces(LokeachessColors.LightPrimary).withPremoveColors()
