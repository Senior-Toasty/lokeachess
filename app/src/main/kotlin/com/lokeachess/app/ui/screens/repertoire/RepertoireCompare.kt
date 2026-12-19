package com.lokeachess.app.ui.screens.repertoire

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.app.ui.components.ScreenSurface
import com.lokeachess.core.designsystem.components.LokeClickableSurface
import com.lokeachess.core.designsystem.components.LokeEmptyState
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeSurfaceCard
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints

/**
 * Compares a played game with the repertoire: the deepest saved line it followed, and the first
 * move where it stopped following the book. Read-only; it never touches the game.
 */
@Composable
internal fun RepertoireCompareScreen(
    compare: CompareUi,
    actions: RepertoireActions,
    modifier: Modifier = Modifier,
) {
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
                RepertoireHeader(
                    title = "Compare a game",
                    subtitle = compare.repertoireName,
                    backDescription = "Back to the repertoire",
                    onBack = actions.onNavigateBack,
                )
            }

            compare.result?.let { result ->
                item(key = "result") { CompareResultCard(result) }
            }

            compare.error?.let { error ->
                item(key = "error") {
                    Text(text = error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }

            if (compare.loadingGames) {
                item(key = "loading") { LokeLoadingState(message = "Reading your saved games…") }
                return@LazyColumn
            }

            if (compare.games.isEmpty()) {
                item(key = "empty") {
                    LokeEmptyState(
                        title = "No saved games yet",
                        message = "Play or import a game first, then come back to see where it left your repertoire.",
                    )
                }
                return@LazyColumn
            }

            item(key = "label") { LokeSectionLabel(text = "Saved games") }
            items(compare.games, key = { it.gameId }) { game ->
                LokeClickableSurface(
                    onClick = { actions.onCompareGame(game.gameId) },
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(LokeSpacing.Lg),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = listOf(game.whitePlayerName, game.blackPlayerName)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" vs ")
                                    .ifBlank { "Saved game" },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${game.currentPly} plies · ${game.status.name.lowercase().replace('_', ' ')}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompareResultCard(result: CompareResultUi) {
    val tints = LocalLokeTints.current
    val comparison = result.comparison
    LokeSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = if (comparison.stayedInRepertoire) tints.washMint else tints.washButter,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
            Icon(
                imageVector = if (comparison.stayedInRepertoire) Icons.Filled.CheckCircle else Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = result.gameLabel,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = if (comparison.stayedInRepertoire) {
                "The whole game stayed inside this repertoire."
            } else {
                val prepared = comparison.matchedPlies
                val moves = if (prepared == 1) "move" else "moves"
                "The game left the repertoire after $prepared prepared $moves" +
                    (result.playedSan?.let { ", when $it was played" } ?: "") + "."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = LokeSpacing.Sm),
        )
        comparison.matchedEntry?.let { entry ->
            Text(
                text = "Deepest saved line followed: ${entry.name} (${entry.moveCount} moves).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = LokeSpacing.Xs),
            )
        }
        if (result.preparedSan.isNotEmpty()) {
            Text(
                text = "You had prepared ${result.preparedSan.joinToString(", ")} there.",
                style = LokeType.MonoSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = LokeSpacing.Xs),
            )
        }
    }
}
