package com.lokeachess.app.ui.screens.openings

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.ui.components.BoardArrow
import com.lokeachess.app.ui.components.ChessBoard
import com.lokeachess.app.ui.components.LichessShapeColors
import com.lokeachess.app.ui.components.uciSquares
import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.designsystem.components.LokeClickableSurface
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.rust.ChessPositionSnapshot

/**
 * The position side of the explorer: the board, the moves the book plays from it, and the
 * openings that reach exactly this position. Matches come from the catalogue's position index
 * and are replayed through the rules engine before they are shown.
 */
internal fun LazyListScope.positionSection(
    state: OpeningsUiState,
    onSquareClick: (String) -> Unit,
    onSelectContinuation: (OpeningContinuation) -> Unit,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onReset: () -> Unit,
    onFlip: () -> Unit,
    onPreviewMove: (String?) -> Unit,
    onOpenOpening: (OpeningSummary) -> Unit,
) {
    item(key = "board") {
        Column(verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md)) {
            PositionBoard(
                position = state.position,
                lineUci = state.lineUci,
                flipped = state.flipped,
                selectedSquare = state.selectedSquare,
                legalDestinations = state.legalDestinations,
                previewUci = state.previewUci,
                onSquareClick = onSquareClick,
            )
            LineCard(
                openingName = state.lineOpeningName,
                eco = state.lineEco,
                lineSan = state.lineSan,
                moveCount = state.lineUci.size,
            )
            LineControls(
                canGoBack = state.canGoBack,
                canGoForward = state.canGoForward,
                canReset = state.lineUci.isNotEmpty(),
                onStepBack = onStepBack,
                onStepForward = onStepForward,
                onReset = onReset,
                onFlip = onFlip,
            )
            state.lineError?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    item(key = "matches-label") {
        LokeSectionLabel(text = "Openings for this position")
    }

    when {
        state.matchesLoading -> item(key = "matches-loading") {
            LokeLoadingState(message = "Checking the book for this position…")
        }

        state.matches.isEmpty() -> item(key = "matches-empty") {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (state.lineUci.isEmpty()) {
                        "Play a move to see which openings reach the position."
                    } else {
                        "No stored opening reaches this exact position. The book names the line " +
                            "above when it knows it, and continues from the moves below."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(LokeSpacing.Lg),
                )
            }
        }

        else -> {
            if (state.matches.size > 1) {
                item(key = "matches-count") {
                    Text(
                        text = "${state.matches.size} openings reach this position in different " +
                            "move orders.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.matches, key = { "match-${it.opening.id}" }) { match ->
                OpeningRow(
                    title = match.opening.name,
                    subtitle = match.note,
                    eco = match.opening.eco,
                    onClick = { onOpenOpening(match.opening) },
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
    }

    item(key = "continuations-label") {
        LokeSectionLabel(text = "Next moves in the book")
    }

    if (state.continuations.isEmpty()) {
        item(key = "continuations-empty") {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "No continuation is stored for this position in the bundled opening book.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(LokeSpacing.Lg),
                )
            }
        }
    } else {
        items(state.continuations, key = { "continuation-${it.uci}" }) { continuation ->
            ContinuationRow(
                continuation = continuation,
                onClick = { onSelectContinuation(continuation) },
                onPreview = onPreviewMove,
            )
        }
    }
}

@Composable
private fun PositionBoard(
    position: ChessPositionSnapshot?,
    lineUci: List<String>,
    flipped: Boolean,
    selectedSquare: String?,
    legalDestinations: Set<String>,
    previewUci: String?,
    onSquareClick: (String) -> Unit,
) {
    val preferences = LocalAppPreferences.current
    if (position == null) {
        LokeLoadingState(message = "Setting up the board…")
        return
    }
    val previewArrow = previewUci
        ?.takeIf { it.length >= 4 }
        ?.let {
            BoardArrow(
                from = it.take(2),
                to = it.substring(2, 4),
                color = LichessShapeColors.Green,
            )
        }
    ChessBoard(
        pieces = position.pieces,
        onSquareClick = onSquareClick,
        enabled = true,
        flipped = flipped,
        selectedSquare = selectedSquare,
        legalDestinations = legalDestinations,
        lastMoveSquares = lineUci.lastOrNull()?.let(::uciSquares).orEmpty(),
        showCoordinates = preferences.showCoordinates,
        highlightLegalMoves = true,
        arrows = listOfNotNull(previewArrow),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun LineCard(
    openingName: String?,
    eco: String?,
    lineSan: String,
    moveCount: Int,
) {
    val tints = LocalLokeTints.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = tints.washLilac,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = openingName ?: "Not in the book",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (eco != null) {
                    Text(
                        text = eco,
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = lineSan.ifBlank { "Starting position. Play a move on the board." },
                style = LokeType.MonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (moveCount > 0) {
                Text(
                    text = "$moveCount ${if (moveCount == 1) "ply" else "plies"} from the start",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun LineControls(
    canGoBack: Boolean,
    canGoForward: Boolean,
    canReset: Boolean,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onReset: () -> Unit,
    onFlip: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
    ) {
        LokeIconButton(
            icon = Icons.Filled.SwapVert,
            contentDescription = "Flip board",
            onClick = onFlip,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        )
        LokeTonalButton(
            text = "Back",
            onClick = onStepBack,
            enabled = canGoBack,
            modifier = Modifier.weight(1f),
            leadingIcon = Icons.Filled.ChevronLeft,
        )
        LokeTonalButton(
            text = "Next",
            onClick = onStepForward,
            enabled = canGoForward,
            modifier = Modifier.weight(1f),
            leadingIcon = Icons.Filled.ChevronRight,
        )
        LokeIconButton(
            icon = Icons.Filled.Refresh,
            contentDescription = "Reset line",
            onClick = onReset,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            enabled = canReset,
        )
    }
}

@Composable
private fun ContinuationRow(
    continuation: OpeningContinuation,
    onClick: () -> Unit,
    onPreview: (String?) -> Unit,
) {
    LokeClickableSurface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .pointerInput(continuation.uci) {
                detectTapGestures(
                    onPress = {
                        onPreview(continuation.uci)
                        tryAwaitRelease()
                        onPreview(null)
                    },
                )
            },
        contentPadding = PaddingValues(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Md),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = continuation.san,
                style = LokeType.MonoMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = continuation.openingName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = continuation.eco,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
