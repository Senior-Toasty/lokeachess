package com.lokeachess.app.ui.screens.more

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lokeachess.app.BuildConfig
import com.lokeachess.app.CrashLogger
import com.lokeachess.app.data.BoardPalette
import com.lokeachess.app.data.toBoardColors
import com.lokeachess.app.ui.components.MiniBoard
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.core.chess.game.BoardOrientationMode
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeSegmentedPills
import com.lokeachess.core.designsystem.components.LokeToggleRow
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.designsystem.theme.PillShape

@Composable
fun ThemeScreen(
    state: ThemeUiState,
    onSelectPalette: (String) -> Unit,
    onShowCoordinates: (Boolean) -> Unit,
    onHighlightLegalMoves: (Boolean) -> Unit,
    onMoveSounds: (Boolean) -> Unit,
    onSetOrientation: (BoardOrientationMode) -> Unit,
    onSymmetricPieces: (Boolean) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tints = LocalLokeTints.current
    val preferences = state.preferences
    val selected = state.selectedPalette
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var expandedCategories by remember(selected.id) { mutableStateOf(setOf(selected.category)) }
    val filteredPalettes = remember(state.palettes, query) {
        val term = query.trim()
        if (term.isBlank()) {
            state.palettes
        } else {
            state.palettes.filter {
                it.name.contains(term, ignoreCase = true) ||
                    it.category.contains(term, ignoreCase = true)
            }
        }
    }
    val groupedPalettes = remember(filteredPalettes) {
        filteredPalettes.groupBy { it.category }
    }

    ScreenSurface(modifier = modifier) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(
                start = LokeSpacing.PageMargin,
                end = LokeSpacing.PageMargin,
                top = LokeSpacing.Xl,
                bottom = LokeSpacing.BottomBarClearance,
            ),
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Theme picker",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Boards, pieces & feel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        onClick = onReset,
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.heightIn(min = 56.dp),
                    ) {
                        Text(
                            text = "Reset",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = tints.washMint,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(LokeSpacing.Lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Lg),
                    ) {
                        MiniBoard(
                            pieces = state.previewPieces,
                            boardColors = preferences.toBoardColors(selected),
                            modifier = Modifier.size(96.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "ACTIVE THEME",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = selected.name,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = selected.category,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    leadingIcon = {
                        Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { query = "" },
                                modifier = Modifier.size(56.dp),
                            ) {
                                Icon(imageVector = Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    placeholder = { Text("Search ${state.palettes.size} palette themes") },
                )
            }

            groupedPalettes.forEach { (category, palettes) ->
                item(span = { GridItemSpan(maxLineSpan) }, key = "header-$category") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        LokeSectionLabel(text = category)
                        Text(
                            text = "${palettes.size}",
                            style = LokeType.MonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val expanded = query.isNotBlank() || category in expandedCategories
                val visible = if (expanded) palettes else palettes.take(8)
                items(
                    items = visible,
                    key = { it.id },
                    span = { if (visible.size == 1) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                ) { palette ->
                    PaletteTile(
                        palette = palette,
                        selected = palette.id == preferences.boardPaletteId,
                        tint = MaterialTheme.colorScheme.surfaceContainerLow,
                        onClick = { onSelectPalette(palette.id) },
                    )
                }
                if (!expanded && palettes.size > visible.size) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "more-$category") {
                        Surface(
                            onClick = { expandedCategories = expandedCategories + category },
                            shape = MaterialTheme.shapes.medium,
                            color = tints.washLilac,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                        ) {
                            Text(
                                text = "Show all ${palettes.size} $category themes",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                            )
                        }
                    }
                }
            }

            if (groupedPalettes.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "No palettes match “$query”.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                LokeSectionLabel(text = "Chess pieces")
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(LokeSpacing.Lg),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Staunty by sadsnake1",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "CC BY-NC-SA 4.0 · sourced from lichess-org/lila",
                            style = LokeType.MonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "The original layered vector paths are recoloured from the active board palette.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                LokeSectionLabel(text = "Board behavior")
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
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
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        LokeToggleRow(
                            label = "Show coordinates",
                            checked = preferences.showCoordinates,
                            onCheckedChange = onShowCoordinates,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .padding(horizontal = 0.dp),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.fillMaxSize(),
                            ) {}
                        }
                        LokeToggleRow(
                            label = "Highlight legal moves",
                            checked = preferences.highlightLegalMoves,
                            onCheckedChange = onHighlightLegalMoves,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp),
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.fillMaxSize(),
                            ) {}
                        }
                        LokeToggleRow(
                            label = "Soft move sounds",
                            checked = preferences.moveSounds,
                            onCheckedChange = onMoveSounds,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    onClick = {
                        if (!CrashLogger.shareLatest(context)) {
                            Toast.makeText(context, "No crash logs recorded", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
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
                                text = "Share the most recent crash log",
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
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = tints.washLilac,
                    modifier = Modifier.fillMaxWidth(),
                ) {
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
                                text = "v${BuildConfig.VERSION_NAME}",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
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

            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(modifier = Modifier.height(LokeSpacing.Sm))
            }
        }
    }
}

@Composable
private fun PaletteTile(
    palette: BoardPalette,
    selected: Boolean,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (selected) tint else tint.copy(alpha = 0.72f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(LokeSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.size(36.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Row {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .padding(0.dp),
                    ) {
                        Surface(color = palette.lightSquare, modifier = Modifier.fillMaxSize()) {}
                    }
                    Box(modifier = Modifier.size(18.dp)) {
                        Surface(color = palette.darkSquare, modifier = Modifier.fillMaxSize()) {}
                    }
                }
                Row {
                    Box(modifier = Modifier.size(18.dp)) {
                        Surface(color = palette.darkSquare, modifier = Modifier.fillMaxSize()) {}
                    }
                    Box(modifier = Modifier.size(18.dp)) {
                        Surface(color = palette.lightSquare, modifier = Modifier.fillMaxSize()) {}
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = palette.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf(palette.primary, palette.accent, palette.background, palette.surface, palette.text)
                        .forEach { color ->
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(color),
                            )
                        }
                }
                Text(
                    text = if (selected) "Active" else palette.category,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Active palette",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
