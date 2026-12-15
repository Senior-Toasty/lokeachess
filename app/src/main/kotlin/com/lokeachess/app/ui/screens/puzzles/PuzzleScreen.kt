package com.lokeachess.app.ui.screens.puzzles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.data.PuzzleAttempt
import com.lokeachess.app.ui.components.ChessBoard
import com.lokeachess.app.ui.components.PromotionDialog
import com.lokeachess.app.ui.components.ResultBanner
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.app.ui.components.formatPuzzleTheme
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeControlDefaults
import com.lokeachess.core.designsystem.components.LokeEmptyState
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokePillChip
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.designsystem.theme.PillShape
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PuzzleScreen(
    state: PuzzleUiState,
    onSquareClick: (String) -> Unit,
    onChoosePromotion: (ChessPieceRole) -> Unit,
    onCancelPromotion: () -> Unit,
    onHint: () -> Unit,
    onNextPuzzle: () -> Unit,
    onOpenThemes: () -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenHistory: () -> Unit,
    onStartDaily: () -> Unit,
    onStartHealthyMix: () -> Unit,
    onStartStreak: () -> Unit,
    onStartStorm: () -> Unit,
    onStartTheme: (String) -> Unit,
    onBackToMenu: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
            when (state.screenMode) {
                PuzzleScreenMode.MENU -> PuzzleMenu(
                    state = state,
                    onOpenThemes = onOpenThemes,
                    onOpenDashboard = onOpenDashboard,
                    onOpenHistory = onOpenHistory,
                    onStartDaily = onStartDaily,
                    onStartHealthyMix = onStartHealthyMix,
                    onStartStreak = onStartStreak,
                    onStartStorm = onStartStorm,
                    onRetry = onRetry,
                )

                PuzzleScreenMode.THEMES -> PuzzleThemes(
                    state = state,
                    onStartTheme = onStartTheme,
                    onBack = onBackToMenu,
                )

                PuzzleScreenMode.DASHBOARD -> PuzzleDashboard(state = state, onBack = onBackToMenu)

                PuzzleScreenMode.HISTORY -> PuzzleHistory(state = state, onBack = onBackToMenu)

                PuzzleScreenMode.SOLVER -> PuzzleSolver(
                    state = state,
                    onSquareClick = onSquareClick,
                    onCancelPromotion = onCancelPromotion,
                    onHint = onHint,
                    onNextPuzzle = onNextPuzzle,
                    onBack = onBackToMenu,
                )
            }
        }
    }

    val pending = state.pendingPromotion
    if (pending != null && state.position != null) {
        PromotionDialog(
            side = state.position.turn,
            onSelect = onChoosePromotion,
            onDismiss = onCancelPromotion,
        )
    }
}

