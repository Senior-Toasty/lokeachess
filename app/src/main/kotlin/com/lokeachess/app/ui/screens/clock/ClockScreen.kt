package com.lokeachess.app.ui.screens.clock

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lokeachess.app.data.TimeControls
import com.lokeachess.app.data.formatClock
import com.lokeachess.app.ui.components.FocusedSurface
import com.lokeachess.core.chess.clock.ClockSnapshot
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.designsystem.theme.PillShape
import com.lokeachess.core.rust.ChessSide

@Composable
fun ClockScreen(
    state: ClockUiState,
    clock: ClockSnapshot,
    onTogglePause: () -> Unit,
    onReset: () -> Unit,
    onTapClock: (ChessSide) -> Unit,
    onSelectPreset: (Int) -> Unit,
    onToggleSound: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusedSurface(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(LokeSpacing.PageMargin),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            ClockCard(
                side = ChessSide.BLACK,
                clock = clock,
                moveCount = state.moveCount,
                rotated = true,
                onTap = { onTapClock(ChessSide.BLACK) },
                modifier = Modifier.weight(1f),
            )
            ControlPill(
                state = state,
                clock = clock,
                onTogglePause = onTogglePause,
                onReset = onReset,
                onSelectPreset = onSelectPreset,
                onToggleSound = onToggleSound,
                onBack = onBack,
            )
            ClockCard(
                side = ChessSide.WHITE,
                clock = clock,
                moveCount = state.moveCount,
                rotated = false,
                onTap = { onTapClock(ChessSide.WHITE) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ClockCard(
    side: ChessSide,
    clock: ClockSnapshot,
    moveCount: Int,
    rotated: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tints = LocalLokeTints.current
    val isActive = clock.activeSide == side && clock.isRunning
    val isTimedOut = clock.timedOutSide == side
    val container by animateColorAsState(
        targetValue = when {
            isTimedOut -> MaterialTheme.colorScheme.errorContainer
            isActive -> tints.washMint
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = tween(durationMillis = 100),
        label = "clock-card",
    )
    val remaining = if (side == ChessSide.WHITE) clock.whiteRemainingMs else clock.blackRemainingMs
    val label = when {
        isTimedOut -> "TIME'S UP"
        isActive -> "ACTIVE"
        else -> "WAITING"
    }
    val sideName = if (side == ChessSide.WHITE) "White" else "Black"
    val movesText = if (clock.config.isUntimed) {
        "Moves: $moveCount"
    } else if (isActive) {
        "Moves: $moveCount · Tap to pass turn"
    } else {
        "Moves: $moveCount"
    }

    Surface(
        onClick = onTap,
        shape = MaterialTheme.shapes.large,
        color = container,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { rotationZ = if (rotated) 180f else 0f },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(LokeSpacing.Lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Surface(
                shape = PillShape,
                color = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                },
                contentColor = if (isActive) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            ) {
                Text(
                    text = "$sideName · $label",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                )
            }
            Text(
                text = if (clock.config.isUntimed) "∞" else formatClock(remaining),
                style = LokeType.MonoLarge.copy(fontSize = 52.sp, lineHeight = 58.sp),
                color = if (isTimedOut) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            Text(
                text = movesText,
                style = LokeType.MonoSmall,
                color = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun ControlPill(
    state: ClockUiState,
    clock: ClockSnapshot,
    onTogglePause: () -> Unit,
    onReset: () -> Unit,
    onSelectPreset: (Int) -> Unit,
    onToggleSound: () -> Unit,
    onBack: () -> Unit,
) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LokeIconButton(
                icon = Icons.Filled.Close,
                contentDescription = "Close clock",
                onClick = onBack,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                size = 36,
            )
            LokeIconButton(
                icon = if (clock.isRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (clock.isRunning) "Pause clock" else "Start clock",
                onClick = onTogglePause,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                size = 40,
            )
            PresetMenu(selectedIndex = state.selectedPresetIndex, onSelect = onSelectPreset)
            LokeIconButton(
                icon = Icons.Filled.RestartAlt,
                contentDescription = "Reset clock",
                onClick = onReset,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                size = 36,
            )
            LokeIconButton(
                icon = if (state.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                contentDescription = if (state.soundEnabled) "Mute clock" else "Unmute clock",
                onClick = onToggleSound,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                size = 36,
            )
        }
    }
}

@Composable
private fun PresetMenu(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val preset = TimeControls.presets[selectedIndex]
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
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            TimeControls.presets.forEachIndexed { index, item ->
                DropdownMenuItem(
                    text = { Text(text = item.displayName, style = MaterialTheme.typography.bodyMedium) },
                    onClick = {
                        onSelect(index)
                        expanded = false
                    },
                )
            }
        }
    }
}
