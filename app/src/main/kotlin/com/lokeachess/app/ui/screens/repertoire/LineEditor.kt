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
import androidx.compose.material.icons.filled.Refresh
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
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.app.ui.components.uciSquares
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
 * The custom line editor. Moves are entered on the board and checked by the core, so an illegal
 * line cannot be saved; the start position can be the standard one or a FEN the core accepts.
 */
@Composable
internal fun LineEditorScreen(
    editor: LineEditorUi,
    actions: RepertoireActions,
    modifier: Modifier = Modifier,
) {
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
                title = "New line",
                subtitle = if (editor.startFen == null) "From the starting position" else "From your position",
                backDescription = "Back without saving",
                onBack = actions.onNavigateBack,
            )

            val position = editor.position
            if (position == null) {
                LokeLoadingState(message = "Setting up the board…")
            } else {
                ChessBoard(
                    pieces = position.pieces,
                    onSquareClick = actions.onEditorSquareClick,
                    flipped = editor.flipped,
                    selectedSquare = editor.selectedSquare,
                    legalDestinations = editor.legalDestinations,
                    lastMoveSquares = editor.lineUci.lastOrNull()?.let(::uciSquares).orEmpty(),
                    showCoordinates = preferences.showCoordinates,
                    highlightLegalMoves = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
                LokeIconButton(
                    icon = Icons.Filled.ChevronLeft,
                    contentDescription = "Undo the last move",
                    onClick = actions.onEditorBack,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    enabled = editor.canGoBack,
                    size = 48,
                )
                LokeIconButton(
                    icon = Icons.Filled.ChevronRight,
                    contentDescription = "Redo the last move",
                    onClick = actions.onEditorRedo,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    enabled = editor.canGoForward,
                    size = 48,
                )
                LokeIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "Clear the line",
                    onClick = actions.onEditorReset,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    enabled = editor.canGoBack,
                    size = 48,
                )
                LokeIconButton(
                    icon = Icons.Filled.SwapVert,
                    contentDescription = "Flip the board",
                    onClick = actions.onEditorFlip,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    size = 48,
                )
                LokeBadge(
                    text = "${editor.lineUci.size} ${if (editor.lineUci.size == 1) "move" else "moves"}",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            LokeSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                LokeSectionLabel(text = "The line so far")
                Text(
                    text = editor.lineSan.ifBlank { "Tap a piece, then a square." },
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = LokeSpacing.Xs),
                )
            }

            LokeSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                LokeSectionLabel(text = "Start position")
                OutlinedTextField(
                    value = editor.fenInput,
                    onValueChange = actions.onEditorFen,
                    label = { Text("FEN, or empty for the start") },
                    minLines = 2,
                    isError = editor.fenError != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LokeSpacing.Sm),
                )
                editor.fenError?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                LokeTonalButton(
                    text = if (editor.fenInput.isBlank()) "Use the start" else "Use this position",
                    onClick = actions.onApplyFen,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LokeSpacing.Sm),
                )
            }

            LokeSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                LokeSectionLabel(text = "Save it")
                OutlinedTextField(
                    value = editor.name,
                    onValueChange = actions.onEditorName,
                    label = { Text("Line name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LokeSpacing.Sm),
                )
                OutlinedTextField(
                    value = editor.notes,
                    onValueChange = actions.onEditorNotes,
                    label = { Text("Notes") },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LokeSpacing.Sm),
                )
                OutlinedTextField(
                    value = editor.labels,
                    onValueChange = actions.onEditorLabels,
                    label = { Text("Labels, separated by commas") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LokeSpacing.Sm),
                )
                editor.error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = LokeSpacing.Sm),
                    )
                }
                LokePrimaryButton(
                    text = "Save line",
                    onClick = actions.onSaveLine,
                    enabled = editor.name.isNotBlank() && editor.lineUci.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LokeSpacing.Md),
                )
            }
        }
    }
}
