package com.lokeachess.updater.ui

import android.content.Intent
import android.os.Build
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lokeachess.app.BuildConfig
import com.lokeachess.updater.ui.ReleaseNotesText
import com.lokeachess.updater.ReleaseNotesFormatter
import com.lokeachess.updater.UpdateAction
import com.lokeachess.updater.UpdateHistoryEntry
import com.lokeachess.updater.UpdateHistoryStatus
import com.lokeachess.updater.UpdatePhase
import com.lokeachess.updater.UpdatePresentation
import com.lokeachess.updater.UpdateUiState
import com.lokeachess.core.designsystem.components.LokeBadge
import com.lokeachess.core.designsystem.components.LokeBorderedSurface
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeSegmentedPills
import com.lokeachess.core.designsystem.components.LokeToggleRow
import com.lokeachess.core.designsystem.components.LokeTonalButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateCard(
    state: UpdateUiState,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onRetry: () -> Unit,
    onInstallManually: () -> Unit,
    onSkip: () -> Unit,
    onUnskip: () -> Unit,
    onAutoCheck: (Boolean) -> Unit,
    onWifiOnly: (Boolean) -> Unit,
    onBatteryNotLow: (Boolean) -> Unit,
    onInterval: (Int) -> Unit,
    onOpenInstallSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showNotes by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    val update = state.available

    LokeBorderedSurface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(LokeSpacing.Lg),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "App updates",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Installed ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LokeBadge(text = UpdatePresentation.statusLabel(state))
            }

            Text(
                text = buildString {
                    append("Latest found: ")
                    if (state.latestVersionName != null) {
                        append(state.latestVersionName)
                        state.latestVersionCode?.let { append(" ($it)") }
                    } else {
                        append("not checked")
                    }
                },
                style = LokeType.MonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            state.skippedVersionName?.let {
                Text(
                    text = "Skipped: $it (${state.skippedVersionCode})",
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (update != null && state.phase != UpdatePhase.UP_TO_DATE) {
                Text(
                    text = update.versionName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val notesPreview = ReleaseNotesFormatter.preview(update.notes)
                if (notesPreview.isNotBlank()) {
                    Text(
                        text = notesPreview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (state.phase == UpdatePhase.DOWNLOADING) {
                val percent = UpdatePresentation.progressPercent(state)
                if (percent == null) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(
                        progress = { percent / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    text = buildString {
                        append(percent?.let { "$it%" } ?: "Preparing…")
                        state.downloadTotalBytes?.takeIf { it > 0L }?.let { total ->
                            append(" · ")
                            append(formatBytes(state.downloadBytes))
                            append(" of ")
                            append(formatBytes(total))
                        }
                    },
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            state.message?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.phase == UpdatePhase.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            state.installDetails?.let { details ->
                Text(
                    text = "Details: $details",
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!state.notificationsEnabled) {
                Text(
                    text = "Update notifications are off. Android will not show a notification when a new version is ready.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LokeTonalButton(
                    text = "Open notification settings",
                    onClick = {
                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        } else {
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            )
                        }
                        runCatching {
                            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    compact = true,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val action = UpdatePresentation.primaryAction(state)
                LokePrimaryButton(
                    text = UpdatePresentation.primaryLabel(state),
                    onClick = {
                        when (action) {
                            UpdateAction.CHECK -> onCheck()
                            UpdateAction.DOWNLOAD -> onDownload()
                            UpdateAction.INSTALL -> onInstall()
                            UpdateAction.CONFIRM -> onInstall()
                            UpdateAction.RETRY -> onRetry()
                            UpdateAction.ALLOW_INSTALL -> onOpenInstallSettings()
                            UpdateAction.NONE -> Unit
                        }
                    },
                    enabled = action != UpdateAction.NONE,
                    modifier = Modifier.weight(1f),
                )
                if (UpdatePresentation.canShowNotes(state)) {
                    LokeTonalButton(text = "Release notes", onClick = { showNotes = true }, compact = true)
                }
            }

            if (state.awaitingConfirmation) {
                Text(
                    text = "Android is waiting for its own confirmation screen. If it did not appear, " +
                        "install the downloaded file with Android's installer.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LokeTonalButton(text = "Install manually", onClick = onInstallManually, compact = true)
            }

            if (UpdatePresentation.canInstallManually(state)) {
                LokeTonalButton(text = "Install manually", onClick = onInstallManually, compact = true)
            }

            if (UpdatePresentation.canSkip(state) || UpdatePresentation.canUnskip(state)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
                ) {
                    if (UpdatePresentation.canSkip(state)) {
                        LokeTonalButton(
                            text = "Skip this version",
                            onClick = onSkip,
                            enabled = state.phase != UpdatePhase.DOWNLOADING,
                            compact = true,
                        )
                    }
                    if (UpdatePresentation.canUnskip(state)) {
                        LokeTonalButton(text = "Unskip", onClick = onUnskip, compact = true)
                    }
                    if (UpdatePresentation.canShowHistory(state)) {
                        LokeTonalButton(text = "History", onClick = { showHistory = true }, compact = true)
                    }
                }
            } else if (UpdatePresentation.canShowHistory(state)) {
                LokeTonalButton(text = "Update history", onClick = { showHistory = true }, compact = true)
            }

            LokeToggleRow(
                label = "Check automatically",
                checked = state.autoCheck,
                onCheckedChange = onAutoCheck,
            )
            if (state.autoCheck) {
                Text(
                    text = "Check every",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val options = UpdateUiState.CHECK_INTERVAL_OPTIONS
                val labels = options.map { "${it}h" }
                LokeSegmentedPills(
                    options = labels,
                    selectedIndex = options.indexOf(state.checkIntervalHours).coerceAtLeast(0),
                    onSelect = { index -> onInterval(options[index]) },
                )
            }
            LokeToggleRow(
                label = "Download on Wi-Fi only",
                checked = state.wifiOnly,
                onCheckedChange = onWifiOnly,
            )
            LokeToggleRow(
                label = "Wait for a charged battery",
                checked = state.batteryNotLow,
                onCheckedChange = onBatteryNotLow,
            )
            Text(
                text = "Updates come from the public GitHub releases page. Android verifies the package and may ask you to confirm installation.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showNotes && update != null) {
        ModalBottomSheet(
            onDismissRequest = { showNotes = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = LokeSpacing.PageMargin)
                    .padding(bottom = LokeSpacing.Xl),
                verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                Text(
                    text = "Release notes",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${update.versionName} (${update.versionCode})",
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ReleaseNotesText(notes = update.notes)
                if (update.releaseUrl.isNotBlank()) {
                    LokeTonalButton(
                        text = "View changes",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(update.releaseUrl))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        },
                        compact = true,
                    )
                }
            }
        }
    }

    if (showHistory) {
        ModalBottomSheet(
            onDismissRequest = { showHistory = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = LokeSpacing.PageMargin)
                    .padding(bottom = LokeSpacing.Xl),
                verticalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
            ) {
                Text(
                    text = "Update history",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                state.history.forEach { entry ->
                    UpdateHistoryRow(entry)
                }
            }
        }
    }
}

@Composable
private fun UpdateHistoryRow(entry: UpdateHistoryEntry) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${entry.versionName} (${entry.versionCode})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            LokeBadge(text = entry.status.label())
        }
        Text(
            text = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(entry.timestampMillis)),
            style = LokeType.MonoSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val notesPreview = ReleaseNotesFormatter.preview(entry.notes, maxBlocks = 2)
        if (notesPreview.isNotBlank()) {
            Text(
                text = notesPreview,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun UpdateHistoryStatus.label(): String = when (this) {
    UpdateHistoryStatus.READY -> "Ready"
    UpdateHistoryStatus.INSTALLING -> "Installing"
    UpdateHistoryStatus.INSTALLED -> "Installed"
    UpdateHistoryStatus.CANCELLED -> "Cancelled"
    UpdateHistoryStatus.FAILED -> "Failed"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000L -> "%.1f MB".format(bytes / 1_000_000.0)
    bytes >= 1_000L -> "%.1f KB".format(bytes / 1_000.0)
    else -> "$bytes B"
}
