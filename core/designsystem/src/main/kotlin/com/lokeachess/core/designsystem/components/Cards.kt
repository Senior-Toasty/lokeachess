package com.lokeachess.core.designsystem.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lokeachess.core.designsystem.theme.PillShape

/**
 * Borderless colour-block card used for playful mode tiles and prompt strips.
 */
@Composable
fun LokeTintCard(
    modifier: Modifier = Modifier,
    tint: Color,
    shape: Shape = MaterialTheme.shapes.medium,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        color = tint,
        shape = shape,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/**
 * Neutral surface card with an optional hairline outline. Its content is marked as
 * bordered, so any control inside drops its own hairline.
 */
@Composable
fun LokeSurfaceCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape: Shape = MaterialTheme.shapes.medium,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = shape,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = LokeControlDefaults.border(),
    ) {
        LokeControlDefaults.BorderedContent {
            Column(
                modifier = Modifier.padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

/**
 * Interactive card used for mode tiles and palette choices. Its content is marked as
 * bordered, so any control inside drops its own hairline.
 */
@Composable
fun LokeClickableCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape: Shape = MaterialTheme.shapes.medium,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        color = containerColor,
        shape = shape,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = LokeControlDefaults.border(),
    ) {
        LokeControlDefaults.BorderedContent {
            Column(
                modifier = Modifier.padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

/**
 * Bordered container for arbitrary content (rows, panels, sheets). Draws the single
 * hairline that frames its area and marks the content as bordered, so controls inside
 * never add a second one.
 */
@Composable
fun LokeBorderedSurface(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = color,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = LokeControlDefaults.border(),
    ) {
        LokeControlDefaults.BorderedContent(content = content)
    }
}

/**
 * Clickable surface used for list rows and tiles. It is a control: it keeps the hairline
 * at the top level, drops it inside a bordered container, and takes a tonal fill plus a
 * stronger pressed or focused fill in its place.
 */
@Composable
fun LokeClickableSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    selected: Boolean = false,
    selectedColor: Color = MaterialTheme.colorScheme.primaryContainer,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val emphasized = LokeControlDefaults.isEmphasized(interactionSource)
    Surface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        color = LokeControlDefaults.controlFill(
            resting = if (selected) selectedColor else color,
            selected = selected,
            selectedColor = selectedColor,
            emphasized = emphasized,
            nestedResting = if (selected) selectedColor else color,
        ),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = LokeControlDefaults.border(selected),
        interactionSource = interactionSource,
    ) {
        Box(modifier = Modifier.padding(contentPadding)) {
            content()
        }
    }
}

@Composable
fun LokeSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/**
 * Small pill badge, e.g. "5. d4! Best" or "10+0".
 */
@Composable
fun LokeBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    horizontalPadding: Dp = 12.dp,
) {
    Surface(
        modifier = modifier,
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 4.dp),
        )
    }
}
