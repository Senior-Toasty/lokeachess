package com.lokeachess.app.ui.screens.repertoire

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.ui.components.ChessBoard
import com.lokeachess.app.ui.components.LokeMessageBanner
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.app.ui.components.uciSquares
import com.lokeachess.core.chess.repertoire.RepertoireEntryKind
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeSurfaceCard
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType

/**
 * One saved line on the board: walk it forward and back, mark how well it is known, and keep the
 * notes and labels that go with it. The board is the same [ChessBoard] the rest of the app uses,
 * and every move shown comes from the core's replay.
 */
@Composable
internal fun RepertoireReviewScreen(
    review: RepertoireReviewUi,
    onDismissMessage: () -> Unit,
    message: String?,
    actions: RepertoireActions,
    modifier: Modifier = Modifier,
) {
    val entry = review.entry
    val preferences = LocalAppPreferences.current
    ScreenSurface(modifier = modifier) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = LokeSpacing.PageMargin,
                    end = LokeSpacing.PageMargin,
                    top = LokeSpacing.Lg,
                    bottom = LokeSpacing.BottomBarClearance,
                ),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            RepertoireHeader(
                title = entry.name,
                subtitle = listOfNotNull(
                    entry.eco,
                    if (entry.kind == RepertoireEntryKind.CUSTOM) "own line" else "from the book",
                    "${entry.moveCount} ${if (entry.moveCount == 1) "move" else "moves"}",
                ).joinToString(" · "),
                backDescription = "Back to the repertoire",
                onBack = actions.onNavigateBack,
                trailing = {
                    LokeIconButton(
                        icon = if (entry.isFavourite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = if (entry.isFavourite) "Remove from favourites" else "Add to favourites",
                        onClick = { actions.onToggleFavourite(entry.id) },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = if (entry.isFavourite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
            )

            message?.let { LokeMessageBanner(text = it, onDismiss = onDismissMessage) }

            val position = review.position
            if (position == null) {
                LokeLoadingState(message = "Setting up the board…")
            } else {
                ChessBoard(
                    pieces = position.pieces,
                    onSquareClick = actions.onReviewSquareClick,
                    flipped = review.flipped,
                    selectedSquare = review.selectedSquare,
                    legalDestinations = review.legalDestinations,
                    lastMoveSquares = review.lineUci.lastOrNull()?.let(::uciSquares).orEmpty(),
                    showCoordinates = preferences.showCoordinates,
                    highlightLegalMoves = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
                LokeIconButton(
                    icon = Icons.Filled.ChevronLeft,
                    contentDescription = "Back one move",
                    onClick = actions.onReviewBack,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    enabled = review.canGoBack,
                    size = 48,
                )
                LokeIconButton(
                    icon = Icons.Filled.ChevronRight,
                    contentDescription = "Forward one move",
                    onClick = actions.onReviewForward,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    enabled = review.lineUci.size < entry.moveCount,
                    size = 48,
                )
                LokeIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "Back to the start",
                    onClick = actions.onReviewReset,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    enabled = review.canGoBack,
                    size = 48,
                )
                LokeIconButton(
                    icon = Icons.Filled.SwapVert,
                    contentDescription = "Flip the board",
                    onClick = actions.onReviewFlip,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    size = 48,
                )
                LokeBadge(
                    text = "${review.lineUci.size}/${entry.moveCount}",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            review.error?.let {
                Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            LokeSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                LokeSectionLabel(text = "The line")
                Text(
                    text = review.lineSan.ifBlank { "The starting position." },
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = LokeSpacing.Xs),
                )
                if (review.lineSan.isNotBlank() && review.lineUci.size < entry.moveCount) {
                    Text(
                        text = "Tap forward to play the rest of the line.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = LokeSpacing.Xs),
                    )
                }
            }

            LokeSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                LokeSectionLabel(text = "How well do you know it?")
                StudyStateChips(
                    selected = entry.studyState,
                    onSelect = { state -> actions.onSetStudyState(entry.id, state) },
                    modifier = Modifier.padding(top = LokeSpacing.Sm),
                )
                Text(
                    text = studyHistoryText(entry.studiedCount, entry.lastStudiedAtEpochMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = LokeSpacing.Sm),
                )
            }

            LokeSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                LokeSectionLabel(text = "Your notes")
                OutlinedTextField(
                    value = review.notesDraft,
                    onValueChange = actions.onReviewNotes,
                    label = { Text("Ideas, traps, reminders") },
                    minLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LokeSpacing.Sm),
                )
                OutlinedTextField(
                    value = review.labelsDraft,
                    onValueChange = actions.onReviewLabels,
                    label = { Text("Labels, separated by commas") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LokeSpacing.Sm),
                )
                LokePrimaryButton(
                    text = "Save notes and labels",
                    onClick = actions.onSaveReview,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LokeSpacing.Md),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
                LokeTonalButton(
                    text = "Move",
                    onClick = { actions.onOpenMoveEntry(entry.id) },
                    leadingIcon = Icons.Filled.DriveFileMove,
                    modifier = Modifier.weight(1f),
                )
                LokeTonalButton(
                    text = "Remove",
                    onClick = { actions.onOpenDeleteEntry(entry.id) },
                    leadingIcon = Icons.Filled.Delete,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
