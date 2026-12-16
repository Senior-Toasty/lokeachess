package com.lokeachess.app.ui.screens.play

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import com.lokeachess.app.ui.components.LichessGlyphIcon
import com.lokeachess.app.ui.components.TimeControlPicker
import com.lokeachess.app.ui.components.VariantPickerDialog
import com.lokeachess.app.ui.components.lichessGlyph
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.rust.ChessVariant
import com.lokeachess.core.designsystem.components.LokeControlDefaults
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeToggleRow
import com.lokeachess.core.designsystem.components.LokeTopBar
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints

@Composable
fun PlaySetupScreen(
    state: PlaySetupUiState,
    onSelectSide: (Int) -> Unit,
    onSelectTime: (ChessClockConfig) -> Unit,
    onSelectVariant: (Int) -> Unit,
    onSelectDifficulty: (Int) -> Unit,
    onPracticeMode: (Boolean) -> Unit,
    onCasual: (Boolean) -> Unit,
    onFromPositionFen: (String) -> Unit,
    onStartMatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tints = LocalLokeTints.current
    val preferences = LocalAppPreferences.current
    var showTimePicker by remember { mutableStateOf(false) }
    var showVariantPicker by remember { mutableStateOf(false) }

    ScreenSurface(modifier = modifier) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .padding(horizontal = LokeSpacing.PageMargin)
                .align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = LokeSpacing.Lg, bottom = LokeSpacing.Sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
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
                    title = if (state.supportsComputer) state.opponentName else "Local game",
                    subtitle = if (state.supportsComputer) "Play vs Computer" else "Two players, one device",
                    modifier = Modifier.weight(1f),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
            ) {
                ChessBoard(
                    pieces = state.previewPieces,
                    onSquareClick = {},
                    enabled = false,
                    showCoordinates = preferences.showCoordinates,
                    highlightLegalMoves = false,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(128.dp),
                )

                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(LokeSpacing.Lg),
                        verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
                    ) {
                        if (state.supportsComputer) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Level",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = state.difficulty.displayName,
                                    style = LokeType.MonoSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Slider(
                                value = state.difficultyIndex.toFloat(),
                                onValueChange = { onSelectDifficulty(it.toInt()) },
                                valueRange = 0f..11f,
                                steps = 10,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp),
                            )
                        } else {
                            Text(
                                text = "${state.variant.displayName} is played locally by two people. Computer play and engine analysis are unavailable.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (state.supportsComputer) {
                            SetupChoiceCard(
                                label = "Play as",
                                options = state.sideOptions,
                                selectedIndex = state.sideIndex,
                                onSelect = onSelectSide,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        VariantChoiceCard(
                            variant = ChessVariant.entries.getOrElse(state.variantIndex) { ChessVariant.STANDARD },
                            onClick = { showVariantPicker = true },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        TimeControlCard(
                            label = state.timeControlLabel,
                            onClick = { showTimePicker = true },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (state.requiresFromPosition) {
                            OutlinedTextField(
                                value = state.fromPositionFen,
                                onValueChange = onFromPositionFen,
                                label = { Text("Starting FEN") },
                                placeholder = { Text("8/8/8/8/8/8/8/8 w - - 0 1") },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth(),
                                isError = state.errorMessage != null,
                            )
                        }

                        if (state.supportsComputer) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            ) {
                                Column(modifier = Modifier.padding(horizontal = LokeSpacing.Md, vertical = 4.dp)) {
                                    LokeToggleRow(
                                        label = "Practice mode",
                                        checked = state.practiceMode,
                                        onCheckedChange = onPracticeMode,
                                    )
                                    Text(
                                        text = "Shows the engine's preferred move after yours.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 4.dp),
                                    )
                                    LokeToggleRow(
                                        label = "Casual",
                                        checked = state.casual,
                                        onCheckedChange = onCasual,
                                    )
                                    Text(
                                        text = "Enables takebacks and engine hints.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = LokeSpacing.Sm, bottom = LokeSpacing.BottomBarClearance),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.errorMessage?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    LokePrimaryButton(
                        text = "Start match",
                        onClick = onStartMatch,
                        enabled = !state.isStarting,
                        leadingIcon = Icons.Filled.PlayArrow,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    TimeControlPicker(
        visible = showTimePicker,
        current = state.timeConfig,
        onSelect = onSelectTime,
        onDismiss = { showTimePicker = false },
    )

    if (showVariantPicker) {
        VariantPickerDialog(
            selectedVariant = ChessVariant.entries.getOrElse(state.variantIndex) { ChessVariant.STANDARD },
            onSelect = { variant ->
                onSelectVariant(ChessVariant.entries.indexOf(variant))
                showVariantPicker = false
            },
            onDismiss = { showVariantPicker = false },
        )
    }
}

@Composable
private fun VariantChoiceCard(
    variant: ChessVariant,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        border = LokeControlDefaults.border(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.heightIn(min = 64.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            LichessGlyphIcon(
                glyph = variant.lichessGlyph(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                fontSize = 26,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Variant",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = variant.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "Change",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SetupChoiceCard(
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
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = options.getOrElse(selectedIndex) { options.firstOrNull().orEmpty() },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = "Change",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { index, item ->
                DropdownMenuItem(
                    text = { Text(text = item, style = MaterialTheme.typography.bodyLarge) },
                    onClick = {
                        onSelect(index)
                        expanded = false
                    },
                    modifier = Modifier.heightIn(min = 56.dp),
                )
            }
        }
    }
}

@Composable
private fun TimeControlCard(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        border = LokeControlDefaults.border(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = modifier.heightIn(min = 64.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "Time control",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = label,
                    style = LokeType.MonoMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "Change",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
