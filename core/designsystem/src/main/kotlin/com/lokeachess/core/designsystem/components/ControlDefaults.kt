package com.lokeachess.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One soft hairline for every tappable control so pale pills and cards stay
 * legible without drawing attention away from their content.
 *
 * A hairline never sits inside another hairline. Every component that draws a
 * border wraps its content in [BorderedContent]; controls read the local and
 * drop their own border, taking a tonal fill instead. The rule therefore holds
 * for every screen without per-screen decisions.
 */
object LokeControlDefaults {
    val BorderWidth = 1.dp

    /** True while composing inside a component that already draws a hairline. */
    val LocalInsideBorderedContainer = staticCompositionLocalOf { false }

    /** Marks the content of a bordered container, so nested controls drop their border. */
    @Composable
    fun BorderedContent(content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalInsideBorderedContainer provides true, content = content)
    }

    @Composable
    fun isInsideBorderedContainer(): Boolean = LocalInsideBorderedContainer.current

    /** The hairline for a control, or null when a bordered container already frames it. */
    @Composable
    fun border(selected: Boolean = false): BorderStroke? = resolvedBorder(
        insideBorderedContainer = LocalInsideBorderedContainer.current,
        selected = selected,
        selectedColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.65f),
        restingColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    )

    /**
     * Fill for a control. Inside a bordered container the border is replaced by a
     * tonal fill, and pressed or focused controls get one step stronger so the
     * state stays obvious without an outline.
     */
    @Composable
    fun controlFill(
        resting: Color,
        selected: Boolean = false,
        selectedColor: Color = MaterialTheme.colorScheme.primary,
        emphasized: Boolean = false,
        nestedResting: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
        nestedEmphasized: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ): Color = resolvedFill(
        insideBorderedContainer = LocalInsideBorderedContainer.current,
        selected = selected,
        emphasized = emphasized,
        resting = resting,
        selectedColor = selectedColor,
        nestedResting = nestedResting,
        nestedEmphasized = nestedEmphasized,
    )

    /** True while the control is pressed or holds focus, for the stronger fill. */
    @Composable
    fun isEmphasized(interactionSource: MutableInteractionSource): Boolean {
        val pressed by interactionSource.collectIsPressedAsState()
        val focused by interactionSource.collectIsFocusedAsState()
        return pressed || focused
    }
}

internal fun resolvedBorder(
    insideBorderedContainer: Boolean,
    selected: Boolean,
    selectedColor: Color,
    restingColor: Color,
    width: Dp = LokeControlDefaults.BorderWidth,
): BorderStroke? = if (insideBorderedContainer) {
    null
} else {
    BorderStroke(width, if (selected) selectedColor else restingColor)
}

internal fun resolvedFill(
    insideBorderedContainer: Boolean,
    selected: Boolean,
    emphasized: Boolean,
    resting: Color,
    selectedColor: Color,
    nestedResting: Color,
    nestedEmphasized: Color,
): Color = when {
    selected -> if (emphasized) selectedColor.copy(alpha = 0.88f) else selectedColor
    insideBorderedContainer -> if (emphasized) nestedEmphasized else nestedResting
    else -> resting
}
