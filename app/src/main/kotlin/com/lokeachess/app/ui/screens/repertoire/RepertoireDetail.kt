package com.lokeachess.app.ui.screens.repertoire

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.app.ui.components.LokeMessageBanner
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.core.chess.repertoire.RepertoireColor
import com.lokeachess.core.chess.repertoire.StudyState
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeEmptyState
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokePillChip
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeSurfaceCard
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType

/**
 * One repertoire: its preparation counts, the filters, and its lines arranged as the tree they
 * form. Everything the player can do to a line starts here.
 */
@Composable
internal fun RepertoireDetailScreen(
    detail: RepertoireDetailUi,
    message: String?,
    onDismissMessage: () -> Unit,
    actions: RepertoireActions,
    modifier: Modifier = Modifier,
) {
    val repertoire = detail.repertoire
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
                    title = repertoire.name,
                    subtitle = listOfNotNull(
                        if (repertoire.color == RepertoireColor.WHITE) "White repertoire" else "Black repertoire",
                        repertoire.category?.takeIf { it.isNotBlank() },
                        if (repertoire.isDefault) "Default" else null,
                    ).joinToString(" · "),
                    backDescription = "Back to repertoires",
                    onBack = actions.onNavigateBack,
                    trailing = {
                        Row {
                            LokeIconButton(
                                icon = if (repertoire.isDefault) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = "Make this the default repertoire",
                                onClick = { actions.onSetDefault(repertoire.id) },
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                contentColor = if (repertoire.isDefault) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    },
                )
            }

            message?.let {
                item(key = "message") {
                    LokeMessageBanner(text = it, onDismiss = onDismissMessage)
                }
            }

            item(key = "progress") {
                LokeSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Preparation",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        detail.progress.lastStudiedAtEpochMs?.let { last ->
                            LokeBadge(
                                text = "Last studied ${shortDate(last)}",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    ProgressBlock(
                        progress = detail.progress,
                        modifier = Modifier.padding(top = LokeSpacing.Sm),
                    )
                    Row(
                        modifier = Modifier.padding(top = LokeSpacing.Sm),
                        horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Xs),
                    ) {
                        StudyState.entries.forEach { state ->
                            val count = detail.progress.byState[state] ?: 0
                            Text(
                                text = "${studyLabel(state)} $count",
                                style = LokeType.MonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item(key = "actions") {
                Row(horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
                    LokeTonalButton(
                        text = "Add line",
                        onClick = actions.onOpenEditor,
                        leadingIcon = Icons.Filled.Add,
                        modifier = Modifier.weight(1f),
                    )
                    LokeTonalButton(
                        text = "Compare",
                        onClick = actions.onOpenCompare,
                        leadingIcon = Icons.Filled.CompareArrows,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.padding(top = LokeSpacing.Sm),
                    horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
                ) {
                    LokeTonalButton(
                        text = "Rename",
                        onClick = actions.onEditRepertoire,
                        leadingIcon = Icons.Filled.Edit,
                        compact = true,
                    )
                    LokeTonalButton(
                        text = "Delete",
                        onClick = actions.onDeleteRepertoire,
                        leadingIcon = Icons.Filled.Delete,
                        compact = true,
                    )
                }
            }

            item(key = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
                    LokeSectionLabel(text = "Lines")
                    OutlinedTextField(
                        value = detail.filter.query,
                        onValueChange = actions.onFilterQuery,
                        label = { Text("Find in this repertoire") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
                        LokePillChip(
                            text = "Favourites",
                            selected = detail.filter.favouritesOnly,
                            onClick = actions.onToggleFavourites,
                            icon = Icons.Filled.Star,
                        )
                        detail.filter.label?.let { label ->
                            LokePillChip(
                                text = label,
                                selected = true,
                                onClick = { actions.onSelectLabel(label) },
                            )
                        }
                    }
                    StudyStateChips(
                        selected = detail.filter.state,
                        onSelect = actions.onSelectState,
                    )
                    if (detail.labels.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
                            detail.labels.forEach { label ->
                                LokePillChip(
                                    text = label,
                                    selected = detail.filter.label == label,
                                    onClick = { actions.onSelectLabel(label) },
                                )
                            }
                        }
                    }
                }
            }

            if (detail.isEmpty) {
                item(key = "empty") {
                    LokeEmptyState(
                        title = "No lines in this repertoire",
                        message = "Save openings and variations from the explorer, or enter a line " +
                            "yourself on the board.",
                        action = {
                            LokeTonalButton(
                                text = "Enter a line",
                                onClick = actions.onOpenEditor,
                                leadingIcon = Icons.Filled.Add,
                            )
                        },
                    )
                }
            } else if (detail.filterMatchedNothing) {
                item(key = "no-match") {
                    LokeEmptyState(
                        title = "Nothing matches the filter",
                        message = "Clear the search or pick another label or state.",
                    )
                }
            } else {
                items(detail.lines.size, key = { index -> "line-${detail.lines[index].entry.id}" }) { index ->
                    val row = detail.lines[index]
                    RepertoireLineRow(
                        row = row,
                        onClick = { actions.onOpenReview(row.entry.id) },
                        onToggleFavourite = { actions.onToggleFavourite(row.entry.id) },
                        onMove = { actions.onOpenMoveEntry(row.entry.id) },
                        onDelete = { actions.onOpenDeleteEntry(row.entry.id) },
                    )
                }
            }
        }
    }
}

/** "17 Dec" style date for the last study session. */
internal fun shortDate(epochMs: Long): String {
    val format = java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault())
    return format.format(java.util.Date(epochMs))
}
