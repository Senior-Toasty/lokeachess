package com.lokeachess.app.ui.screens.play

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.ui.components.ChessBoard
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeSegmentedPills
import com.lokeachess.core.designsystem.components.LokeTopBar
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.designsystem.theme.PillShape

@Composable
fun PlaySetupScreen(
    state: PlaySetupUiState,
    onPreviousBot: () -> Unit,
    onNextBot: () -> Unit,
    onSelectSide: (Int) -> Unit,
    onSelectTime: (Int) -> Unit,
    onSelectVariant: (Int) -> Unit,
    onSelectDifficulty: (Int) -> Unit,
    onStartMatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tints = LocalLokeTints.current
    val preferences = LocalAppPreferences.current
    var showSetup by remember { mutableStateOf(true) }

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
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(tints.washBlush),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.SmartToy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                LokeTopBar(
                    title = state.bot.displayName,
                    subtitle = "Play vs Computer",
                    modifier = Modifier.weight(1f),
                )
                LokeIconButton(
                    icon = Icons.Filled.Tune,
                    contentDescription = if (showSetup) "Hide game setup" else "Show game setup",
                    onClick = { showSetup = !showSetup },
                )
            }

            ChessBoard(
                pieces = state.previewPieces,
                onSquareClick = {},
                enabled = false,
                showCoordinates = preferences.showCoordinates,
                highlightLegalMoves = false,
                pieceStyle = preferences.pieceStyle,
                modifier = Modifier.fillMaxWidth(),
            )

            AnimatedVisibility(visible = showSetup) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(LokeSpacing.Lg),
                        verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            LokeIconButton(
                                icon = Icons.Filled.ChevronLeft,
                                contentDescription = "Previous bot",
                                onClick = onPreviousBot,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                size = 36,
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = state.bot.displayName,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${state.bot.style} · Bot ${state.botIndex + 1} of ${com.lokeachess.app.data.BotCatalog.bots.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            LokeIconButton(
                                icon = Icons.Filled.ChevronRight,
                                contentDescription = "Next bot",
                                onClick = onNextBot,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                size = 36,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LokeSegmentedPills(
                                options = state.sideOptions,
                                selectedIndex = state.sideIndex,
                                onSelect = onSelectSide,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            TimeControlMenu(
                                selectedIndex = state.timeIndex,
                                onSelect = onSelectTime,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SetupMenu(
                                label = "Variant",
                                options = PlaySetupUiState.playableVariants.map { it.displayName },
                                selectedIndex = state.variantIndex,
                                onSelect = onSelectVariant,
                                modifier = Modifier.weight(1f),
                            )
                            SetupMenu(
                                label = "Difficulty",
                                options = com.lokeachess.core.stockfish.DifficultyLevel.entries.map { it.displayName },
                                selectedIndex = state.difficultyIndex,
                                onSelect = onSelectDifficulty,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        LokePrimaryButton(
                            text = "Start match",
                            onClick = onStartMatch,
                            enabled = !state.isStarting,
                            leadingIcon = Icons.Filled.PlayArrow,
                            modifier = Modifier.fillMaxWidth(),
                        )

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
        }
    }
}

@Composable
private fun SetupMenu(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Surface(
            onClick = { expanded = true },
            shape = PillShape,
            color = LocalLokeTints.current.washLilac,
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = options.getOrElse(selectedIndex) { options.firstOrNull().orEmpty() },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { index, item ->
                DropdownMenuItem(
                    text = { Text(text = item, style = MaterialTheme.typography.bodyMedium) },
                    onClick = {
                        onSelect(index)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun TimeControlMenu(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val preset = com.lokeachess.app.data.TimeControls.presets[selectedIndex]
    Box {
        Surface(
            onClick = { expanded = true },
            shape = PillShape,
            color = LocalLokeTints.current.washButter,
        ) {
            Text(
                text = preset.displayName,
                style = LokeType.MonoSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            com.lokeachess.app.data.TimeControls.presets.forEachIndexed { index, item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    onClick = {
                        onSelect(index)
                        expanded = false
                    },
                )
            }
        }
    }
}
