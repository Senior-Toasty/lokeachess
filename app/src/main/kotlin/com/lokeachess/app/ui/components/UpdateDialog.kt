package com.lokeachess.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.updater.WhatsNew
import com.lokeachess.updater.ui.ReleaseNotesText
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType

@Composable
fun UpdateWhatsNewDialog(
    whatsNew: WhatsNew,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What's new in ${whatsNew.versionName}") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                Text(
                    text = "Version ${whatsNew.versionName} (${whatsNew.versionCode}) is installed.",
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ReleaseNotesText(
                    notes = whatsNew.notes,
                    emptyText = "Thanks for updating Lokeachess.",
                )
            }
        },
        confirmButton = {
            LokePrimaryButton(text = "Continue", onClick = onDismiss)
        },
    )
}
