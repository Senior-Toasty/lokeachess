package com.lokeachess.app.ui.screens.openings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.core.chess.catalog.EcoVolumeSummary
import com.lokeachess.core.chess.catalog.OpeningFamilySummary
import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.designsystem.components.LokeEmptyState
import com.lokeachess.core.designsystem.components.LokeErrorState
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokePillChip
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing

/**
 * The catalogue side of the explorer: ECO volumes on top, then the families they contain, then
 * the openings of the family that was opened. Everything comes from the database; nothing here
 * knows an opening name.
 */
internal fun LazyListScope.browseSection(
    volumes: List<EcoVolumeSummary>,
    selectedVolume: String?,
    families: List<OpeningFamilySummary>,
    familiesLoading: Boolean,
    familiesExhausted: Boolean,
    openFamily: OpeningFamilySummary?,
    familyOpenings: List<OpeningSummary>,
    familyOpeningsLoading: Boolean,
    familyOpeningsExhausted: Boolean,
    familyError: String?,
    onSelectVolume: (String?) -> Unit,
    onOpenFamily: (OpeningFamilySummary) -> Unit,
    onCloseFamily: () -> Unit,
    onLoadMoreFamilies: () -> Unit,
    onLoadMoreFamilyOpenings: () -> Unit,
    onOpenOpening: (OpeningSummary) -> Unit,
    onRetry: () -> Unit,
) {
    if (openFamily != null) {
        familySection(
            family = openFamily,
            openings = familyOpenings,
            loading = familyOpeningsLoading,
            exhausted = familyOpeningsExhausted,
            error = familyError,
            onClose = onCloseFamily,
            onLoadMore = onLoadMoreFamilyOpenings,
            onOpenOpening = onOpenOpening,
            onRetry = onRetry,
        )
        return
    }

    item(key = "volumes") {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            contentPadding = PaddingValues(vertical = LokeSpacing.Xs),
        ) {
            item(key = "volume-all") {
                LokePillChip(
                    text = "All",
                    selected = selectedVolume == null,
                    onClick = { onSelectVolume(null) },
                )
            }
            items(volumes, key = { it.volume }) { volume ->
                LokePillChip(
                    text = volume.volume,
                    selected = selectedVolume == volume.volume,
                    onClick = { onSelectVolume(volume.volume) },
                    mono = true,
                )
            }
        }
    }

    item(key = "volume-summary") {
        val summary = volumes.firstOrNull { it.volume == selectedVolume }
        Text(
            text = when {
                selectedVolume == null ->
                    "${volumes.sumOf { it.openingCount }} openings in " +
                        "${volumes.sumOf { it.familyCount }} families"
                summary == null -> "ECO $selectedVolume"
                else -> "ECO $selectedVolume · ${summary.openingCount} openings in " +
                    "${summary.familyCount} families"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    item(key = "families-label") {
        LokeSectionLabel(text = "Families")
    }

    items(families, key = { "family-${it.family}" }) { family ->
        FamilyRow(family = family, onClick = { onOpenFamily(family) })
    }

    if (families.isEmpty() && familiesLoading) {
        item(key = "families-loading") { LokeLoadingState(message = "Reading the opening families…") }
    }
    if (families.isEmpty() && !familiesLoading) {
        item(key = "families-empty") {
            LokeEmptyState(
                title = "No families here",
                message = "This ECO volume holds no families in the bundled book.",
            )
        }
    }

    item(key = "families-footer") {
        PageFooter(
            loading = familiesLoading && families.isNotEmpty(),
            exhausted = familiesExhausted,
            onLoadMore = onLoadMoreFamilies,
            endLabel = "All ${families.size} families are listed.",
        )
    }
}

private fun LazyListScope.familySection(
    family: OpeningFamilySummary,
    openings: List<OpeningSummary>,
    loading: Boolean,
    exhausted: Boolean,
    error: String?,
    onClose: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenOpening: (OpeningSummary) -> Unit,
    onRetry: () -> Unit,
) {
    item(key = "family-header") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            LokeTonalButton(
                text = "Families",
                onClick = onClose,
                leadingIcon = Icons.AutoMirrored.Filled.ArrowBack,
            )
        }
    }

    item(key = "family-title") {
        Text(
            text = family.family,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }

    item(key = "family-meta") {
        Text(
            text = "${family.eco} · ${family.openingCount} openings · " +
                "${family.variationCount} variations",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (error != null) {
        item(key = "family-error") {
            LokeErrorState(
                title = "Could not load this family",
                message = error,
                action = {
                    LokeTonalButton(
                        text = "Try again",
                        onClick = onRetry,
                        leadingIcon = Icons.Filled.Refresh,
                    )
                },
            )
        }
        return
    }

    items(openings, key = { "family-opening-${it.id}" }) { opening ->
        OpeningRow(
            summary = opening,
            onClick = { onOpenOpening(opening) },
            showFamily = false,
            modifier = Modifier.padding(bottom = 2.dp),
        )
    }

    if (openings.isEmpty() && loading) {
        item(key = "family-loading") { LokeLoadingState(message = "Reading this family…") }
    }

    item(key = "family-footer") {
        PageFooter(
            loading = loading && openings.isNotEmpty(),
            exhausted = exhausted,
            onLoadMore = onLoadMore,
            endLabel = "All ${openings.size} openings in this family are listed.",
        )
    }
}
