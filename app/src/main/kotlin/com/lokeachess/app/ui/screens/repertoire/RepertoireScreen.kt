package com.lokeachess.app.ui.screens.repertoire

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.lokeachess.core.chess.repertoire.RepertoireColor
import com.lokeachess.core.chess.repertoire.StudyState

/**
 * Everything the repertoire screens can ask for. One object instead of forty parameters keeps
 * the call site in the navigation host readable and every screen's signature short.
 */
class RepertoireActions(
    val onBack: () -> Unit = {},
    val onNavigateBack: () -> Unit = {},
    val onDismissMessage: () -> Unit = {},
    val onRetry: () -> Unit = {},
    // Overview
    val onOpenRepertoire: (Long) -> Unit = {},
    val onSetDefault: (Long) -> Unit = {},
    val onCreateRepertoire: () -> Unit = {},
    // Detail
    val onEditRepertoire: () -> Unit = {},
    val onDeleteRepertoire: () -> Unit = {},
    val onFilterQuery: (String) -> Unit = {},
    val onToggleFavourites: () -> Unit = {},
    val onSelectLabel: (String?) -> Unit = {},
    val onSelectState: (StudyState?) -> Unit = {},
    val onToggleFavourite: (Long) -> Unit = {},
    val onOpenDeleteEntry: (Long) -> Unit = {},
    val onOpenMoveEntry: (Long) -> Unit = {},
    val onOpenReview: (Long) -> Unit = {},
    // Review
    val onReviewBack: () -> Unit = {},
    val onReviewForward: () -> Unit = {},
    val onReviewReset: () -> Unit = {},
    val onReviewFlip: () -> Unit = {},
    val onReviewSquareClick: (String) -> Unit = {},
    val onReviewNotes: (String) -> Unit = {},
    val onReviewLabels: (String) -> Unit = {},
    val onSaveReview: () -> Unit = {},
    val onSetStudyState: (Long, StudyState) -> Unit = { _, _ -> },
    // Editor
    val onOpenEditor: () -> Unit = {},
    val onEditorName: (String) -> Unit = {},
    val onEditorNotes: (String) -> Unit = {},
    val onEditorLabels: (String) -> Unit = {},
    val onEditorFen: (String) -> Unit = {},
    val onApplyFen: () -> Unit = {},
    val onEditorBack: () -> Unit = {},
    val onEditorRedo: () -> Unit = {},
    val onEditorReset: () -> Unit = {},
    val onEditorFlip: () -> Unit = {},
    val onEditorSquareClick: (String) -> Unit = {},
    val onSaveLine: () -> Unit = {},
    // Comparison
    val onOpenCompare: () -> Unit = {},
    val onCompareGame: (String) -> Unit = {},
    // Dialogs
    val onDismissDialog: () -> Unit = {},
    val onCreate: (String, RepertoireColor, String, String) -> Unit = { _, _, _, _ -> },
    val onUpdate: (String, String, String) -> Unit = { _, _, _ -> },
    val onConfirmDeleteRepertoire: () -> Unit = {},
    val onConfirmDeleteEntry: () -> Unit = {},
    val onMoveEntry: (Long) -> Unit = {},
)

/**
 * The repertoire feature's entry point: the overview, one repertoire, a saved line on the board,
 * the custom line editor and the game comparison, plus the dialogs they open.
 */
@Composable
fun RepertoireScreen(
    state: RepertoireUiState,
    actions: RepertoireActions,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = state.canNavigateBack) { actions.onNavigateBack() }

    val editor = state.editor
    val review = state.review
    val compare = state.compare
    val detail = state.detail
    when {
        editor != null -> LineEditorScreen(editor = editor, actions = actions, modifier = modifier)
        review != null -> RepertoireReviewScreen(
            review = review,
            message = state.message,
            onDismissMessage = actions.onDismissMessage,
            actions = actions,
            modifier = modifier,
        )
        compare != null -> RepertoireCompareScreen(compare = compare, actions = actions, modifier = modifier)
        detail != null -> RepertoireDetailScreen(
            detail = detail,
            message = state.message,
            onDismissMessage = actions.onDismissMessage,
            actions = actions,
            modifier = modifier,
        )
        else -> RepertoireListScreen(state = state, actions = actions, modifier = modifier)
    }

    state.dialog?.let { dialog ->
        RepertoireDialogs(
            dialog = dialog,
            rows = state.rows,
            onDismiss = actions.onDismissDialog,
            onCreate = actions.onCreate,
            onUpdate = actions.onUpdate,
            onDeleteRepertoire = actions.onConfirmDeleteRepertoire,
            onDeleteEntry = actions.onConfirmDeleteEntry,
            onMoveEntry = actions.onMoveEntry,
        )
    }
}
