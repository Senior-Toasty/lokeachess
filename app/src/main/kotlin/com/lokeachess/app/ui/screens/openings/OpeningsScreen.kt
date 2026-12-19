package com.lokeachess.app.ui.screens.openings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.core.chess.catalog.OpeningFamilySummary
import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeErrorState
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokeSegmentedPills
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LocalLokeTints

private val sections = listOf("Browse", "Search", "Position")

/**
 * The offline opening explorer: browse the catalogue by ECO volume and family, search it, or
 * walk the board and see which openings reach the position. The detail view sits on top of the
 * list, so the system back button unwinds it before it leaves the screen.
 */
@Composable
fun OpeningsScreen(
    state: OpeningsUiState,
    onBack: () -> Unit,
    onNavigateBack: () -> Unit,
    onSection: (OpeningsSection) -> Unit,
    onSelectVolume: (String?) -> Unit,
    onOpenFamily: (OpeningFamilySummary) -> Unit,
    onCloseFamily: () -> Unit,
    onLoadMoreFamilies: () -> Unit,
    onLoadMoreFamilyOpenings: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onLoadMoreSearch: () -> Unit,
    onOpenOpening: (OpeningSummary) -> Unit,
    onExploreOpening: (OpeningSummary) -> Unit,
    onSelectContinuation: (OpeningContinuation) -> Unit,
    onStepBack: () -> Unit,
    onStepForward: () -> Unit,
    onReset: () -> Unit,
    onFlip: () -> Unit,
    onPreviewMove: (String?) -> Unit,
    onSquareClick: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenSaveDialog: () -> Unit = {},
    onDismissSaveDialog: () -> Unit = {},
    onSaveToRepertoire: (Long) -> Unit = {},
    onDismissSaveMessage: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = state.canNavigateBack) { onNavigateBack() }

    val detail = state.detail
    if (detail != null) {
        ScreenSurface(modifier = modifier) {
            OpeningDetailScreen(
                detail = detail,
                flipped = state.flipped,
                onBack = onNavigateBack,
                onFlip = onFlip,
                onOpenOpening = onOpenOpening,
                onExplore = onExploreOpening,
                onSaveToRepertoire = onOpenSaveDialog,
                saveMessage = state.saveMessage,
                onDismissSaveMessage = onDismissSaveMessage,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter),
            )
        }
        state.saveDialog?.let { dialog ->
            SaveToRepertoireDialog(
                dialog = dialog,
                onDismiss = onDismissSaveDialog,
                onSave = onSaveToRepertoire,
            )
        }
        return
    }

    ScreenSurface(modifier = modifier) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(
                start = LokeSpacing.PageMargin,
                end = LokeSpacing.PageMargin,
                top = LokeSpacing.Lg,
                bottom = LokeSpacing.BottomBarClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            item(key = "header") {
                ExplorerHeader(
                    state = state,
                    onBack = if (state.openFamily == null) onBack else onCloseFamily,
                )
            }

            if (state.isLoading) {
                item(key = "loading") {
                    LokeLoadingState(message = "Reading the bundled opening book…")
                }
                return@LazyColumn
            }

            if (state.loadError != null) {
                item(key = "load-error") {
                    LokeErrorState(
                        title = "The opening book could not be read",
                        message = state.loadError,
                        action = {
                            LokeTonalButton(
                                text = "Try again",
                                onClick = onRetry,
                                leadingIcon = Icons.Filled.Refresh,
                            )
                        },
                    )
                }
                return@LazyColumn
            }

            item(key = "sections") {
                LokeSegmentedPills(
                    options = sections,
                    selectedIndex = state.section.ordinal,
                    onSelect = { index -> onSection(OpeningsSection.entries[index]) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            when (state.section) {
                OpeningsSection.BROWSE -> browseSection(
                    volumes = state.volumes,
                    selectedVolume = state.selectedVolume,
                    families = state.families,
                    familiesLoading = state.familiesLoading,
                    familiesExhausted = state.familiesExhausted,
                    openFamily = state.openFamily,
                    familyOpenings = state.familyOpenings,
                    familyOpeningsLoading = state.familyOpeningsLoading,
                    familyOpeningsExhausted = state.familyOpeningsExhausted,
                    familyError = state.familyError,
                    onSelectVolume = onSelectVolume,
                    onOpenFamily = onOpenFamily,
                    onCloseFamily = onCloseFamily,
                    onLoadMoreFamilies = onLoadMoreFamilies,
                    onLoadMoreFamilyOpenings = onLoadMoreFamilyOpenings,
                    onOpenOpening = onOpenOpening,
                    onRetry = onRetry,
                )

                OpeningsSection.SEARCH -> searchSection(
                    query = state.query,
                    results = state.searchResults,
                    loading = state.searchLoading,
                    exhausted = state.searchExhausted,
                    ran = state.searchRan,
                    error = state.searchError,
                    totalOpenings = state.volumes.sumOf { it.openingCount },
                    onQueryChange = onQueryChange,
                    onSubmit = onSubmitSearch,
                    onLoadMore = onLoadMoreSearch,
                    onOpenOpening = onOpenOpening,
                    onRetry = onRetry,
                )

                OpeningsSection.POSITION -> positionSection(
                    state = state,
                    onSquareClick = onSquareClick,
                    onSelectContinuation = onSelectContinuation,
                    onStepBack = onStepBack,
                    onStepForward = onStepForward,
                    onReset = onReset,
                    onFlip = onFlip,
                    onPreviewMove = onPreviewMove,
                    onOpenOpening = onOpenOpening,
                )
            }
        }
    }
}

@Composable
private fun ExplorerHeader(state: OpeningsUiState, onBack: () -> Unit) {
    val tints = LocalLokeTints.current
    val family = state.openFamily
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
    ) {
        LokeIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = if (family == null) "Back" else "Back to families",
            onClick = onBack,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = family?.family ?: "Openings",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
            )
            if (family != null) {
                Text(
                    text = "${family.eco} · ${family.openingCount} openings",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (family == null) {
            val total = state.volumes.sumOf { it.openingCount }
            if (total > 0) {
                LokeBadge(
                    text = total.toString(),
                    containerColor = tints.washMint,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
