package com.lokeachess.app.ui.screens.openings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.core.chess.repertoire.RepertoireColor
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing

/**
 * Saves the line on the board into one of the player's repertoires. The line is the one the
 * player is looking at, so a variation they walked to is what gets saved, not the catalogue's.
 */
@Composable
internal fun SaveToRepertoireDialog(
    dialog: SaveDialogUi,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save \"${dialog.opening.name}\"") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                Text(
                    text = if (dialog.lineUci == dialog.opening.uciMoves) {
                        "The book line, ${dialog.lineUci.size} moves."
                    } else {
                        "Your line from the board, ${dialog.lineUci.size} moves."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (dialog.targets.isEmpty()) {
                    Text(
                        text = "You have no repertoires yet. Make one in Repertoires, then come back here.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    LokeSectionLabel(text = "Save to")
                    dialog.targets.forEach { target ->
                        LokeTonalButton(
                            text = "${target.name} · " +
                                if (target.color == RepertoireColor.WHITE) "White" else "Black",
                            onClick = { onSave(target.id) },
                            enabled = !dialog.saving,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                dialog.error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 56.dp)) { Text("Close") }
        },
    )
}
