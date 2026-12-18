package com.lokeachess.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Lokeachess colour tokens. Values come from the Stitch reference design system
 * (`lokeachess_design_system.md`), light and dark schemes.
 */
object LokeachessColors {
    // Playful tint washes and board tokens (light).
    val WashLilacLight = Color(0xFFE6EEFF)
    val WashBlushLight = Color(0xFFFFE6E0)
    val WashMintLight = Color(0xFFDCF7EB)
    val WashButterLight = Color(0xFFFFF4C2)
    val BoardLightDefault = Color(0xFFFAFBF9)
    val BoardDarkDefault = Color(0xFF94C9B1)
    val BoardHighlightDefault = Color(0xFFF7E57C)
    val EvalAdvantageLight = Color(0xFF1A6B54)

    // Playful tint washes and board tokens (dark).
    val WashLilacDark = Color(0xFF1B2740)
    val WashBlushDark = Color(0xFF3A1A14)
    val WashMintDark = Color(0xFF102B22)
    val WashButterDark = Color(0xFF332B0F)
    val EvalAdvantageDark = Color(0xFF8AD5B9)

    val LightPrimary = Color(0xFF00523E)
    val LightOnPrimary = Color(0xFFFFFFFF)
    val LightPrimaryContainer = Color(0xFF1A6B54)
    val LightOnPrimaryContainer = Color(0xFF9DE9CC)
    val LightSecondary = Color(0xFFAC331B)
    val LightOnSecondary = Color(0xFFFFFFFF)
    val LightSecondaryContainer = Color(0xFFFFDAD3)
    val LightOnSecondaryContainer = Color(0xFF640C00)
    val LightTertiary = Color(0xFF003EA9)
    val LightOnTertiary = Color(0xFFFFFFFF)
    val LightTertiaryContainer = Color(0xFFDBE1FF)
    val LightOnTertiaryContainer = Color(0xFF00174B)
    val LightError = Color(0xFFBA1A1A)
    val LightOnError = Color(0xFFFFFFFF)
    val LightErrorContainer = Color(0xFFFFDAD6)
    val LightOnErrorContainer = Color(0xFF93000A)
    val LightBackground = Color(0xFFF8FAF7)
    val LightOnBackground = Color(0xFF191C1B)
    val LightSurface = Color(0xFFF8FAF7)
    val LightSurfaceDim = Color(0xFFD8DBD8)
    val LightSurfaceBright = Color(0xFFF8FAF7)
    val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
    val LightSurfaceContainerLow = Color(0xFFF2F4F1)
    val LightSurfaceContainer = Color(0xFFECEEEC)
    val LightSurfaceContainerHigh = Color(0xFFE7E9E6)
    val LightSurfaceContainerHighest = Color(0xFFE1E3E0)
    val LightOnSurface = Color(0xFF191C1B)
    val LightSurfaceVariant = Color(0xFFDAE5DE)
    val LightOnSurfaceVariant = Color(0xFF3F4944)
    val LightOutline = Color(0xFF6F7974)
    val LightOutlineVariant = Color(0xFFBEC9C3)
    val LightInverseSurface = Color(0xFF2E3130)
    val LightInverseOnSurface = Color(0xFFEFF1EF)
    val LightInversePrimary = Color(0xFF8AD5B9)

    val DarkPrimary = Color(0xFF8AD5B9)
    val DarkOnPrimary = Color(0xFF00382A)
    val DarkPrimaryContainer = Color(0xFF1A6B54)
    val DarkOnPrimaryContainer = Color(0xFF9DE9CC)
    val DarkSecondary = Color(0xFFFFB4A4)
    val DarkOnSecondary = Color(0xFF640C00)
    val DarkSecondaryContainer = Color(0xFF8B1B05)
    val DarkOnSecondaryContainer = Color(0xFFFF9A85)
    val DarkTertiary = Color(0xFFB4C5FF)
    val DarkOnTertiary = Color(0xFF002A78)
    val DarkTertiaryContainer = Color(0xFF0053DC)
    val DarkOnTertiaryContainer = Color(0xFFCED8FF)
    val DarkError = Color(0xFFFFB4AB)
    val DarkOnError = Color(0xFF690005)
    val DarkErrorContainer = Color(0xFF93000A)
    val DarkOnErrorContainer = Color(0xFFFFDAD6)
    val DarkBackground = Color(0xFF111413)
    val DarkOnBackground = Color(0xFFE1E3E0)
    val DarkSurface = Color(0xFF111413)
    val DarkSurfaceDim = Color(0xFF111413)
    val DarkSurfaceBright = Color(0xFF373A38)
    val DarkSurfaceContainerLowest = Color(0xFF0C0F0E)
    val DarkSurfaceContainerLow = Color(0xFF191C1B)
    val DarkSurfaceContainer = Color(0xFF1D201F)
    val DarkSurfaceContainerHigh = Color(0xFF272B29)
    val DarkSurfaceContainerHighest = Color(0xFF323534)
    val DarkOnSurface = Color(0xFFE1E3E0)
    val DarkSurfaceVariant = Color(0xFF3F4944)
    val DarkOnSurfaceVariant = Color(0xFFBEC9C3)
    val DarkOutline = Color(0xFF89938D)
    val DarkOutlineVariant = Color(0xFF3F4944)
    val DarkInverseSurface = Color(0xFFE1E3E0)
    val DarkInverseOnSurface = Color(0xFF2E3130)
    val DarkInversePrimary = Color(0xFF196A54)
}

/**
 * Extra tint tokens that Material 3's scheme does not model.
 */
data class LokeTints(
    val washLilac: Color,
    val washBlush: Color,
    val washMint: Color,
    val washButter: Color,
    val evalAdvantage: Color,
)

