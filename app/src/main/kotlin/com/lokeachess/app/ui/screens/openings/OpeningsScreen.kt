package com.lokeachess.app.ui.screens.openings

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.data.openings.ExplorerDatabase
import com.lokeachess.app.data.openings.ExplorerFilters
import com.lokeachess.app.data.openings.ExplorerSpeed
import com.lokeachess.app.ui.components.BoardArrow
import com.lokeachess.app.ui.components.ChessBoard
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.app.ui.components.uciSquares
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeSegmentedPills
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.designsystem.theme.PillShape
import kotlin.math.roundToInt

@Composable
fun OpeningsScreen(
    state: OpeningsUiState,
    onBack: () -> Unit,
    onSelectMove: (ExplorerMoveRow) -> Unit,
    onSelectContinuation: (OpeningContinuation) -> Unit,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onReset: () -> Unit,
    onFlip: () -> Unit,
    onSelectDatabase: (ExplorerDatabase) -> Unit,
    onToggleSpeed: (ExplorerSpeed) -> Unit,
    onToggleRating: (Int) -> Unit,
    onPreviewMove: (String?) -> Unit,
    onTokenDraft: (String) -> Unit,
    onSaveToken: () -> Unit,
    onClearToken: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preferences = LocalAppPreferences.current
    val tints = LocalLokeTints.current
    val uriHandler = LocalUriHandler.current
    val position = state.position
    val previewUci = state.previewUci?.takeIf { it.length >= 4 }
    val previewArrow = previewUci?.let {
        BoardArrow(
            from = it.take(2),
            to = it.substring(2, 4),
            color = com.lokeachess.app.ui.components.LichessShapeColors.Green,
        )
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
                LokeIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    size = 36,
                )
                Text(
                    text = "Openings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                LokeBadge(
                    text = "${state.lineUci.size} plies",
                    containerColor = tints.washMint,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }

            if (state.isLoading) {
                LokeLoadingState(message = "Replaying the line…")
                return@Column
            }
            if (position == null) {
                Text(
                    text = state.errorMessage ?: "This line could not be replayed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                return@Column
            }

            ChessBoard(
                pieces = position.pieces,
                onSquareClick = {},
                enabled = false,
                flipped = state.flipped,
                lastMoveSquares = state.lineUci.lastOrNull()?.let(::uciSquares).orEmpty(),
                showCoordinates = preferences.showCoordinates,
                highlightLegalMoves = false,
                arrows = listOfNotNull(previewArrow),
                modifier = Modifier.fillMaxWidth(),
            )

            Surface(
                shape = MaterialTheme.shapes.large,
                color = tints.washLilac,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = LokeSpacing.Lg, vertical = LokeSpacing.Md),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.openingName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        state.openingEco?.let {
                            Text(
                                text = it,
                                style = LokeType.MonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        text = state.lineSan.ifBlank { "Choose a first move below." },
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val localOpening = state.localOpening
                    if (localOpening != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Bundled book · ${localOpening.uciMoves.size} moves",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "${state.localContinuations.size} continuations",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = localOpening.pgn,
                            style = LokeType.MonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (state.lineUci.isNotEmpty()) {
                        Text(
                            text = "Not in the bundled opening catalog.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LokeIconButton(
                    icon = Icons.Filled.SwapVert,
                    contentDescription = "Flip board",
                    onClick = onFlip,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    size = 40,
                )
                LokeTonalButton(
                    text = "Back",
                    onClick = onStepBack,
                    enabled = state.canGoBack,
                    modifier = Modifier.weight(1f),
                    leadingIcon = Icons.Filled.ChevronLeft,
                )
                LokeTonalButton(
                    text = "Next",
                    onClick = onStepForward,
                    enabled = state.canGoForward,
                    modifier = Modifier.weight(1f),
                    leadingIcon = Icons.Filled.ChevronRight,
                )
                LokeIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "Reset line",
                    onClick = onReset,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    size = 40,
                    enabled = state.lineUci.isNotEmpty(),
                )
            }

            LokeSegmentedPills(
                options = ExplorerDatabase.entries.map { it.label },
                selectedIndex = ExplorerDatabase.entries.indexOf(state.database),
                onSelect = { onSelectDatabase(ExplorerDatabase.entries[it]) },
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.database == ExplorerDatabase.LICHESS) {
                FilterRow(
                    label = "Speed",
                    options = ExplorerSpeed.entries.map { it to it.label },
                    selected = { it in state.speeds },
                    onToggle = { onToggleSpeed(it) },
                )
                FilterRow(
                    label = "Rating",
                    options = ExplorerFilters.RATING_GROUPS.map { it to ratingLabel(it) },
                    selected = { it in state.ratings },
                    onToggle = { onToggleRating(it) },
                )
            }

            ExplorerStatsCard(
                state = state,
                onSelectMove = onSelectMove,
                onPreviewMove = onPreviewMove,
                onRefresh = onRefresh,
            )

            if (state.stats == null && state.localContinuations.isNotEmpty()) {
                LocalCatalogCard(
                    continuations = state.localContinuations,
                    onSelect = onSelectContinuation,
                    onPreview = onPreviewMove,
                )
            }

            if (state.topGames.isNotEmpty()) {
                TopGamesCard(
                    games = state.topGames,
                    onOpen = { game ->
                        val url = if (game.url.startsWith("http")) game.url else "https://lichess.org${game.url}"
                        runCatching { uriHandler.openUri(url) }
                    },
                )
            }

            TokenCard(
                state = state,
                onTokenDraft = onTokenDraft,
                onSaveToken = onSaveToken,
                onClearToken = onClearToken,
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
}

@Composable
private fun ExplorerStatsCard(
    state: OpeningsUiState,
    onSelectMove: (ExplorerMoveRow) -> Unit,
    onPreviewMove: (String?) -> Unit,
    onRefresh: () -> Unit,
) {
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LokeSectionLabel(text = "Opening statistics")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.totalGames > 0) {
                        Text(
                            text = "${formatCount(state.totalGames)} games",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LokeIconButton(
                        icon = Icons.Filled.Refresh,
                        contentDescription = "Refresh statistics",
                        onClick = onRefresh,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        size = 30,
                    )
                }
            }
            when {
                !state.tokenConfigured -> {
                    Text(
                        text = "Online statistics are unavailable without a Lichess token. The local opening catalog is still usable below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.isOnlineLoading -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "Loading ${state.database.label} statistics…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.onlineError != null -> {
                    Text(
                        text = state.onlineError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(onClick = onRefresh) { Text("Retry") }
                }
                state.stats == null || state.rows.isEmpty() -> {
                    Text(
                        text = "No games found for this position and filter.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    StatsHeader()
                    state.rows.forEach { row ->
                        ExplorerMoveRowView(
                            row = row,
                            onClick = { onSelectMove(row) },
                            onPreview = onPreviewMove,
                        )
                    }
                    StatsTotalRow(state.stats)
                }
            }
        }
    }
}

@Composable
private fun StatsHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Move", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(64.dp))
        Text(
            "Games and %",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.weight(1f),
        )
        Text(
            "White / Draw / Black",
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.End,
            modifier = Modifier.width(150.dp),
        )
    }
}

@Composable
private fun ExplorerMoveRowView(
    row: ExplorerMoveRow,
    onClick: () -> Unit,
    onPreview: (String?) -> Unit,
) {
    val white = MaterialTheme.colorScheme.surfaceContainerLowest
    val draw = MaterialTheme.colorScheme.outlineVariant
    val black = MaterialTheme.colorScheme.onSurface
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(row.uci) {
                detectTapGestures(
                    onPress = {
                        onPreview(row.uci)
                        tryAwaitRelease()
                        onPreview(null)
                    },
                    onTap = { onClick() },
                )
            }
            .padding(vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = row.san,
                style = LokeType.MonoMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(64.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${formatCount(row.total)} · ${(row.shareOfPosition * 100).roundToInt()}%",
                style = LokeType.MonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            Row(
                modifier = Modifier
                    .width(150.dp)
                    .height(18.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(4.dp)),
            ) {
                Box(
                    modifier = Modifier
                        .weight(row.whiteFraction.coerceAtLeast(0.001f))
                        .height(18.dp)
                        .background(white),
                )
                Box(
                    modifier = Modifier
                        .weight(row.drawFraction.coerceAtLeast(0.001f))
                        .height(18.dp)
                        .background(draw),
                )
                Box(
                    modifier = Modifier
                        .weight(row.blackFraction.coerceAtLeast(0.001f))
                        .height(18.dp)
                        .background(black),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 64.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "W ${(row.whiteFraction * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "D ${(row.drawFraction * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "B ${(row.blackFraction * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            row.openingName?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun StatsTotalRow(stats: com.lokeachess.app.data.openings.ExplorerStats) {
    val total = stats.total
    if (total <= 0) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Total", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
        Text(
            "${formatCount(total)} · 100%",
            style = LokeType.MonoSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            "W ${(stats.white * 100.0 / total).roundToInt()}% · D ${(stats.draws * 100.0 / total).roundToInt()}% · B ${(stats.black * 100.0 / total).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(150.dp),
        )
    }
}

@Composable
private fun <T> FilterRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: (T) -> Boolean,
    onToggle: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LokeSectionLabel(text = label)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { (value, text) ->
                FilterChip(
                    selected = selected(value),
                    onClick = { onToggle(value) },
                    label = { Text(text = text, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                    ),
                )
            }
        }
    }
}

@Composable
private fun LocalCatalogCard(
    continuations: List<OpeningContinuation>,
    onSelect: (OpeningContinuation) -> Unit,
    onPreview: (String?) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LokeSectionLabel(text = "Local catalog")
            Text(
                text = "These moves come from the bundled opening database, not from Lichess.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            continuations.forEach { continuation ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(continuation.uci) {
                            detectTapGestures(
                                onPress = {
                                    onPreview(continuation.uci)
                                    tryAwaitRelease()
                                    onPreview(null)
                                },
                                onTap = { onSelect(continuation) },
                            )
                        }
                        .padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = continuation.label,
                        style = LokeType.MonoMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${continuation.openingName} · ${continuation.eco}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopGamesCard(
    games: List<TopGameRow>,
    onOpen: (TopGameRow) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LokeSectionLabel(text = "Top games")
            games.forEach { game ->
                Surface(
                    onClick = { onOpen(game) },
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${game.whiteName} (${game.whiteRating ?: "?"}) vs ${game.blackName} (${game.blackRating ?: "?"})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(
                                    game.winner?.let { "Result: $it" } ?: "Result: draw",
                                    game.year?.toString(),
                                    game.speed,
                                    game.mode,
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open game on Lichess",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TokenCard(
    state: OpeningsUiState,
    onTokenDraft: (String) -> Unit,
    onSaveToken: () -> Unit,
    onClearToken: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LokeSectionLabel(text = "Lichess token")
            Text(
                text = if (state.tokenConfigured) {
                    "A token is stored encrypted with the Android Keystore. Paste a replacement below, or remove it."
                } else {
                    "Create a personal access token on lichess.org and paste it here. No scopes are required for the opening explorer."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = state.tokenDraft,
                onValueChange = onTokenDraft,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = PillShape,
                visualTransformation = PasswordVisualTransformation(),
                placeholder = { Text("Paste token") },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LokeTonalButton(
                    text = if (state.tokenConfigured) "Replace token" else "Save token",
                    onClick = onSaveToken,
                    enabled = state.tokenDraft.isNotBlank(),
                    modifier = Modifier.weight(1f),
                )
                if (state.tokenConfigured) {
                    LokeTonalButton(
                        text = "Remove",
                        onClick = onClearToken,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            state.tokenStatus?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun ratingLabel(rating: Int): String = when {
    rating == 0 -> "0–999"
    rating == 2500 -> "2500+"
    else -> "$rating–${rating + 199}"
}

private fun formatCount(value: Int): String = when {
    value >= 1_000_000 -> "%.1fM".format(value / 1_000_000.0)
    value >= 10_000 -> "${value / 1000}k"
    value >= 1_000 -> "%.1fk".format(value / 1000.0)
    else -> value.toString()
}
