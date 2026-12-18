package com.lokeachess.app.ui.screens.more

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lokeachess.app.BuildConfig
import com.lokeachess.app.data.BoardPalette
import com.lokeachess.app.data.toBoardColors
import com.lokeachess.app.ui.components.MiniBoard
import com.lokeachess.updater.UpdateDiagnostics
import com.lokeachess.updater.ui.UpdateCard
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.core.chess.game.BoardOrientationMode
import com.lokeachess.core.chess.game.PremoveMode
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeBorderedSurface
import com.lokeachess.core.designsystem.components.LokeClickableSurface
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokePillChip
import com.lokeachess.core.designsystem.components.LokeSegmentedPills
import com.lokeachess.core.designsystem.components.LokeToggleRow
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeTints
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeScreen(
    state: ThemeUiState,
    onSelectPalette: (String) -> Unit,
    onShowCoordinates: (Boolean) -> Unit,
    onHighlightLegalMoves: (Boolean) -> Unit,
    onPremoveMode: (PremoveMode) -> Unit,
    onMoveSounds: (Boolean) -> Unit,
    onExplosionSounds: (Boolean) -> Unit,
    onSoundVolume: (Float) -> Unit,
    onSetOrientation: (BoardOrientationMode) -> Unit,
    onSymmetricPieces: (Boolean) -> Unit,
    onReset: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onAutoCheck: (Boolean) -> Unit,
    onWifiOnly: (Boolean) -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onRetryUpdate: () -> Unit,
    onInstallManually: () -> Unit,
    onSkipUpdate: () -> Unit,
    onUnskipUpdate: () -> Unit,
    onBatteryNotLow: (Boolean) -> Unit,
    onCheckInterval: (Int) -> Unit,
    onOpenInstallSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tints = LocalLokeTints.current
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(ALL_CATEGORIES) }
    var showSettings by remember { mutableStateOf(false) }
    val categories = remember(state.palettes) {
        listOf(ALL_CATEGORIES) + state.palettes.map { it.category }.distinct().sorted()
    }
    val filteredPalettes = remember(state.palettes, query, selectedCategory) {
        val term = query.trim()
        state.palettes.filter { palette ->
            (selectedCategory == ALL_CATEGORIES || palette.category == selectedCategory) &&
                (term.isBlank() ||
                    palette.name.contains(term, ignoreCase = true) ||
                    palette.category.contains(term, ignoreCase = true))
        }
    }

    ScreenSurface(modifier = modifier) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .align(Alignment.TopCenter)
                .padding(horizontal = LokeSpacing.PageMargin)
                .padding(top = LokeSpacing.Xl),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Theme picker",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${state.palettes.size} board themes",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LokePillChip(text = "Reset", selected = false, onClick = onReset)
                LokeIconButton(
                    icon = Icons.Filled.Settings,
                    contentDescription = "Board and app settings",
                    onClick = { showSettings = true },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                )
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = LokeSpacing.Sm),
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }, modifier = Modifier.size(56.dp)) {
                            Icon(imageVector = Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                placeholder = { Text("Search ${state.palettes.size} themes") },
            )

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = LokeSpacing.Sm),
                horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                items(categories.size, key = { categories[it] }) { index ->
                    val category = categories[index]
                    LokePillChip(
                        text = category,
                        selected = category == selectedCategory,
                        onClick = { selectedCategory = category },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = LokeSpacing.Xs),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (selectedCategory == ALL_CATEGORIES) "All themes" else selectedCategory,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "${filteredPalettes.size} shown",
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = LokeSpacing.BottomBarClearance),
                horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
                verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                items(items = filteredPalettes, key = { it.id }) { palette ->
                    PaletteTile(
                        palette = palette,
                        selected = palette.id == state.preferences.boardPaletteId,
                        tint = MaterialTheme.colorScheme.surfaceContainerLow,
                        onClick = { onSelectPalette(palette.id) },
                    )
                }
                if (filteredPalettes.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = "No themes match “${query.trim()}”.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = LokeSpacing.Lg),
                        )
                    }
                }
            }
        }
    }

    if (showSettings) {
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            ThemeSettingsSheet(
                state = state,
                tints = tints,
                onShowCoordinates = onShowCoordinates,
                onHighlightLegalMoves = onHighlightLegalMoves,
                onPremoveMode = onPremoveMode,
                onMoveSounds = onMoveSounds,
                onExplosionSounds = onExplosionSounds,
                onSoundVolume = onSoundVolume,
                onSetOrientation = onSetOrientation,
                onSymmetricPieces = onSymmetricPieces,
                onCheckForUpdates = onCheckForUpdates,
                onAutoCheck = onAutoCheck,
                onWifiOnly = onWifiOnly,
                onDownloadUpdate = onDownloadUpdate,
                onInstallUpdate = onInstallUpdate,
                onRetryUpdate = onRetryUpdate,
                onInstallManually = onInstallManually,
                onSkipUpdate = onSkipUpdate,
                onUnskipUpdate = onUnskipUpdate,
                onBatteryNotLow = onBatteryNotLow,
                onCheckInterval = onCheckInterval,
                onOpenInstallSettings = onOpenInstallSettings,
                onShareCrashLog = {
                    if (!UpdateDiagnostics.share(context, state.updateState.phase.name)) {
                        Toast.makeText(context, "Diagnostics could not be shared", Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
    }
}

@Composable
private fun ThemeSettingsSheet(
    state: ThemeUiState,
    tints: LokeTints,
    onShowCoordinates: (Boolean) -> Unit,
    onHighlightLegalMoves: (Boolean) -> Unit,
    onPremoveMode: (PremoveMode) -> Unit,
    onMoveSounds: (Boolean) -> Unit,
    onExplosionSounds: (Boolean) -> Unit,
    onSoundVolume: (Float) -> Unit,
    onSetOrientation: (BoardOrientationMode) -> Unit,
    onSymmetricPieces: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onAutoCheck: (Boolean) -> Unit,
    onWifiOnly: (Boolean) -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onRetryUpdate: () -> Unit,
    onInstallManually: () -> Unit,
    onSkipUpdate: () -> Unit,
    onUnskipUpdate: () -> Unit,
    onBatteryNotLow: (Boolean) -> Unit,
    onCheckInterval: (Int) -> Unit,
    onOpenInstallSettings: () -> Unit,
    onShareCrashLog: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = LokeSpacing.PageMargin)
            .padding(bottom = LokeSpacing.Xl),
        verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
    ) {
        Text(
            text = "Board and app settings",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        SettingsCard {
            Row(
                modifier = Modifier.padding(LokeSpacing.Lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Lg),
            ) {
                MiniBoard(
                    pieces = state.previewPieces,
                    boardColors = state.preferences.toBoardColors(state.selectedPalette),
                    modifier = Modifier.size(88.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "ACTIVE THEME",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = state.selectedPalette.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = state.selectedPalette.category,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SettingsCard {
            Column(
                modifier = Modifier.padding(LokeSpacing.Lg),
                verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                Text(
                    text = "Board orientation",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LokeSegmentedPills(
                    options = BoardOrientationMode.entries.map {
                        when (it) {
                            BoardOrientationMode.MANUAL_WHITE -> "White"
                            BoardOrientationMode.MANUAL_BLACK -> "Black"
                            BoardOrientationMode.AUTO_TURN -> "Auto"
                        }
                    },
                    selectedIndex = BoardOrientationMode.entries.indexOf(
                        state.gameSettings.boardOrientationMode,
                    ).coerceAtLeast(0),
                    onSelect = { index ->
                        onSetOrientation(
                            BoardOrientationMode.entries.getOrElse(index) {
                                BoardOrientationMode.AUTO_TURN
                            },
                        )
                    },
                )
                LokeToggleRow(
                    label = "Mirror black piece art",
                    checked = state.gameSettings.symmetricPieceOrientation,
                    onCheckedChange = onSymmetricPieces,
                )
                LokeToggleRow(
                    label = "Show coordinates",
                    checked = state.preferences.showCoordinates,
                    onCheckedChange = onShowCoordinates,
                )
                LokeToggleRow(
                    label = "Highlight legal moves",
                    checked = state.preferences.highlightLegalMoves,
                    onCheckedChange = onHighlightLegalMoves,
                )
                Text(
                    text = "Premoves",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LokeSegmentedPills(
                    options = PREMOVE_MODE_LABELS,
                    selectedIndex = PremoveMode.entries.indexOf(state.preferences.premoveMode)
                        .coerceAtLeast(0),
                    onSelect = { index ->
                        onPremoveMode(
                            PremoveMode.entries.getOrElse(index) { PremoveMode.ONE },
                        )
                    },
                )
                Text(
                    text = "Queued while the opponent moves. Each premove costs 0.1 s.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LokeToggleRow(
                    label = "Chess sounds",
                    checked = state.preferences.moveSounds,
                    onCheckedChange = onMoveSounds,
                )
                LokeToggleRow(
                    label = "Explosion sounds",
                    checked = state.preferences.explosionSounds,
                    onCheckedChange = onExplosionSounds,
                    enabled = state.preferences.moveSounds,
                )
                Text(
                    text = "Atomic chess captures. Three variations, one blast at a time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Sound volume",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (state.preferences.moveSounds) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = "${(state.preferences.soundVolume * 100).roundToInt()}%",
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = state.preferences.soundVolume,
                    onValueChange = onSoundVolume,
                    valueRange = 0f..1f,
                    steps = 9,
                    enabled = state.preferences.moveSounds,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                )
            }
        }

        UpdateCard(
            state = state.updateState,
            onCheck = onCheckForUpdates,
            onDownload = onDownloadUpdate,
            onInstall = onInstallUpdate,
            onRetry = onRetryUpdate,
            onInstallManually = onInstallManually,
            onSkip = onSkipUpdate,
            onUnskip = onUnskipUpdate,
            onAutoCheck = onAutoCheck,
            onWifiOnly = onWifiOnly,
            onBatteryNotLow = onBatteryNotLow,
            onInterval = onCheckInterval,
            onOpenInstallSettings = onOpenInstallSettings,
        )

        LokeClickableSurface(
            onClick = onShareCrashLog,
            shape = MaterialTheme.shapes.large,
            color = tints.washLilac,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(LokeSpacing.Lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Diagnostics",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Share the update trail and the last crash log",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "Share",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        SettingsCard {
            Column(
                modifier = Modifier.padding(LokeSpacing.Lg),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Lokeachess",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    LokeBadge(
                        text = BuildConfig.VERSION_NAME,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = "Rust core ${state.coreVersion ?: "unavailable"} · Stockfish engine",
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Board colours apply instantly across play, puzzles and analysis.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    LokeBorderedSurface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        content()
    }
}

@Composable
private fun PaletteTile(
    palette: BoardPalette,
    selected: Boolean,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    LokeClickableSurface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) tint else tint.copy(alpha = 0.78f),
        selected = selected,
        selectedColor = tint,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp),
    ) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Sm),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Xs),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(MaterialTheme.shapes.small),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(palette.lightSquare),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(palette.darkSquare),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(palette.darkSquare),
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(palette.lightSquare),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = palette.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Active palette",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf(palette.primary, palette.accent, palette.background, palette.surface, palette.text)
                    .forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(color),
                        )
                    }
            }
        }
    }
}

private const val ALL_CATEGORIES = "All"

private val PREMOVE_MODE_LABELS = listOf("Off", "One move", "Multiple")