/**
 * The premove red.
 *
 * A board can be red itself (the Sangria palette uses #C0392B for its light squares), so a
 * single fixed red would disappear on some palettes. The design system keeps two tones of the
 * same red and [forBoard] picks the one that stays furthest from both squares of the board it
 * is drawn on, which keeps every palette readable. [PremoveContrastTest] checks the distance.
 */
object PremoveColors {
    /** Deeper tone for light boards. */
    val Deep = Color(0xFFB3261E)

    /** Lighter tone for dark boards. */
    val Bright = Color(0xFFFF7A70)

    fun forBoard(lightSquare: Color, darkSquare: Color): Color {
        val deep = minOf(distance(Deep, lightSquare), distance(Deep, darkSquare))
        val bright = minOf(distance(Bright, lightSquare), distance(Bright, darkSquare))
        return if (bright > deep) Bright else Deep
    }

    /** CIE76 colour difference, so the choice follows perception rather than luminance alone. */
    fun distance(left: Color, right: Color): Float {
        val a = lab(left)
        val b = lab(right)
        val dl = a[0] - b[0]
        val da = a[1] - b[1]
        val db = a[2] - b[2]
        return sqrt(dl * dl + da * da + db * db)
    }

    private fun lab(color: Color): FloatArray {
        val r = linearize(color.red)
        val g = linearize(color.green)
        val b = linearize(color.blue)
        val x = 0.4124f * r + 0.3576f * g + 0.1805f * b
        val y = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val z = 0.0193f * r + 0.1192f * g + 0.9505f * b
        val fx = pivot(x / 0.95047f)
        val fy = pivot(y)
        val fz = pivot(z / 1.08883f)
        return floatArrayOf(116f * fy - 16f, 500f * (fx - fy), 200f * (fy - fz))
    }

    private fun pivot(value: Float): Float =
        if (value > 0.008856f) value.pow(1f / 3f) else 7.787f * value + 16f / 116f

    private fun linearize(channel: Float): Float =
        if (channel <= 0.03928f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)
}

/**
 * Resolved colours for a rendered chessboard, including interaction overlays.
 */
data class BoardColors(
    val lightSquare: Color,
    val darkSquare: Color,
    val highlight: Color,
    val selection: Color,
    val lastMove: Color,
    val legalDestination: Color,
    val coordinateOnLight: Color,
    val coordinateOnDark: Color,
    val checkGlow: Color,
    val premoveOrigin: Color = PremoveColors.Deep.copy(alpha = 0.30f),
    val premoveDestination: Color = PremoveColors.Deep.copy(alpha = 0.62f),
    val premoveBadge: Color = PremoveColors.Deep,
    val whitePieceFill: Color,
    val blackPieceFill: Color,
    val pieceOutline: Color,
    val blackPieceOutline: Color = Color(0xFFF8FAF7),
    val whitePieceShade: Color = lerp(whitePieceFill, blackPieceFill, 0.22f),
    val whitePieceHighlight: Color = lerp(whitePieceFill, Color.White, 0.65f),
    val blackPieceShade: Color = lerp(blackPieceFill, Color.Black, 0.40f),
    val blackPieceHighlight: Color = lerp(blackPieceFill, whitePieceFill, 0.38f),
) {
    /**
     * Solid tones the board adapts per square, derived from [legalDestination] and
     * [selection] so a `copy()` that restyles the board keeps them in step.
     */
    val indicators: BoardIndicators
        get() = BoardIndicators(
            legal = legalDestination.copy(alpha = 1f),
            capture = legalDestination.copy(alpha = 1f),
            selection = selection.copy(alpha = 1f),
        )
}

/**
 * Theme-derived Staunty piece colours. White pieces use a pale tint of the
 * palette primary; black pieces use a deep tint, with matching shade and
 * highlight tones for the vector gradients.
 */
data class ThemedPieceColors(
    val whiteFill: Color,
    val blackFill: Color,
    val outline: Color,
    val blackOutline: Color,
    val whiteShade: Color,
    val whiteHighlight: Color,
    val blackShade: Color,
    val blackHighlight: Color,
)

fun themedPieceColors(primary: Color): ThemedPieceColors {
    val whiteFill = lerp(primary, Color.White, 0.88f)
    val blackFill = lerp(primary, Color.Black, 0.82f)
    return ThemedPieceColors(
        whiteFill = whiteFill,
        blackFill = blackFill,
        outline = lerp(blackFill, Color.Black, 0.45f),
        blackOutline = lerp(whiteFill, Color.White, 0.45f),
        whiteShade = lerp(whiteFill, blackFill, 0.24f),
        whiteHighlight = lerp(whiteFill, Color.White, 0.70f),
        blackShade = lerp(blackFill, Color.Black, 0.42f),
        blackHighlight = lerp(blackFill, primary, 0.45f),
    )
}

/**
 * Picks the premove red that reads on this board and derives the origin, destination and badge
 * tones from it, so every palette gets exactly one premove colour.
 */
fun BoardColors.withPremoveColors(): BoardColors {
    val base = PremoveColors.forBoard(lightSquare, darkSquare)
    return copy(
        premoveOrigin = base.copy(alpha = 0.30f),
        premoveDestination = base.copy(alpha = 0.62f),
        premoveBadge = base,
    )
}

fun BoardColors.withThemedPieces(primary: Color): BoardColors {
    val pieces = themedPieceColors(primary)
    return copy(
        whitePieceFill = pieces.whiteFill,
        blackPieceFill = pieces.blackFill,
        pieceOutline = pieces.outline,
        blackPieceOutline = pieces.blackOutline,
        whitePieceShade = pieces.whiteShade,
        whitePieceHighlight = pieces.whiteHighlight,
        blackPieceShade = pieces.blackShade,
        blackPieceHighlight = pieces.blackHighlight,
    )
}
