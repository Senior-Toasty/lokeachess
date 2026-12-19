package com.lokeachess.app.ui.screens.openings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lokeachess.core.chess.catalog.OpeningFamilySummary
import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.designsystem.components.LokeClickableSurface
import com.lokeachess.core.designsystem.components.LokeTag
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeTouchTargets
import com.lokeachess.core.designsystem.theme.LokeType

/**
 * One catalogue row: a title, a supporting line and its ECO code. Used for search results,
 * family members and related variations, so a row looks the same wherever it appears.
 */
@Composable
internal fun OpeningRow(
    title: String,
    subtitle: String,
    eco: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    LokeClickableSurface(
        onClick = onClick,
        selected = selected,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = LokeTouchTargets.MinHeight),
        contentPadding = PaddingValues(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Md),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            trailing?.invoke()
            Text(
                text = eco,
                style = LokeType.MonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A catalogue row in a list: the full name, its variation and move count. */
@Composable
internal fun OpeningRow(
    summary: OpeningSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showFamily: Boolean = true,
) {
    val subtitle = if (showFamily) {
        "${summary.family} · ${summary.moveCount} ${if (summary.moveCount == 1) "move" else "moves"}"
    } else {
        "${summary.variationLabel} · ${summary.moveCount} ${if (summary.moveCount == 1) "move" else "moves"}"
    }
    OpeningRow(
        title = if (showFamily) summary.name else summary.variationLabel,
        subtitle = subtitle,
        eco = summary.eco,
        onClick = onClick,
        modifier = modifier,
    )
}

/** A family row: its name, the ECO range it covers and how many lines it holds. */
@Composable
internal fun FamilyRow(
    family: OpeningFamilySummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OpeningRow(
        title = family.family,
        subtitle = buildString {
            append(family.eco)
            append(" · ")
            append(family.openingCount)
            append(if (family.openingCount == 1) " opening" else " openings")
            if (family.variationCount > 0) {
                append(" · ")
                append(family.variationCount)
                append(if (family.variationCount == 1) " variation" else " variations")
            }
        },
        eco = family.ecoVolume,
        onClick = onClick,
        modifier = modifier,
    )
}

/** Small label/value pair used in the detail metadata card. */
@Composable
internal fun MetaRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.35f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.65f),
        )
    }
}

/** The footer that asks for the next page when it scrolls into view. */
@Composable
internal fun PageFooter(
    loading: Boolean,
    exhausted: Boolean,
    onLoadMore: () -> Unit,
    endLabel: String,
) {
    when {
        loading -> Text(
            text = "Loading more…",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = LokeSpacing.Lg),
        )
        exhausted -> Text(
            text = endLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = LokeSpacing.Lg),
        )
        else -> LaunchedEffect(Unit) { onLoadMore() }
    }
}

/** A small pill for a tag such as "Main line" or a volume letter. */
@Composable
internal fun OpeningTag(text: String) {
    LokeTag(
        text = text,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
