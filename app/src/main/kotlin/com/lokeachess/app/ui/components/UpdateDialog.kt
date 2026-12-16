package com.lokeachess.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.app.BuildConfig
import com.lokeachess.app.update.UpdateUiState
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType

@Composable
fun UpdateDialog(
    state: UpdateUiState,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
) {
    val update = state.available ?: return
    if (!state.showDialog) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update ${update.versionName}") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                Text(
                    text = "Installed ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · " +
                        "Latest ${state.latestVersionName ?: update.versionName} " +
                        "(${state.latestVersionCode ?: update.versionCode})",
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = update.notes.ifBlank { "A newer Lokeachess build is available." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (state.isDownloading) {
                    LinearProgressIndicator(
                        progress = { (state.downloadProgress ?: 0) / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "${state.downloadProgress ?: 0}% downloaded",
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.message?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            when {
                state.downloadedApk != null -> LokePrimaryButton(text = "Install update", onClick = onInstall)
                state.isDownloading -> LokeTonalButton(text = "Downloading…", onClick = {}, enabled = false)
                else -> LokePrimaryButton(text = "Update now", onClick = onDownload)
            }
        },
        dismissButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LokeTonalButton(
                    text = "Skip this version",
                    onClick = onSkip,
                    enabled = !state.isDownloading,
                )
                LokeTonalButton(
                    text = "Later",
                    onClick = onDismiss,
                )
            }
        },
    )
}
