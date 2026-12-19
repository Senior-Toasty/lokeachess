package com.lokeachess.app.ui.screens.openings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.app.data.LocalAppPreferences
import com.lokeachess.app.ui.components.ChessBoard
import com.lokeachess.app.ui.components.uciSquares
import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeErrorState
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.app.ui.components.LokeMessageBanner
import com.lokeachess.core.designsystem.components.LokeSurfaceCard
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType

/**
 * One opening, with its line replayed onto a board. The board is only drawn when the stored
 * moves reached the position the row records, so a broken row shows the problem instead of a
 * position that is not the opening's.
 */
@Composable
fun OpeningDetailScreen(
    detail: OpeningDetailUi,
    flipped: Boolean,
    onBack: () -> Unit,
    onFlip: () -> Unit,
    onOpenOpening: (OpeningSummary) -> Unit,
    onExplore: (OpeningSummary) -> Unit,
    onSaveToRepertoire: (() -> Unit)? = null,
    saveMessage: String? = null,
    onDismissSaveMessage: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val preferences = LocalAppPreferences.current
    val summary = detail.summary
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = LokeSpacing.PageMargin,
            end = LokeSpacing.PageMargin,
            top = LokeSpacing.Lg,
            bottom = LokeSpacing.BottomBarClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
    ) {
        item(key = "detail-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                LokeIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to the explorer",
                    onClick = onBack,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                )
                Text(
                    text = "Opening",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                LokeBadge(text = summary.eco, containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            }
        }

        item(key = "detail-title") {
            Column(verticalArrangement = Arrangement.spacedBy(LokeSpacing.Xs)) {
                Text(
                    text = summary.name,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${summary.family} · ${summary.variationLabel}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (detail.error != null) {
            item(key = "detail-error") {
                LokeErrorState(title = "This opening could not be shown", message = detail.error)
            }
        }

        if (detail.loading) {
            item(key = "detail-loading") {
                LokeLoadingState(message = "Replaying the opening…")
            }
            return@LazyColumn
        }

        if (detail.validated && detail.position != null) {
            item(key = "detail-board") {
                Column(verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
                    ChessBoard(
                        pieces = detail.position.pieces,
                        onSquareClick = {},
                        enabled = false,
                        flipped = flipped,
                        lastMoveSquares = summary.uciMoves.lastOrNull()?.let(::uciSquares).orEmpty(),
                        showCoordinates = preferences.showCoordinates,
                        highlightLegalMoves = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        LokeIconButton(
                            icon = Icons.Filled.SwapVert,
                            contentDescription = "Flip board",
                            onClick = onFlip,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        )
                    }
                }
            }
        }

        saveMessage?.let { message ->
            item(key = "detail-save-message") {
                LokeMessageBanner(text = message, onDismiss = onDismissSaveMessage)
            }
        }

        item(key = "detail-meta") {
            LokeSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                MetaRow(label = "ECO", value = summary.eco)
                MetaRow(label = "Family", value = summary.family)
                MetaRow(label = "Variation", value = summary.variationLabel)
                MetaRow(
                    label = "Moves",
                    value = "${summary.moveCount} " +
                        if (summary.moveCount == 1) "move" else "moves",
                )
            }
        }

        item(key = "detail-moves") {
            LokeSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                LokeSectionLabel(text = "Move sequence")
                Text(
                    text = detail.sanLine.ifBlank { summary.pgn.ifBlank { "No moves stored." } },
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        item(key = "detail-explore") {
            if (onSaveToRepertoire == null) {
                LokePrimaryButton(
                    text = "Explore this line",
                    onClick = { onExplore(summary) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
                    LokeTonalButton(
                        text = "Save to repertoire",
                        onClick = onSaveToRepertoire,
                        modifier = Modifier.weight(1f),
                    )
                    LokePrimaryButton(
                        text = "Explore",
                        onClick = { onExplore(summary) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "detail-parent-label") {
            LokeSectionLabel(text = "Parent opening")
        }

        item(key = "detail-parent") {
            val parent = detail.parent
            if (parent == null) {
                Text(
                    text = if (summary.plies <= 1) {
                        "Starts from the initial position."
                    } else {
                        "The book stores no shorter line that leads here."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                OpeningRow(
                    title = parent.name,
                    subtitle = "${parent.variationLabel} · ${parent.moveCount} moves",
                    eco = parent.eco,
                    onClick = { onOpenOpening(parent) },
                )
            }
        }

        item(key = "detail-variations-label") {
            LokeSectionLabel(
                text = if (detail.variations.isEmpty()) {
                    "Related variations"
                } else {
                    "Related variations (${detail.variations.size})"
                },
            )
        }

        if (detail.variations.isEmpty()) {
            item(key = "detail-variations-empty") {
                Text(
                    text = "No stored variation continues from this position.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = LokeSpacing.Sm),
                )
            }
        } else {
            items(detail.variations, key = { "variation-${it.id}" }) { variation ->
                OpeningRow(
                    title = variation.name,
                    subtitle = "${variation.variationLabel} · ${variation.moveCount} moves",
                    eco = variation.eco,
                    onClick = { onOpenOpening(variation) },
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
    }
}
