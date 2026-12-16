package com.lokeachess.app.ui.screens.analysis

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.ui.components.BoardArrow
import com.lokeachess.app.ui.components.BoardCircle
import com.lokeachess.app.ui.components.ChessBoard
import com.lokeachess.app.ui.components.LichessGlyphIcon
import com.lokeachess.app.ui.components.LichessShapeColors
import com.lokeachess.app.ui.components.PromotionDialog
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.app.ui.components.VariantPickerDialog
import com.lokeachess.app.ui.components.lichessGlyph
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokeControlDefaults
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokeSegmentedPills
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.designsystem.theme.PillShape
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessVariant

@Composable
fun AnalysisScreen(
    state: AnalysisUiState,
    onSquareClick: (String) -> Unit,
    onChoosePromotion: (ChessPieceRole) -> Unit,
    onCancelPromotion: () -> Unit,
    onBackMove: () -> Unit,
    onForwardMove: () -> Unit,
    onReset: () -> Unit,
    onGoToNode: (Long) -> Unit,
    onFlip: () -> Unit,
    onToggleEvaluation: () -> Unit,
    onAnalyzePosition: () -> Unit,
    onSelectVariant: (ChessVariant) -> Unit,
    onRefresh: () -> Unit,
    onImportPgn: (String) -> Unit,
    onImportFen: (String) -> Unit,
    onExport: () -> Unit,
    onDismissExport: () -> Unit,
    onBack: () -> Unit,
    onPlayUci: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val preferences = LocalAppPreferences.current
    val tints = LocalLokeTints.current
    var showVariantPicker by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var drawMode by remember { mutableStateOf(false) }
    var userArrows by remember { mutableStateOf<List<BoardArrow>>(emptyList()) }
    var userCircles by remember { mutableStateOf<List<BoardCircle>>(emptyList()) }
    var menuExpanded by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }
    var engineExpanded by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(state.currentNodeId) {
        userArrows = emptyList()
        userCircles = emptyList()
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
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                LokeIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Analysis board",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${state.variant.displayName} · ${state.moveCount} plies",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    LokeIconButton(
                        icon = Icons.Filled.MoreVert,
                        contentDescription = "Analysis menu",
                        onClick = { menuExpanded = true },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    )
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Import PGN or FEN") },
                            onClick = {
                                menuExpanded = false
                                showImportDialog = true
                            },
                            modifier = Modifier.heightIn(min = 56.dp),
                        )
                        DropdownMenuItem(
                            text = { Text("Export PGN or FEN") },
                            onClick = {
                                menuExpanded = false
                                onExport()
                            },
                            modifier = Modifier.heightIn(min = 56.dp),
                        )
                        DropdownMenuItem(
                            text = { Text("Copy FEN") },
                            onClick = {
                                menuExpanded = false
                                state.position?.fen?.let { clipboard.setText(AnnotatedString(it)) }
                            },
                            enabled = state.position != null,
                            modifier = Modifier.heightIn(min = 56.dp),
                        )
                        DropdownMenuItem(
                            text = { Text("Flip board") },
                            onClick = {
                                menuExpanded = false
                                onFlip()
                            },
                            modifier = Modifier.heightIn(min = 56.dp),
                        )
                        DropdownMenuItem(
                            text = { Text("Variant and settings") },
                            onClick = {
                                menuExpanded = false
                                showVariantPicker = true
                            },
                            modifier = Modifier.heightIn(min = 56.dp),
                        )
                    }
                }
            }

            state.resultText?.let { result ->
                Surface(
                    shape = PillShape,
                    color = tints.washButter,
                    border = LokeControlDefaults.border(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Result: $result",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            if (state.isLoading) {
                LokeLoadingState(message = "Preparing the analysis board…")
                return@Column
            }

            val position = state.position
            if (position == null) {
                Text(
                    text = state.errorMessage ?: "The analysis board is unavailable.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                return@Column
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val showBar = state.showEvaluation
                val barSpace = if (showBar) 44.dp else 0.dp
                val boardSize = (maxWidth - barSpace).coerceAtLeast(120.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    ChessBoard(
                        pieces = position.pieces,
                        onSquareClick = onSquareClick,
                        enabled = state.pendingPromotion == null,
                        flipped = state.flipped,
                        selectedSquare = state.selectedSquare,
                        legalDestinations = state.legalDestinations,
                        lastMoveSquares = state.lastMoveSquares,
                        showCoordinates = preferences.showCoordinates,
                        highlightLegalMoves = preferences.highlightLegalMoves,
                        arrows = state.arrows + userArrows,
                        circles = userCircles,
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
                    if (showBar) {
                        EvaluationBar(
                            whiteFraction = state.whiteFraction,
                            label = state.evaluationText,
                            modifier = Modifier.height(boardSize),
                        )
                    }
                }
            }

            LokeSegmentedPills(
                options = listOf("Opening explorer", "Moves and lines"),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                modifier = Modifier.fillMaxWidth(),
            )

            if (selectedTab == 0) {
                OpeningExplorerPanel(state = state, onPlayUci = onPlayUci)
            } else {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = tints.washLilac,
                    border = LokeControlDefaults.border(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(LokeSpacing.Lg),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LokeSectionLabel(text = "Move tree")
                        Text(
                            text = if (state.sanMoves.isEmpty()) {
                                "Starting position"
                            } else {
                                state.sanMoves.joinToString(" ")
                            },
                            style = LokeType.MonoSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        state.nodes.drop(1).forEach { node ->
                            MoveTreeRow(
                                node = node,
                                selected = node.id == state.currentNodeId,
                                onClick = { onGoToNode(node.id) },
                            )
                        }
                    }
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
                    label = "Eval",
                    active = state.showEvaluation,
                    icon = if (state.showEvaluation) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                    onClick = onToggleEvaluation,
                    modifier = Modifier.weight(1f),
                )
                AnalysisToggle(
                    label = if (state.isAnalyzing) "Working" else "Analyse",
                    active = state.isAnalyzing,
                    icon = Icons.Filled.PlayArrow,
                    onClick = onAnalyzePosition,
                    enabled = !state.isAnalyzing,
                    modifier = Modifier.weight(1f),
                )
            }

            if (engineExpanded) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = LokeControlDefaults.border(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(LokeSpacing.Lg),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LokeSectionLabel(text = "Engine lines")
                            Text(
                                text = state.depth?.let { "Depth $it" } ?: "Idle",
                                style = LokeType.MonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = state.principalVariation.ifBlank {
                                if (state.isAnalyzing) "Evaluating the position…" else "No engine line yet."
                            },
                            style = LokeType.MonoSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        state.engineMessage?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LokeIconButton(
                    icon = Icons.Filled.Menu,
                    contentDescription = "Analysis menu",
                    onClick = { menuExpanded = true },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                )
                LokeIconButton(
                    icon = Icons.Filled.UnfoldMore,
                    contentDescription = if (engineExpanded) "Hide engine lines" else "Show engine lines",
                    onClick = { engineExpanded = !engineExpanded },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                )
                LokeTonalButton(
                    text = if (state.showEvaluation) {
                        "Stockfish ${state.depth?.let { "d$it" } ?: ""}".trim()
                    } else {
                        "Engine off"
                    },
                    onClick = onToggleEvaluation,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                LokeIconButton(
                    icon = Icons.Filled.ChevronLeft,
                    contentDescription = "Previous move",
                    onClick = onBackMove,
                    enabled = state.canGoBack,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                )
                LokeIconButton(
                    icon = Icons.Filled.ChevronRight,
                    contentDescription = "Next move",
                    onClick = onForwardMove,
                    enabled = state.canGoForward,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                )
            }

            LokeTonalButton(
                text = if (state.hasLoadedGame) "Reload last game" else "Load last game",
                onClick = onRefresh,
                leadingIcon = Icons.Filled.Refresh,
                modifier = Modifier.fillMaxWidth(),
            )

            state.errorMessage?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (showVariantPicker) {
        VariantPickerDialog(
            selectedVariant = state.variant,
            onSelect = { variant ->
                showVariantPicker = false
                onSelectVariant(variant)
            },
            onDismiss = { showVariantPicker = false },
            variants = ChessVariant.entries.filter { !it.isCustomRulesVariant },
        )
    }

    if (showImportDialog) {
        ImportDialog(
            onImportPgn = { text ->
                showImportDialog = false
                onImportPgn(text)
            },
            onImportFen = { text ->
                showImportDialog = false
                onImportFen(text)
            },
            onDismiss = { showImportDialog = false },
        )
    }

    if (state.showExportDialog) {
        ExportDialog(
            pgn = state.exportPgnText,
            fen = state.exportFenText,
            onDismiss = onDismissExport,
        )
    }

    state.pendingPromotion?.let { pending ->
        PromotionDialog(
            side = state.position?.turn ?: com.lokeachess.core.rust.ChessSide.WHITE,
            onSelect = onChoosePromotion,
            onDismiss = onCancelPromotion,
        )
    }
}

@Composable
private fun OpeningExplorerPanel(
    state: AnalysisUiState,
    onPlayUci: (String) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = LokeControlDefaults.border(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Lg),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.openingName ?: "Opening explorer",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (state.variant == ChessVariant.STANDARD) {
                            "Bundled chess_openings.db · offline"
                        } else {
                            "Standard opening book · ${state.variant.displayName} games use the move tree"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.openingEco?.let {
                    Text(
                        text = it,
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.openingLoading) {
                LokeLoadingState(message = "Reading the opening book…")
            } else if (state.openingContinuations.isEmpty()) {
                Text(
                    text = "No bundled continuation is stored for this position.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                state.openingContinuations.forEach { continuation ->
                    Surface(
                        onClick = { onPlayUci(continuation.uci) },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = LokeControlDefaults.border(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = LokeSpacing.Md, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
                        ) {
                            Text(
                                text = continuation.label,
                                style = LokeType.MonoMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = continuation.openingName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = continuation.eco,
                                style = LokeType.MonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VariantButton(
    variant: ChessVariant,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        border = LokeControlDefaults.border(),
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.heightIn(min = 56.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LichessGlyphIcon(
                glyph = variant.lichessGlyph(),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                fontSize = 22,
            )
            Text(
                text = variant.displayName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MoveTreeRow(
    node: AnalysisNode,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        border = LokeControlDefaults.border(),
        shape = MaterialTheme.shapes.small,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        } else {
            Color.Transparent
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = ((node.depth - 1).coerceAtLeast(0) * 12).dp)
            .heightIn(min = 56.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (node.ply % 2 == 1) "${(node.ply + 1) / 2}." else "${(node.ply + 1) / 2}...",
                style = LokeType.MonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(34.dp),
            )
            Text(
                text = node.san ?: node.uci.orEmpty(),
                style = LokeType.MonoMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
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
        color = if (active) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentColor = if (active) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        modifier = modifier.heightIn(min = 56.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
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
private fun EvaluationBar(
    whiteFraction: Float,
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .width(32.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, PillShape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(whiteFraction.coerceIn(0f, 1f))
                .align(Alignment.BottomCenter)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        )
        Text(
            text = label,
            style = LokeType.MonoSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(2.dp),
        )
    }
}

@Composable
private fun ImportDialog(
    onImportPgn: (String) -> Unit,
    onImportFen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pgn by remember { mutableStateOf("") }
    var fen by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Load position", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = pgn,
                    onValueChange = { pgn = it },
                    label = { Text("PGN") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                LokePrimaryButton(
                    text = "Import PGN",
                    onClick = { onImportPgn(pgn) },
                    enabled = pgn.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = fen,
                    onValueChange = { fen = it },
                    label = { Text("FEN") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                LokePrimaryButton(
                    text = "Import FEN",
                    onClick = { onImportFen(fen) },
                    enabled = fen.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 56.dp)) { Text("Close") }
        },
    )
}

@Composable
private fun ExportDialog(
    pgn: String,
    fen: String,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export analysis", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LokeSectionLabel(text = "PGN")
                SelectionContainer {
                    Text(
                        text = pgn,
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                LokeSectionLabel(text = "FEN")
                SelectionContainer {
                    Text(
                        text = fen,
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    clipboard.setText(AnnotatedString(pgn.ifBlank { fen }))
                    onDismiss()
                },
            ) { Text("Copy PGN") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 56.dp)) { Text("Close") }
        },
    )
}
