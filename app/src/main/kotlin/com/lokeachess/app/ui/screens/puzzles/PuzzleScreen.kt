package com.lokeachess.app.ui.screens.puzzles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.ui.components.ChessBoard
import com.lokeachess.app.ui.components.PromotionDialog
import com.lokeachess.app.ui.components.ResultBanner
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeEmptyState
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokePillChip
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.designsystem.theme.PillShape

@Composable
fun PuzzleScreen(
    state: PuzzleUiState,
    onSquareClick: (String) -> Unit,
    onChoosePromotion: (com.lokeachess.core.rust.ChessPieceRole) -> Unit,
    onCancelPromotion: () -> Unit,
    onHint: () -> Unit,
    onNextPuzzle: () -> Unit,
    onDailyPuzzle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preferences = LocalAppPreferences.current
    val tints = LocalLokeTints.current
    val position = state.position

    ScreenSurface(modifier = modifier) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LokeSpacing.PageMargin)
                .padding(top = LokeSpacing.Lg, bottom = LokeSpacing.BottomBarClearance)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Lg),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Puzzles",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    LokeBadge(
                        text = "#${state.shortId}",
                        containerColor = tints.washBlush,
                        contentColor = MaterialTheme.colorScheme.secondary,
                    )
                }
                Surface(shape = PillShape, color = tints.washButter) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = "Puzzle streak",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = state.streak.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            if (state.isLoading) {
                LokeLoadingState(message = "Setting up today's puzzle…")
                return@Column
            }

            if (state.status == PuzzleStatus.UNAVAILABLE || position == null) {
                LokeEmptyState(
                    title = "Puzzle unavailable",
                    message = state.errorMessage ?: "The puzzle database could not be read.",
                    action = {
                        LokePrimaryButton(
                            text = "Try again",
                            onClick = onDailyPuzzle,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                )
                return@Column
            }

            ChessBoard(
                pieces = position.pieces,
                onSquareClick = onSquareClick,
                flipped = state.solverSide == com.lokeachess.core.rust.ChessSide.BLACK,
                selectedSquare = state.selectedSquare,
                legalDestinations = if (state.isInteractive) state.legalDestinations else emptySet(),
                lastMoveSquares = state.lastMoveSquares,
                hintSquare = state.hintSquare,
                showCoordinates = preferences.showCoordinates,
                highlightLegalMoves = preferences.highlightLegalMoves,
                enabled = state.isInteractive,
                pieceStyle = preferences.pieceStyle,
                modifier = Modifier.fillMaxWidth(),
            )

            Surface(
                shape = MaterialTheme.shapes.large,
                color = tints.washLilac,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = state.promptTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = state.hintSquare?.let { "Hint: try the piece on $it." } ?: state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LokePillChip(
                        text = "Hint",
                        selected = true,
                        onClick = onHint,
                    )
                }
            }

            if (state.status == PuzzleStatus.SOLVED) {
                ResultBanner(
                    title = "Solved!",
                    detail = "Streak ${state.streak} · ${state.solvedCount} puzzles solved.",
                )
                LokePrimaryButton(
                    text = "Next puzzle",
                    onClick = onNextPuzzle,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                PuzzleModeTile(
                    label = "Streak · ${state.streak}",
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.LocalFireDepartment,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    tint = tints.washMint,
                    onClick = onDailyPuzzle,
                    modifier = Modifier.weight(1f),
                )
                PuzzleModeTile(
                    label = "Next puzzle",
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    tint = tints.washButter,
                    onClick = onNextPuzzle,
                    modifier = Modifier.weight(1f),
                )
                PuzzleModeTile(
                    label = "Daily",
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Category,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    tint = MaterialTheme.colorScheme.surfaceContainerLow,
                    onClick = onDailyPuzzle,
                    modifier = Modifier.weight(1f),
                )
            }

            if (state.errorMessage != null) {
                Text(
                    text = state.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    val pending = state.pendingPromotion
    if (pending != null && position != null) {
        PromotionDialog(
            side = position.turn,
            pieceStyle = preferences.pieceStyle,
            onSelect = onChoosePromotion,
            onDismiss = onCancelPromotion,
        )
    }
}

@Composable
private fun PuzzleModeTile(
    label: String,
    icon: @Composable () -> Unit,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = tint,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = LokeSpacing.Md, horizontal = LokeSpacing.Sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) { icon() }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