@Composable
private fun PuzzleMenu(
    state: PuzzleUiState,
    onOpenThemes: () -> Unit,
    onOpenDashboard: () -> Unit,
    onOpenHistory: () -> Unit,
    onStartDaily: () -> Unit,
    onStartHealthyMix: () -> Unit,
    onStartStreak: () -> Unit,
    onStartStorm: () -> Unit,
    onRetry: () -> Unit,
) {
    val tints = LocalLokeTints.current
    PuzzleHeader(streak = state.streak)

    if (state.isLoading) {
        LokeLoadingState(message = "Loading puzzles…")
        return
    }
    if (state.errorMessage != null) {
        LokeEmptyState(
            title = "Puzzle database unavailable",
            message = state.errorMessage,
            action = {
                LokePrimaryButton(text = "Try again", onClick = onRetry, modifier = Modifier.padding(top = 8.dp))
            },
        )
        return
    }

    state.menuMessage?.let {
        ResultBanner(title = "Puzzle storm", detail = it)
    }

    LokeSectionLabel(text = "Chess tactics trainer")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
    ) {
        TacticsCard(
            title = "Puzzle of the day",
            detail = buildString {
                append(state.dailyPosition?.turn?.let { if (it == ChessSide.WHITE) "White to move" else "Black to move" } ?: "Daily puzzle")
                state.dailyPuzzle?.rating?.let { append(" · rating $it") }
            },
            position = state.dailyPosition,
            tint = tints.washMint,
            onClick = onStartDaily,
            modifier = Modifier.weight(1f),
        )
        TacticsCard(
            title = "Healthy mix",
            detail = state.healthyPuzzle?.themes?.firstOrNull()?.let(::formatPuzzleTheme)
                ?: "A mix of themes",
            position = state.healthyPosition,
            tint = tints.washButter,
            onClick = onStartHealthyMix,
            modifier = Modifier.weight(1f),
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
        PuzzleMenuRow(
            title = "Puzzle Themes",
            description = "Play puzzles from your favorite openings, or choose a theme.",
            icon = Icons.Filled.Category,
            tint = tints.washLilac,
            onClick = onOpenThemes,
        )
        PuzzleMenuRow(
            title = "Puzzle Streak",
            description = "Solve progressively harder puzzles and build a win streak.",
            icon = Icons.Filled.LocalFireDepartment,
            tint = tints.washBlush,
            onClick = onStartStreak,
        )
        PuzzleMenuRow(
            title = "Puzzle Storm",
            description = "Solve as many puzzles as possible in 3 minutes.",
            icon = Icons.Filled.Bolt,
            tint = tints.washButter,
            onClick = onStartStorm,
        )
        PuzzleMenuRow(
            title = "Puzzle Dashboard",
            description = "Train, analyse, improve.",
            icon = Icons.Filled.Dashboard,
            tint = tints.washMint,
            onClick = onOpenDashboard,
        )
        PuzzleMenuRow(
            title = "Puzzle history",
            description = "Review your past puzzle attempts.",
            icon = Icons.Filled.History,
            tint = MaterialTheme.colorScheme.surfaceContainerLow,
            onClick = onOpenHistory,
        )
    }

    state.history.firstOrNull()?.let { attempt ->
        Text(
            text = "Last attempt: ${if (attempt.solved) "solved" else "missed"} #${attempt.puzzleId}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PuzzleHeader(streak: Int) {
    val tints = LocalLokeTints.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Puzzles",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Chess tactics trainer",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    text = streak.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun TacticsCard(
    title: String,
    detail: String,
    position: com.lokeachess.core.rust.ChessPositionSnapshot?,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        border = LokeControlDefaults.border(),
        shape = MaterialTheme.shapes.large,
        color = tint,
        modifier = modifier.heightIn(min = 180.dp),
    ) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
        ) {
            ChessBoard(
                pieces = position?.pieces.orEmpty(),
                onSquareClick = {},
                enabled = false,
                showCoordinates = false,
                highlightLegalMoves = false,
                animatePieces = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 112.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PuzzleMenuRow(
    title: String,
    description: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        border = LokeControlDefaults.border(),
        shape = MaterialTheme.shapes.medium,
        color = tint,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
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

@Composable
private fun PuzzleThemes(
    state: PuzzleUiState,
    onStartTheme: (String) -> Unit,
    onBack: () -> Unit,
) {
    SubHeader(title = "Puzzle Themes", onBack = onBack)
    Text(
        text = "Play puzzles from your favorite openings, or choose a theme.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (state.themeGroups.isEmpty()) {
        LokeEmptyState(title = "No themes found", message = "The bundled puzzle database has no themes.")
        return
    }
    state.themeGroups.forEach { group ->
        LokeSectionLabel(text = group.title)
        group.themes.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                row.forEach { theme ->
                    LokePillChip(
                        text = formatPuzzleTheme(theme),
                        selected = false,
                        onClick = { onStartTheme(theme) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) {
                    Box(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PuzzleDashboard(state: PuzzleUiState, onBack: () -> Unit) {
    val tints = LocalLokeTints.current
    SubHeader(title = "Puzzle Dashboard", onBack = onBack)
    Text(
        text = "Train, analyse, improve.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md)) {
        MetricCard("Solved", state.solvedCount.toString(), tints.washMint, Modifier.weight(1f))
        MetricCard("Accuracy", "${state.accuracyPercent}%", tints.washButter, Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md)) {
        MetricCard("Streak", state.streak.toString(), tints.washBlush, Modifier.weight(1f))
        MetricCard("Best storm", state.bestStorm.toString(), tints.washLilac, Modifier.weight(1f))
    }
    Text(
        text = "Attempts: ${state.attempts}. Every solved puzzle feeds your streak and accuracy. Use Puzzle Themes to target a weakness.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MetricCard(label: String, value: String, tint: Color, modifier: Modifier = Modifier) {
    Surface(shape = MaterialTheme.shapes.medium, color = tint, modifier = modifier.heightIn(min = 88.dp)) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Lg),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PuzzleHistory(state: PuzzleUiState, onBack: () -> Unit) {
    SubHeader(title = "Puzzle history", onBack = onBack)
    if (state.history.isEmpty()) {
        LokeEmptyState(title = "No attempts yet", message = "Solve a puzzle to start your history.")
        return
    }
    val formatter = remember { SimpleDateFormat("d MMM HH:mm", Locale.getDefault()) }
    state.history.take(50).forEach { attempt ->
        HistoryRow(attempt = attempt, formatter = formatter)
    }
}

@Composable
private fun HistoryRow(attempt: PuzzleAttempt, formatter: SimpleDateFormat) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = LokeSpacing.Md, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
        ) {
            Icon(
                imageVector = if (attempt.solved) Icons.AutoMirrored.Filled.TrendingUp else Icons.Filled.Refresh,
                contentDescription = null,
                tint = if (attempt.solved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "#${attempt.puzzleId} · ${if (attempt.solved) "Solved" else "Missed"}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = attempt.theme?.let(::formatPuzzleTheme) ?: "Mixed theme",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = formatter.format(Date(attempt.timestamp)),
                style = LokeType.MonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PuzzleSolver(
    state: PuzzleUiState,
    onSquareClick: (String) -> Unit,
    onCancelPromotion: () -> Unit,
    onHint: () -> Unit,
    onNextPuzzle: () -> Unit,
    onBack: () -> Unit,
) {
    val preferences = LocalAppPreferences.current
    val tints = LocalLokeTints.current
    val position = state.position

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LokeTonalButton(
            text = "Back",
            onClick = onBack,
            leadingIcon = Icons.AutoMirrored.Filled.ArrowBack,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = state.runLabel,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "#${state.shortId} · ${state.promptTitle}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state.runMode == PuzzleRunMode.STORM) {
            LokeBadge(
                text = "${state.stormRemainingSeconds}s · ${state.stormSolved}",
                containerColor = tints.washButter,
            )
        } else {
            LokeBadge(
                text = "Streak ${state.streak}",
                containerColor = tints.washButter,
            )
        }
    }

    if (state.isLoading) {
        LokeLoadingState(message = "Loading puzzle…")
        return
    }

    if (state.status == PuzzleStatus.UNAVAILABLE || position == null) {
        LokeEmptyState(
            title = "Puzzle unavailable",
            message = state.errorMessage ?: "The puzzle database could not be read.",
            action = {
                LokePrimaryButton(
                    text = "Back to puzzles",
                    onClick = onBack,
                    modifier = Modifier.padding(top = 8.dp),
                )
            },
        )
        return
    }

    ChessBoard(
        pieces = position.pieces,
        onSquareClick = onSquareClick,
        flipped = state.solverSide == ChessSide.BLACK,
        selectedSquare = state.selectedSquare,
        legalDestinations = if (state.isInteractive) state.legalDestinations else emptySet(),
        lastMoveSquares = state.lastMoveSquares,
        hintSquare = state.hintSquare,
        showCoordinates = preferences.showCoordinates,
        highlightLegalMoves = preferences.highlightLegalMoves,
        enabled = state.isInteractive,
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
            LokePillChip(text = "Hint", selected = true, onClick = onHint)
        }
    }

    when (state.status) {
        PuzzleStatus.SOLVED -> {
            ResultBanner(
                title = "Solved!",
                detail = "Streak ${state.streak} · ${state.solvedCount} puzzles solved.",
            )
            LokePrimaryButton(
                text = if (state.runMode == PuzzleRunMode.STORM) "Next storm puzzle" else "Next puzzle",
                onClick = onNextPuzzle,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        PuzzleStatus.FAILED -> {
            ResultBanner(
                title = "Streak ended",
                detail = "That was not the move. Start again to rebuild your streak.",
                isPositive = false,
            )
            LokePrimaryButton(
                text = "Back to puzzles",
                onClick = onBack,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        else -> Unit
    }

    state.errorMessage?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun SubHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LokeTonalButton(
            text = "Back",
            onClick = onBack,
            leadingIcon = Icons.AutoMirrored.Filled.ArrowBack,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
