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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.automirrored.filled.LastPage
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.lokeachess.app.ui.components.BoardArrow
import com.lokeachess.app.ui.components.BoardCircle
import com.lokeachess.app.ui.components.LichessShapeColors
import com.lokeachess.app.ui.components.ChessBoard
import com.lokeachess.app.ui.components.ClassificationBadge
import com.lokeachess.app.ui.components.EvaluationBar
import com.lokeachess.app.ui.components.MoveList
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.app.ui.components.classificationLabel
import com.lokeachess.core.chess.analysis.MoveClassification
import com.lokeachess.core.designsystem.components.LokeEmptyState
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.designsystem.theme.PillShape
import com.lokeachess.core.rust.ChessSide
import kotlinx.coroutines.delay

@Composable
fun AnalysisScreen(
    state: AnalysisUiState,
    onViewPly: (Int) -> Unit,
    onRefresh: () -> Unit,
    onOpenPlay: () -> Unit,
    onStartReview: () -> Unit,
    onAnalyzePosition: () -> Unit,
    onCancelReview: () -> Unit,
    onToggleEvaluation: () -> Unit,
    onToggleFlip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preferences = LocalAppPreferences.current
    val tints = LocalLokeTints.current
    var isPlaying by remember { mutableStateOf(false) }
    var drawMode by remember { mutableStateOf(false) }
    var userArrows by remember { mutableStateOf<List<BoardArrow>>(emptyList()) }
    var userCircles by remember { mutableStateOf<List<BoardCircle>>(emptyList()) }
    val lastPly = state.moveCount

    LaunchedEffect(state.viewingPly) {
        userArrows = emptyList()
        userCircles = emptyList()
    }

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
                if (state.showEvaluation) {
                    Surface(shape = PillShape, color = tints.washMint) {
                        Text(
                            text = state.evaluationText,
                            style = LokeType.MonoSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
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

            val currentAnalysis = state.analysisAtPly(state.viewingPly)
            val badgeSquare = currentAnalysis?.move?.uci
                ?.takeIf { it.length >= 4 && it[1] != '@' }
                ?.substring(2, 4)
            val badges = if (badgeSquare != null && currentAnalysis.classification != null) {
                mapOf(badgeSquare to currentAnalysis.classification)
            } else {
                emptyMap()
            }
            val engineArrows = if (state.showEvaluation) state.arrows else emptyList()
            val allArrows = engineArrows + userArrows

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val showBar = state.showEvaluation
                val boardSize = (maxWidth - if (showBar) 44.dp else 0.dp).coerceAtLeast(120.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showBar) {
                        EvaluationBar(
                            whiteFraction = state.whiteFraction,
                            label = state.evaluationText,
                            modifier = Modifier.height(boardSize),
                        )
                    }
                    ChessBoard(
                        pieces = position.pieces,
                        onSquareClick = {},
                        enabled = false,
                        flipped = state.flipped,
                        lastMoveSquares = state.lastMoveSquares,
                        showCoordinates = preferences.showCoordinates,
                        highlightLegalMoves = false,
                        classificationBadges = badges,
                        arrows = allArrows,
                        circles = userCircles,
                        explosionSquares = if (game.variant == com.lokeachess.core.rust.ChessVariant.ATOMIC) {
                            com.lokeachess.app.ui.components.BoardGeometry.atomicExplosionSquares(
                                state.analysisAtPly(state.viewingPly)?.move?.uci,
                            )
                        } else {
                            emptySet()
                        },
                        drawMode = drawMode,
                        onDrawArrow = { from, to ->
                            userArrows = userArrows + BoardArrow(
                                from = from,
                                to = to,
                                color = LichessShapeColors.next(userArrows.size + userCircles.size),
                            )
                        },
                        onDrawCircle = { square ->
                            userCircles = userCircles + BoardCircle(
                                square = square,
                                color = LichessShapeColors.next(userArrows.size + userCircles.size),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnalysisToggle(
                    label = if (drawMode) "Drawing" else "Draw",
                    active = drawMode,
                    icon = Icons.Filled.Edit,
                    onClick = { drawMode = !drawMode },
                    modifier = Modifier.weight(1f),
                )
                AnalysisToggle(
                    label = "Clear",
                    active = false,
                    icon = Icons.Filled.Clear,
                    onClick = {
                        userArrows = emptyList()
                        userCircles = emptyList()
                    },
                    enabled = userArrows.isNotEmpty() || userCircles.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                )
                AnalysisToggle(
                    label = "Flip",
                    active = state.flipped,
                    icon = Icons.Filled.SwapVert,
                    onClick = onToggleFlip,
                    modifier = Modifier.weight(1f),
                )
                AnalysisToggle(
                    label = "Eval",
                    active = state.showEvaluation,
                    icon = if (state.showEvaluation) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    onClick = onToggleEvaluation,
                    modifier = Modifier.weight(1f),
                )
            }

            if (drawMode) {
                Text(
                    text = "Drag between squares to draw an arrow, tap a square to draw a circle. Annotations clear on the next move.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ReviewStatusCard(
                state = state,
                onStartReview = onStartReview,
                onAnalyzePosition = onAnalyzePosition,
                onCancelReview = onCancelReview,
            )

            if (state.analyses.isNotEmpty()) {
                ReviewSummaryCard(summary = state.reviewSummary)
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = if (state.isAnalyzing) onCancelReview else onAnalyzePosition) {
                        Text(
                            text = if (state.isAnalyzing) "Stop" else "Stockfish",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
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
                            classifications = state.classifications,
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
private fun ReviewStatusCard(
    state: AnalysisUiState,
    onStartReview: () -> Unit,
    onAnalyzePosition: () -> Unit,
    onCancelReview: () -> Unit,
) {
    val message = when {
        state.isReviewing -> "Analyzing position ${state.reviewCompleted} of ${state.reviewTotal}"
        state.reviewMessage != null -> state.reviewMessage
        state.analyses.isNotEmpty() -> "Review complete · ${state.reviewSummary.total} moves classified"
        else -> "Run the engine review to classify every move."
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (state.isReviewing) {
                    TextButton(
                        onClick = onCancelReview,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(text = "Cancel", modifier = Modifier.padding(start = 4.dp))
                    }
                } else {
                    TextButton(
                        onClick = onAnalyzePosition,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    ) {
                        Text(text = "Analyze position")
                    }
                    if (state.analyses.isEmpty()) {
                        TextButton(
                            onClick = onStartReview,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) {
                            Text(text = "Analyze game")
                        }
                    }
                }
            }
            if (state.isReviewing) {
                LinearProgressIndicator(
                    progress = { state.reviewProgress },
                    color = MaterialTheme.colorScheme.onSurface,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ReviewSummaryCard(summary: ReviewSummary) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LokeSectionLabel(text = "Review summary")
                Text(
                    text = "White / Black",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MoveClassification.entries.forEach { classification ->
                val white = summary.count(ChessSide.WHITE, classification)
                val black = summary.count(ChessSide.BLACK, classification)
                if (white == 0 && black == 0) return@forEach
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ClassificationBadge(classification = classification, size = 16.dp)
                    Text(
                        text = classificationLabel(classification),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "$white / $black",
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val average = listOfNotNull(
                summary.whiteAverageDrop?.let { "White ${"%.1f".format(it)} pp" },
                summary.blackAverageDrop?.let { "Black ${"%.1f".format(it)} pp" },
            ).joinToString(" · ")
            if (average.isNotBlank()) {
                Text(
                    text = "Average win-probability drop: $average",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AnalysisToggle(
    label: String,
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = PillShape,
        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.height(40.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(start = 4.dp),
                maxLines = 1,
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
