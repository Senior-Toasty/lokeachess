package com.lokeachess.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.app.update.WhatsNew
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
                Text(
                    text = whatsNew.notes.ifBlank { "Thanks for updating Lokeachess." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            LokePrimaryButton(text = "Continue", onClick = onDismiss)
        },
    )
}
