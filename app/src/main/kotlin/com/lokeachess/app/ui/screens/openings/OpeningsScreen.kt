package com.lokeachess.app.ui.screens.openings

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.app.ui.components.uciSquares
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeControlDefaults
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints

@Composable
fun OpeningsScreen(
    state: OpeningsUiState,
    onBack: () -> Unit,
    onSelectContinuation: (OpeningContinuation) -> Unit,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onReset: () -> Unit,
    onFlip: () -> Unit,
    onPreviewMove: (String?) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preferences = LocalAppPreferences.current
    val tints = LocalLokeTints.current
    val position = state.position
    val previewUci = state.previewUci?.takeIf { it.length >= 4 }
    val previewArrow = previewUci?.let {
        BoardArrow(
            from = it.take(2),
            to = it.substring(2, 4),
            color = LichessShapeColors.Green,
        )
    }

    ScreenSurface(modifier = modifier) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LokeSpacing.PageMargin)
                .padding(top = LokeSpacing.Lg, bottom = LokeSpacing.BottomBarClearance)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LokeIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    size = 56,
                )
                Text(
                    text = "Openings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                LokeBadge(
                    text = "${state.lineUci.size} plies",
                    containerColor = tints.washMint,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (state.isLoading) {
                LokeLoadingState(message = "Reading the bundled opening book…")
                return@Column
            }
            if (position == null) {
                Text(
                    text = state.errorMessage ?: "This line could not be replayed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                LokeTonalButton(
                    text = "Try again",
                    onClick = onRetry,
                    leadingIcon = Icons.Filled.Refresh,
                )
                return@Column
            }

            ChessBoard(
                pieces = position.pieces,
                onSquareClick = {},
                enabled = false,
                flipped = state.flipped,
                lastMoveSquares = state.lineUci.lastOrNull()?.let(::uciSquares).orEmpty(),
                showCoordinates = preferences.showCoordinates,
                highlightLegalMoves = false,
                arrows = listOfNotNull(previewArrow),
                modifier = Modifier.fillMaxWidth(),
            )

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
                            text = state.openingName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        state.openingEco?.let {
                            Text(
                                text = it,
                                style = LokeType.MonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = state.lineSan.ifBlank { "Choose a first move below." },
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.localOpening?.let { opening ->
                        Text(
                            text = "Bundled book · ${opening.uciMoves.size} moves",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LokeIconButton(
                    icon = Icons.Filled.SwapVert,
                    contentDescription = "Flip board",
                    onClick = onFlip,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    size = 56,
                )
                LokeTonalButton(
                    text = "Back",
                    onClick = onStepBack,
                    enabled = state.canGoBack,
                    modifier = Modifier.weight(1f),
                    leadingIcon = Icons.Filled.ChevronLeft,
                )
                LokeTonalButton(
                    text = "Next",
                    onClick = onStepForward,
                    enabled = state.canGoForward,
                    modifier = Modifier.weight(1f),
                    leadingIcon = Icons.Filled.ChevronRight,
                )
                LokeIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "Reset line",
                    onClick = onReset,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    size = 56,
                    enabled = state.lineUci.isNotEmpty(),
                )
            }

            LokeSectionLabel(text = "Next moves")
            if (state.continuations.isEmpty()) {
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
            } else {
                state.continuations.forEach { continuation ->
                    ContinuationRow(
                        continuation = continuation,
                        onClick = { onSelectContinuation(continuation) },
                        onPreview = onPreviewMove,
                    )
                }
            }

            state.errorMessage?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                LokeTonalButton(
                    text = "Try again",
                    onClick = onRetry,
                    leadingIcon = Icons.Filled.Refresh,
                )
            }
        }
    }
}

@Composable
private fun ContinuationRow(
    continuation: OpeningContinuation,
    onClick: () -> Unit,
    onPreview: (String?) -> Unit,
) {
    Surface(
        onClick = onClick,
        border = LokeControlDefaults.border(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
    ) {
        Row(
            modifier = Modifier.padding(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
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
                contentDescription = "Play ${continuation.san}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
