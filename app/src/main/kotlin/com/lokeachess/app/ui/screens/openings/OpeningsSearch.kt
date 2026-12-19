package com.lokeachess.app.ui.screens.openings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.lokeachess.core.chess.catalog.OpeningSummary
import com.lokeachess.core.designsystem.components.LokeEmptyState
import com.lokeachess.core.designsystem.components.LokeErrorState
import com.lokeachess.core.designsystem.components.LokeLoadingState
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing

/**
 * The search side of the explorer. The field is debounced in the view model, so typing runs one
 * SQLite query per pause rather than one per character.
 */
internal fun LazyListScope.searchSection(
    query: String,
    results: List<OpeningSummary>,
    loading: Boolean,
    exhausted: Boolean,
    ran: Boolean,
    error: String?,
    totalOpenings: Int,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenOpening: (OpeningSummary) -> Unit,
    onRetry: () -> Unit,
) {
    item(key = "search-field") {
        SearchField(
            query = query,
            totalOpenings = totalOpenings,
            onQueryChange = onQueryChange,
            onSubmit = onSubmit,
        )
    }

    if (error != null) {
        item(key = "search-error") {
            LokeErrorState(
                title = "Search failed",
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

    when {
        query.isBlank() -> item(key = "search-hint") {
            LokeEmptyState(
                title = "Find an opening",
                message = "Search by name or part of a name (\"najdorf\"), by family " +
                    "(\"sicilian\"), or by ECO code (\"B90\"). Accents and punctuation are " +
                    "optional.",
            )
        }

        loading && results.isEmpty() -> item(key = "search-loading") {
            LokeLoadingState(message = "Searching the bundled book…")
        }

        ran && results.isEmpty() -> item(key = "search-empty") {
            LokeEmptyState(
                title = "No openings match \"$query\"",
                message = "Try a shorter fragment, another spelling, or an ECO code such as B90.",
            )
        }

        else -> {
            item(key = "search-count") {
                LokeSectionLabel(
                    text = if (results.size == 1) "1 opening" else "${results.size} openings",
                )
            }
            items(results, key = { "search-${it.id}" }) { opening ->
                OpeningRow(
                    summary = opening,
                    onClick = { onOpenOpening(opening) },
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
            item(key = "search-footer") {
                PageFooter(
                    loading = loading && results.isNotEmpty(),
                    exhausted = exhausted,
                    onLoadMore = onLoadMore,
                    endLabel = "All matches are listed.",
                )
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    totalOpenings: Int,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        leadingIcon = {
            Icon(imageVector = Icons.Filled.Search, contentDescription = null)
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.padding(LokeSpacing.Xs),
                ) {
                    Icon(imageVector = Icons.Filled.Close, contentDescription = "Clear search")
                }
            }
        },
        placeholder = {
            Text(
                if (totalOpenings > 0) "Search $totalOpenings openings" else "Search openings",
            )
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = {
                keyboard?.hide()
                onSubmit()
            },
        ),
    )
}
