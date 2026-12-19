package com.lokeachess.app.ui.screens.repertoire

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.core.chess.repertoire.RepertoireColor
import com.lokeachess.core.designsystem.components.LokePillChip
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing

/**
 * The dialogs the repertoire screens open: creating and editing a repertoire, confirming a
 * delete, and choosing where a line moves to. Each dialog owns its fields and only reports the
 * finished values, so the view model holds no half-typed text.
 */
@Composable
internal fun RepertoireDialogs(
    dialog: RepertoireDialog,
    rows: List<RepertoireRow>,
    onDismiss: () -> Unit,
    onCreate: (String, RepertoireColor, String, String) -> Unit,
    onUpdate: (String, String, String) -> Unit,
    onDeleteRepertoire: () -> Unit,
    onDeleteEntry: () -> Unit,
    onMoveEntry: (Long) -> Unit,
) {
    when (dialog) {
        RepertoireDialog.Create -> RepertoireFormDialog(
            title = "New repertoire",
            confirmLabel = "Create",
            initialName = "",
            initialCategory = "",
            initialDescription = "",
            initialColor = RepertoireColor.WHITE,
            showColor = true,
            onDismiss = onDismiss,
            onConfirm = onCreate,
        )

        is RepertoireDialog.Edit -> RepertoireFormDialog(
            title = "Edit repertoire",
            confirmLabel = "Save",
            initialName = dialog.repertoire.name,
            initialCategory = dialog.repertoire.category.orEmpty(),
            initialDescription = dialog.repertoire.description.orEmpty(),
            initialColor = dialog.repertoire.color,
            showColor = false,
            onDismiss = onDismiss,
            onConfirm = { name, _, category, description -> onUpdate(name, category, description) },
        )

        is RepertoireDialog.DeleteRepertoire -> ConfirmDialog(
            title = "Delete \"${dialog.repertoire.name}\"?",
            message = "This removes the repertoire and its saved lines, with their study history, " +
                "from this device. It cannot be undone.",
            confirmLabel = "Delete",
            onDismiss = onDismiss,
            onConfirm = onDeleteRepertoire,
        )

        is RepertoireDialog.DeleteEntry -> ConfirmDialog(
            title = "Remove \"${dialog.entry.name}\"?",
            message = "The line and its study history leave this repertoire. The opening itself stays " +
                "in the book.",
            confirmLabel = "Remove",
            onDismiss = onDismiss,
            onConfirm = onDeleteEntry,
        )

        is RepertoireDialog.MoveEntry -> {
            val targets = rows.filter { it.repertoire.id != dialog.entry.repertoireId }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text("Move \"${dialog.entry.name}\"") },
                text = {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
                    ) {
                        if (targets.isEmpty()) {
                            Text(
                                text = "Make another repertoire first; there is nowhere to move this line yet.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            LokeSectionLabel(text = "Move to")
                            targets.forEach { target ->
                                LokeTonalButton(
                                    text = "${target.repertoire.name} · " +
                                        if (target.repertoire.color == RepertoireColor.WHITE) "White" else "Black",
                                    onClick = { onMoveEntry(target.repertoire.id) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 56.dp)) {
                        Text("Cancel")
                    }
                },
            )
        }
    }
}

@Composable
private fun RepertoireFormDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    initialCategory: String,
    initialDescription: String,
    initialColor: RepertoireColor,
    showColor: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, RepertoireColor, String, String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var category by remember { mutableStateOf(initialCategory) }
    var description by remember { mutableStateOf(initialDescription) }
    var color by remember { mutableStateOf(initialColor) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (showColor) {
                    LokeSectionLabel(text = "Colour")
                    Row(horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm)) {
                        RepertoireColor.entries.forEach { option ->
                            LokePillChip(
                                text = if (option == RepertoireColor.WHITE) "White" else "Black",
                                selected = color == option,
                                onClick = { color = option },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            LokePrimaryButton(
                text = confirmLabel,
                onClick = { onConfirm(name, color, category, description) },
                enabled = name.isNotBlank(),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 56.dp)) { Text("Cancel") }
        },
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { LokePrimaryButton(text = confirmLabel, onClick = onConfirm) },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 56.dp)) { Text("Cancel") }
        },
    )
}
