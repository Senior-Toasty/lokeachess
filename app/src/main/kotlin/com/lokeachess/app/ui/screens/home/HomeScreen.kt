package com.lokeachess.app.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lokeachess.app.data.TimeControls
import com.lokeachess.app.ui.components.TimeControlPicker
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.app.ui.components.MiniBoard
import com.lokeachess.app.ui.components.VariantPickerDialog
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.core.designsystem.components.LokePillChip
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.ChessVariant

@Composable
fun HomeScreen(
    state: HomeUiState,
    onSelectTimeControl: (ChessClockConfig) -> Unit,
    onStartQuickMatch: () -> Unit,
    onContinueGame: () -> Unit,
    onOpenComputer: () -> Unit,
    onOpenOverTheBoard: (ChessVariant) -> Unit,
    onOpenPuzzles: () -> Unit,
    onOpenClock: () -> Unit,
    onOpenOpenings: () -> Unit,
    onOpenRepertoires: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showTimePicker by remember { mutableStateOf(false) }
    var showOverTheBoardVariantPicker by remember { mutableStateOf(false) }
    ScreenSurface(modifier = modifier) {
        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LokeLoadingState(message = "Warming up the board…")
            }
            return@ScreenSurface
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 600.dp
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = LokeSpacing.PageMargin)
                    .padding(top = LokeSpacing.Xl, bottom = LokeSpacing.BottomBarClearance)
                    .align(Alignment.TopCenter),
                verticalArrangement = Arrangement.spacedBy(LokeSpacing.Lg),
            ) {
                HomeHeader(streak = state.streak)

                if (wide) {
                    Row(horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Lg)) {
                        Column(modifier = Modifier.weight(1.25f), verticalArrangement = Arrangement.spacedBy(LokeSpacing.Lg)) {
                            HeroCard(
                                state = state,
                                boardPieces = state.boardPieces,
                                onSelectTimeControl = onSelectTimeControl,
                                onOpenTimePicker = { showTimePicker = true },
                                onStart = if (state.hasOngoingGame) onContinueGame else onStartQuickMatch,
                            )
                            ModeTiles(
                                opponentName = state.opponentName,
                                onOpenComputer = onOpenComputer,
                                onOpenOverTheBoard = { showOverTheBoardVariantPicker = true },
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(LokeSpacing.Lg)) {
                            DailyPuzzleStrip(
                                state = state,
                                boardPieces = state.dailyPuzzlePieces,
                                onOpenPuzzles = onOpenPuzzles,
                            )
                            UtilityShortcuts(
                                onOpenClock = onOpenClock,
                                onOpenOpenings = onOpenOpenings,
                                onOpenRepertoires = onOpenRepertoires,
                            )
                        }
                    }
                } else {
                    HeroCard(
                        state = state,
                        boardPieces = state.boardPieces,
                        onSelectTimeControl = onSelectTimeControl,
                        onOpenTimePicker = { showTimePicker = true },
                        onStart = if (state.hasOngoingGame) onContinueGame else onStartQuickMatch,
                    )
                    ModeTiles(
                        opponentName = state.opponentName,
                        onOpenComputer = onOpenComputer,
                        onOpenOverTheBoard = { showOverTheBoardVariantPicker = true },
                    )
                    DailyPuzzleStrip(
                        state = state,
                        boardPieces = state.dailyPuzzlePieces,
                        onOpenPuzzles = onOpenPuzzles,
                    )
                    UtilityShortcuts(
                        onOpenClock = onOpenClock,
                        onOpenOpenings = onOpenOpenings,
                        onOpenRepertoires = onOpenRepertoires,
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
    }
    TimeControlPicker(
        visible = showTimePicker,
        current = state.selectedTimeConfig,
        onSelect = onSelectTimeControl,
        onDismiss = { showTimePicker = false },
    )

    if (showOverTheBoardVariantPicker) {
        VariantPickerDialog(
            selectedVariant = ChessVariant.STANDARD,
            onSelect = { variant ->
                showOverTheBoardVariantPicker = false
                onOpenOverTheBoard(variant)
            },
            onDismiss = { showOverTheBoardVariantPicker = false },
        )
    }
}

@Composable
private fun HomeHeader(streak: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                com.lokeachess.app.ui.components.ChessPieceArt(
                    piece = ChessPieceModel(side = ChessSide.WHITE, role = ChessPieceRole.KNIGHT),
                    modifier = Modifier.size(20.dp),
                    fillOverride = MaterialTheme.colorScheme.onPrimary,
                )
            }
            Text(
                text = "Lokeachess",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Surface(
            shape = com.lokeachess.core.designsystem.theme.PillShape,
            color = LocalLokeTints.current.washButter,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.LocalFireDepartment,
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
private fun HeroCard(
    state: HomeUiState,
    boardPieces: List<com.lokeachess.core.rust.BoardPieceModel>,
    onSelectTimeControl: (ChessClockConfig) -> Unit,
    onOpenTimePicker: () -> Unit,
    onStart: () -> Unit,
) {
    val tints = LocalLokeTints.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = tints.washMint,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Xl),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Lg),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (state.hasOngoingGame) "IN PROGRESS" else "READY TO PLAY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = state.greeting,
                        style = LokeType.DisplayMobile,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (state.hasOngoingGame) {
                        Text(
                            text = "Move ${state.activeGame?.position?.fullmoveNumber ?: 1} · ${
                                state.activeGame?.whitePlayerName.orEmpty()
                            } vs ${state.activeGame?.blackPlayerName.orEmpty()}".trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                MiniBoard(
                    pieces = boardPieces,
                    modifier = Modifier
                        .size(96.dp)
                        .graphicsLayer { rotationZ = 3f },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md)) {
                if (state.hasOngoingGame) {
                    Surface(shape = com.lokeachess.core.designsystem.theme.PillShape, color = tints.washButter) {
                        Text(
                            text = state.activeGame?.let { TimeControls.displayName(it.clockConfig) } ?: "Unlimited",
                            style = LokeType.MonoSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TimeControls.quickMatch.forEach { preset ->
                            LokePillChip(
                                text = preset.label,
                                selected = preset.config == state.selectedTimeConfig,
                                onClick = { onSelectTimeControl(preset.config) },
                                mono = true,
                            )
                        }
                        LokePillChip(
                            text = "More",
                            selected = TimeControls.find(state.selectedTimeConfig) == null,
                            onClick = onOpenTimePicker,
                            mono = true,
                        )
                    }
                    Text(
                        text = "Time control · ${TimeControls.displayName(state.selectedTimeConfig)}",
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LokePrimaryButton(
                    text = if (state.hasOngoingGame) "Continue match" else "Start quick match",
                    onClick = onStart,
                    enabled = !state.isStarting,
                    leadingIcon = Icons.Filled.PlayArrow,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ModeTiles(
    opponentName: String,
    onOpenComputer: () -> Unit,
    onOpenOverTheBoard: () -> Unit,
) {
    val tints = LocalLokeTints.current
    Row(horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md)) {
        ModeTile(
            title = "vs Computer",
            subtitle = opponentName,
            tint = tints.washBlush,
            icon = {
                Icon(
                    imageVector = Icons.Filled.SmartToy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
            },
            arrowTint = MaterialTheme.colorScheme.secondary,
            onClick = onOpenComputer,
            modifier = Modifier.weight(1f),
        )
        ModeTile(
            title = "Over the board",
            subtitle = "Pass & play",
            tint = tints.washButter,
            icon = {
                Icon(
                    imageVector = Icons.Filled.Group,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            },
            arrowTint = MaterialTheme.colorScheme.onSurface,
            onClick = onOpenOverTheBoard,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ModeTile(
    title: String,
    subtitle: String,
    tint: androidx.compose.ui.graphics.Color,
    icon: @Composable () -> Unit,
    arrowTint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = tint,
        modifier = modifier.heightIn(min = 136.dp),
    ) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Lg),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    contentAlignment = Alignment.Center,
                ) { icon() }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = arrowTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.height(LokeSpacing.Xl))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DailyPuzzleStrip(
    state: HomeUiState,
    boardPieces: List<com.lokeachess.core.rust.BoardPieceModel>,
    onOpenPuzzles: () -> Unit,
) {
    val tints = LocalLokeTints.current
    Surface(
        onClick = onOpenPuzzles,
        shape = MaterialTheme.shapes.large,
        color = tints.washLilac,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(LokeSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            MiniBoard(pieces = boardPieces, modifier = Modifier.size(64.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "DAILY PUZZLE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                Text(
                    text = state.dailyPuzzleDetail.ifBlank { "Puzzles" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = "Open puzzles",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun UtilityShortcuts(
    onOpenClock: () -> Unit,
    onOpenOpenings: () -> Unit,
    onOpenRepertoires: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md)) {
    Row(horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md)) {
        ShortcutTile(
            label = "Chess clock",
            icon = {
                Icon(
                    imageVector = Icons.Outlined.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = onOpenClock,
            modifier = Modifier.weight(1f),
        )
        ShortcutTile(
            label = "Openings",
            icon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            },
            onClick = onOpenOpenings,
            modifier = Modifier.weight(1f),
        )
    }
    ShortcutTile(
        label = "Repertoires",
        icon = {
            Icon(
                imageVector = Icons.Outlined.Bookmarks,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onOpenRepertoires,
        modifier = Modifier.fillMaxWidth(),
    )
    }
}

@Composable
private fun ShortcutTile(
    label: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.heightIn(min = 56.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            icon()
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
