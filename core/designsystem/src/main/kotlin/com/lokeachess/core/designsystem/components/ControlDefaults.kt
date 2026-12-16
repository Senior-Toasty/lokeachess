package com.lokeachess.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/**
 * One soft hairline for every tappable control so pale pills and cards stay
 * legible without drawing attention away from their content.
 */
object LokeControlDefaults {
    val BorderWidth = 1.dp

    @Composable
    fun border(selected: Boolean = false): BorderStroke = BorderStroke(
        width = BorderWidth,
        color = if (selected) {
            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        },
    )
}
