package com.lokeachess.app.ui.screens.repertoire

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.dp
import com.lokeachess.core.chess.repertoire.PreparationProgress
import com.lokeachess.core.chess.repertoire.RepertoireEntry
import com.lokeachess.core.chess.repertoire.RepertoireEntryKind
import com.lokeachess.core.chess.repertoire.StudyState
import com.lokeachess.core.designsystem.components.LokeClickableSurface
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokePillChip
import com.lokeachess.core.designsystem.components.LokeTag
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints

/** The screen title row: back arrow, title, optional subtitle and trailing content. */
@Composable
internal fun RepertoireHeader(
    title: String,
    subtitle: String?,
    backDescription: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
    ) {
        LokeIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = backDescription,
            onClick = onBack,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing?.invoke()
    }
}

/** The studied share as a bar plus the counts that produced it. */
@Composable
internal fun ProgressBlock(progress: PreparationProgress, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LokeSpacing.Xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
            LinearProgressIndicator(
                progress = { progress.studiedPercent / 100f },
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Text(
                text = "${progress.studiedPercent}%",
                style = LokeType.MonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = progressSummary(progress),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal fun progressSummary(progress: PreparationProgress): String {
    if (progress.totalEntries == 0) return "No lines saved yet"
    val parts = mutableListOf("${progress.totalEntries} lines")
    parts += "${progress.studiedEntries} studied"
    if (progress.confidentEntries > 0) parts += "${progress.confidentEntries} confident"
    if (progress.favouriteEntries > 0) parts += "${progress.favouriteEntries} favourite"
    return parts.joinToString(" · ")
}

/** The four study states as chips; [selected] highlights the current one. */
@Composable
internal fun StudyStateChips(
    selected: StudyState?,
    onSelect: (StudyState) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
    ) {
        StudyState.entries.forEach { state ->
            LokePillChip(
                text = studyLabel(state),
                selected = selected == state,
                onClick = { onSelect(state) },
            )
        }
    }
}

internal fun studyHistoryText(studiedCount: Int, lastStudiedAtEpochMs: Long?): String {
    val times = when (studiedCount) {
        0 -> "Not studied yet."
        1 -> "Studied once."
        else -> "Studied $studiedCount times."
    }
    val last = lastStudiedAtEpochMs?.let { " Last on ${shortDate(it)}." }.orEmpty()
    return times + last
}

internal fun studyLabel(state: StudyState): String = when (state) {
    StudyState.NOT_STUDIED -> "Not studied"
    StudyState.LEARNING -> "Learning"
    StudyState.PRACTICED -> "Practiced"
    StudyState.CONFIDENT -> "Confident"
}

/** One saved line in the detail list, indented by its depth in the tree. */
@Composable
internal fun RepertoireLineRow(
    row: RepertoireLineRow,
    onClick: () -> Unit,
    onToggleFavourite: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entry = row.entry
    LokeClickableSurface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = (row.depth * 16).dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = LokeSpacing.Lg,
            end = LokeSpacing.Sm,
            top = LokeSpacing.Md,
            bottom = LokeSpacing.Md,
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val eco = entry.eco
                    if (eco != null) {
                        Text(
                            text = eco,
                            style = LokeType.MonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = lineSubtitle(entry),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                LokeIconButton(
                    icon = if (entry.isFavourite) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = if (entry.isFavourite) "Remove from favourites" else "Add to favourites",
                    onClick = onToggleFavourite,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = if (entry.isFavourite) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    size = 40,
                )
                LokeIconButton(
                    icon = Icons.Filled.DriveFileMove,
                    contentDescription = "Move to another repertoire",
                    onClick = onMove,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 40,
                )
                LokeIconButton(
                    icon = Icons.Filled.Delete,
                    contentDescription = "Remove from repertoire",
                    onClick = onDelete,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.error,
                    size = 40,
                )
            }
        }
    }
}

/** "12 moves · Learning · custom line · 2 labels". */
internal fun lineSubtitle(entry: RepertoireEntry): String {
    val parts = mutableListOf("${entry.moveCount} ${if (entry.moveCount == 1) "move" else "moves"}")
    parts += studyLabel(entry.studyState)
    if (entry.kind == RepertoireEntryKind.CUSTOM) parts += "own line"
    if (entry.labels.isNotEmpty()) parts += entry.labels.joinToString(", ")
    return parts.joinToString(" · ")
}

/** A study state as a small coloured tag. */
@Composable
internal fun StudyStateTag(state: StudyState, modifier: Modifier = Modifier) {
    val tints = LocalLokeTints.current
    val color = when (state) {
        StudyState.NOT_STUDIED -> MaterialTheme.colorScheme.surfaceContainerHighest
        StudyState.LEARNING -> tints.washButter
        StudyState.PRACTICED -> tints.washMint
        StudyState.CONFIDENT -> tints.washLilac
    }
    LokeTag(
        text = studyLabel(state),
        containerColor = color,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

/** A tiny dot that marks a saved line's state where a full tag would not fit. */
@Composable
internal fun StateDot(state: StudyState) {
    val color = when (state) {
        StudyState.NOT_STUDIED -> MaterialTheme.colorScheme.outlineVariant
        StudyState.LEARNING -> MaterialTheme.colorScheme.tertiary
        StudyState.PRACTICED -> MaterialTheme.colorScheme.secondary
        StudyState.CONFIDENT -> MaterialTheme.colorScheme.primary
    }
    Box(
        modifier = Modifier
            .size(8.dp)
            .background(color, CircleShape),
    )
}
