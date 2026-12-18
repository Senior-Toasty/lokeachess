package com.lokeachess.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.math.pow

/**
 * Indicator tones for one board, expressed as solid colours taken from the palette.
 *
 * A tone is not drawn as-is: the board asks for the tone to draw on a specific square, and
 * [BoardIndicatorContrast] moves it away from that square's colour until the painted result
 * is visible. That is why a palette accent that happens to match a square can still mark a
 * legal move.
 */
data class BoardIndicators(
    /** Base tone for the legal-move dot on an empty square. */
    val legal: Color,
    /** Base tone for the ring drawn around a piece that can be captured. */
    val capture: Color,
    /** Base tone for the border of the selected square. */
    val selection: Color,
) {
    /** Colour to paint for a legal-move dot on [square], including its softness. */
    fun legalOn(square: Color): Color = painted(legal, square, DOT_ALPHA)

    /** Colour to paint for the capture ring on [square]. */
    fun captureOn(square: Color): Color = painted(capture, square, RING_ALPHA)

    /** Colour to paint for the selected-square border on [square]. */
    fun selectionOn(square: Color): Color = painted(selection, square, BORDER_ALPHA)

    private fun painted(base: Color, square: Color, alpha: Float): Color =
        BoardIndicatorContrast.on(square, base, alpha).copy(alpha = alpha)

    companion object {
        const val DOT_ALPHA = 0.70f
        const val RING_ALPHA = 0.92f
        const val BORDER_ALPHA = 1f
    }
}

/**
 * Keeps board indicators visible on any square, for any palette.
 *
 * The palette supplies the hue and saturation; this object only moves the tone's lightness
 * until the painted indicator reaches [MIN_CONTRAST] against the square it sits on (WCAG 2.1
 * non-text contrast). A green accent stays green on a dark board, it does not turn grey. No
 * theme is special-cased.
 */
object BoardIndicatorContrast {
    const val MIN_CONTRAST = 3f

    private const val SEARCH_STEPS = 16

    /** Slightly above the requirement so 8-bit colour rounding cannot drop below it. */
    private const val SEARCH_TARGET = MIN_CONTRAST + 0.05f

    /**
     * [base] painted at [alpha] over [background], lightened or darkened only as far as
     * needed to reach [minContrast]. When [base] is already visible it is returned
     * unchanged, so well-matched palettes keep their exact tint.
     */
    fun on(
        background: Color,
        base: Color,
        alpha: Float = 1f,
        minContrast: Float = MIN_CONTRAST,
    ): Color {
        val target = maxOf(minContrast, SEARCH_TARGET)
        if (renderedContrast(base, background, alpha) >= target) return base
        val lighten = renderedContrast(Color.White, background, alpha) >=
            renderedContrast(Color.Black, background, alpha)
        val hsl = base.toHsl()
        var low = if (lighten) hsl.lightness else 0f
        var high = if (lighten) 1f else hsl.lightness
        repeat(SEARCH_STEPS) {
            val mid = (low + high) / 2f
            val reached = renderedContrast(hsl.withLightness(mid), background, alpha) >= target
            if (reached == lighten) high = mid else low = mid
        }
        return hsl.withLightness(if (lighten) high else low)
    }

    /** Contrast of [color] after painting it at [alpha] over [background]. */
    fun renderedContrast(color: Color, background: Color, alpha: Float): Float =
        contrastRatio(color.copy(alpha = alpha).compositeOver(background), background)

    /** Contrast of a colour that is already painted (its own alpha included) over [background]. */
    fun visibleContrast(color: Color, background: Color): Float =
        contrastRatio(color.compositeOver(background), background)

    fun contrastRatio(foreground: Color, background: Color): Float {
        val first = relativeLuminance(foreground)
        val second = relativeLuminance(background)
        return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
    }

    fun relativeLuminance(color: Color): Float =
        0.2126f * linearize(color.red) + 0.7152f * linearize(color.green) + 0.0722f * linearize(color.blue)

    private fun linearize(channel: Float): Float =
        if (channel <= 0.03928f) channel / 12.92f else ((channel + 0.055f) / 1.055f).pow(2.4f)

    /** Hue of [color] in 0..1, so callers can check that a tone kept the palette's colour. */
    internal fun hueOf(color: Color): Float = color.toHsl().hue

    private data class Hsl(val hue: Float, val saturation: Float, val lightness: Float) {
        fun withLightness(value: Float): Color =
            Color.hsl(hue = hue * 360f, saturation = saturation, lightness = value)
    }

    private fun Color.toHsl(): Hsl {
        val highest = maxOf(red, green, blue)
        val lowest = minOf(red, green, blue)
        val lightness = (highest + lowest) / 2f
        val delta = highest - lowest
        if (delta == 0f) return Hsl(0f, 0f, lightness)
        val saturation = if (lightness > 0.5f) {
            delta / (2f - highest - lowest)
        } else {
            delta / (highest + lowest)
        }
        val hue = when (highest) {
            red -> ((green - blue) / delta + if (green < blue) 6f else 0f) / 6f
            green -> ((blue - red) / delta + 2f) / 6f
            else -> ((red - green) / delta + 4f) / 6f
        }
        return Hsl(hue, saturation, lightness)
    }
}
