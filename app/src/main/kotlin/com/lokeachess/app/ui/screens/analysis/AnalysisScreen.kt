package com.lokeachess.app.ui.screens.analysis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.automirrored.filled.LastPage
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.ui.components.ChessBoard
import com.lokeachess.app.ui.components.EvaluationBar
import com.lokeachess.app.ui.components.MoveList
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.core.designsystem.components.LokeEmptyState
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.designsystem.theme.PillShape
import kotlinx.coroutines.delay

@Composable
fun AnalysisScreen(
    state: AnalysisUiState,
    onViewPly: (Int) -> Unit,
    onRefresh: () -> Unit,
    onOpenPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preferences = LocalAppPreferences.current
    val tints = LocalLokeTints.current
    var isPlaying by remember { mutableStateOf(false) }
    val lastPly = state.moveCount

    LaunchedEffect(isPlaying, state.viewingPly, lastPly) {
        if (isPlaying) {
            delay(700)
            if (state.viewingPly < lastPly) {
                onViewPly(state.viewingPly + 1)
            } else {
                isPlaying = false
            }
        }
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Game analysis",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = state.openingName
                            ?: "Move ${state.viewingPly} of $lastPly",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(shape = PillShape, color = tints.washMint) {
                    Text(
                        text = state.evaluationText,
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            if (state.isLoading) {
                LokeLoadingState(message = "Loading your game…")
                return@Column
            }

            val game = state.game
            val position = state.position
            if (game == null || position == null) {
                LokeEmptyState(
                    title = "Nothing to analyse yet",
                    message = state.errorMessage ?: "Play a game first, then come back for a full review.",
                    action = {
                        LokePrimaryButton(
                            text = "Play a game",
                            onClick = onOpenPlay,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    },
                )
                return@Column
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val boardSize = (maxWidth - 44.dp).coerceAtLeast(120.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EvaluationBar(
                        whiteFraction = state.whiteFraction,
                        label = state.evaluationText,
                        modifier = Modifier.height(boardSize),
                    )
                    ChessBoard(
                        pieces = position.pieces,
                        onSquareClick = {},
                        enabled = false,
                        flipped = false,
                        lastMoveSquares = state.lastMoveSquares,
                        showCoordinates = preferences.showCoordinates,
                        highlightLegalMoves = false,
                        pieceStyle = preferences.pieceStyle,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = tints.washLilac,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = LokeSpacing.Md, vertical = LokeSpacing.Sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(shape = PillShape, color = MaterialTheme.colorScheme.primary) {
                        Text(
                            text = state.evaluationText,
                            style = LokeType.MonoSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Text(
                        text = state.engineMessage
                            ?: state.principalVariation.ifBlank {
                                if (state.isAnalyzing) "Evaluating…" else "No engine line"
                            },
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = state.depth?.let { "Depth $it" } ?: if (state.isAnalyzing) "…" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(LokeSpacing.Md)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LokeSectionLabel(text = "Move list")
                        Text(
                            text = "${state.sanMoves.size} half-moves",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        MoveList(
                            moves = state.sanMoves,
                            currentPly = state.viewingPly,
                            onPlySelected = onViewPly,
                        )
                    }
                }
            }

            PlaybackControls(
                isPlaying = isPlaying,
                canStepBack = state.viewingPly > 0,
                canStepForward = state.viewingPly < lastPly,
                onFirst = {
                    isPlaying = false
                    onViewPly(0)
                },
                onPrevious = {
                    isPlaying = false
                    onViewPly((state.viewingPly - 1).coerceAtLeast(0))
                },
                onTogglePlay = {
                    if (!isPlaying && state.viewingPly >= lastPly) onViewPly(0)
                    isPlaying = !isPlaying
                },
                onNext = {
                    isPlaying = false
                    onViewPly((state.viewingPly + 1).coerceAtMost(lastPly))
                },
                onLast = {
                    isPlaying = false
                    onViewPly(lastPly)
                },
            )

            if (state.errorMessage != null) {
                Text(
                    text = state.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            LokePrimaryButton(
                text = "Reload game",
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PlaybackControls(
    isPlaying: Boolean,
    canStepBack: Boolean,
    canStepForward: Boolean,
    onFirst: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onLast: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PlaybackButton(
            icon = Icons.Filled.FirstPage,
            description = "First move",
            onClick = onFirst,
            enabled = canStepBack,
            modifier = Modifier.weight(1f),
        )
        PlaybackButton(
            icon = Icons.Filled.ChevronLeft,
            description = "Previous move",
            onClick = onPrevious,
            enabled = canStepBack,
            modifier = Modifier.weight(1f),
        )
        Surface(
            onClick = onTogglePlay,
            shape = PillShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .weight(1f)
                .height(44.dp),
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) "Pause playback" else "Play moves",
                modifier = Modifier
                    .padding(10.dp)
                    .size(20.dp),
            )
        }
        PlaybackButton(
            icon = Icons.Filled.ChevronRight,
            description = "Next move",
            onClick = onNext,
            enabled = canStepForward,
            modifier = Modifier.weight(1f),
        )
        PlaybackButton(
            icon = Icons.AutoMirrored.Filled.LastPage,
            description = "Last move",
            onClick = onLast,
            enabled = canStepForward,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PlaybackButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (enabled) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        },
        modifier = modifier.height(44.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier
                .padding(10.dp)
                .size(20.dp),
        )
    }
}
