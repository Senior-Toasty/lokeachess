package com.lokeachess.app.ui.screens.repertoire

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.app.ui.components.LokeMessageBanner
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.core.chess.repertoire.RepertoireColor
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeClickableCard
import com.lokeachess.core.designsystem.components.LokeEmptyState
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LocalLokeTints

/**
 * The repertoire overview: White and Black sections, grouped by the category the player typed,
 * with the default repertoire of each colour marked.
 */
@Composable
internal fun RepertoireListScreen(
    state: RepertoireUiState,
    actions: RepertoireActions,
    modifier: Modifier = Modifier,
) {
    ScreenSurface(modifier = modifier) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(
                start = LokeSpacing.PageMargin,
                end = LokeSpacing.PageMargin,
                top = LokeSpacing.Lg,
                bottom = LokeSpacing.BottomBarClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            item(key = "header") {
                RepertoireHeader(
                    title = "Repertoires",
                    subtitle = "Your preparation, saved on this device",
                    backDescription = "Back",
                    onBack = actions.onBack,
                )
            }

            state.message?.let { message ->
                item(key = "message") {
                    LokeMessageBanner(text = message, onDismiss = actions.onDismissMessage)
                }
            }

            if (state.isLoading) {
                item(key = "loading") { LokeLoadingState(message = "Reading your repertoires…") }
                return@LazyColumn
            }

            if (state.rows.isEmpty()) {
                item(key = "empty") {
                    LokeEmptyState(
                        title = "No repertoires yet",
                        message = "A repertoire is where your lines live. Make one for White and one " +
                            "for Black, then save openings from the explorer or enter your own lines.",
                        action = {
                            LokePrimaryButton(
                                text = "New repertoire",
                                onClick = actions.onCreateRepertoire,
                                leadingIcon = Icons.Filled.Add,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                    )
                }
                return@LazyColumn
            }

            RepertoireColor.entries.forEach { color ->
                val rows = state.rows.filter { it.repertoire.color == color }
                if (rows.isEmpty()) return@forEach
                item(key = "label-${color.name}") {
                    LokeSectionLabel(
                        text = if (color == RepertoireColor.WHITE) "White" else "Black",
                        modifier = Modifier.padding(top = LokeSpacing.Sm),
                    )
                }
                rows.groupBy { it.repertoire.displayCategory }
                    .toSortedMap()
                    .forEach { (category, grouped) ->
                        item(key = "category-${color.name}-$category") {
                            Text(
                                text = category,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = LokeSpacing.Xs),
                            )
                        }
                        grouped.forEach { row ->
                            item(key = "repertoire-${row.repertoire.id}") {
                                RepertoireCard(
                                    row = row,
                                    onOpen = { actions.onOpenRepertoire(row.repertoire.id) },
                                    onSetDefault = { actions.onSetDefault(row.repertoire.id) },
                                )
                            }
                        }
                    }
            }

            item(key = "new") {
                LokePrimaryButton(
                    text = "New repertoire",
                    onClick = actions.onCreateRepertoire,
                    leadingIcon = Icons.Filled.Add,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LokeSpacing.Sm),
                )
            }
        }
    }
}

@Composable
private fun RepertoireCard(
    row: RepertoireRow,
    onOpen: () -> Unit,
    onSetDefault: () -> Unit,
) {
    val tints = LocalLokeTints.current
    val repertoire = row.repertoire
    LokeClickableCard(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        containerColor = if (repertoire.isDefault) tints.washLilac else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
                ) {
                    Text(
                        text = repertoire.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (repertoire.isDefault) {
                        LokeBadge(
                            text = "Default",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
                val description = repertoire.description
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }
            if (!repertoire.isDefault) {
                LokeClickableCard(
                    onClick = onSetDefault,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "Make default",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(16.dp),
                        )
                        Text(
                            text = "Default",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        ProgressBlock(
            progress = row.progress,
            modifier = Modifier.padding(top = LokeSpacing.Sm),
        )
    }
}
