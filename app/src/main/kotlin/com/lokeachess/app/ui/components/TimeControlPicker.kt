package com.lokeachess.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lokeachess.app.data.TimeControls
import com.lokeachess.core.chess.clock.ChessClockConfig
import com.lokeachess.core.designsystem.components.LokePillChip
import com.lokeachess.core.designsystem.components.LokePrimaryButton
import com.lokeachess.core.designsystem.components.LokeSectionLabel
import com.lokeachess.core.designsystem.components.LokeToggleRow
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import kotlin.math.roundToInt

/**
 * The single Lichess-style time-control picker used by computer games,
 * over-the-board games and the standalone clock.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeControlPicker(
    visible: Boolean,
    current: ChessClockConfig,
    onSelect: (ChessClockConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var unlimited by remember { mutableStateOf(current.isUntimed) }
    var baseMinutes by remember { mutableFloatStateOf((current.baseTimeMs / 60_000.0).toFloat().coerceAtLeast(0.25f)) }
    var incrementSeconds by remember { mutableFloatStateOf((current.incrementMs / 1_000f).coerceIn(0f, 180f)) }

    LaunchedEffect(current, visible) {
        unlimited = current.isUntimed
        baseMinutes = (current.baseTimeMs / 60_000.0).toFloat().coerceAtLeast(0.25f)
        incrementSeconds = (current.incrementMs / 1_000f).coerceIn(0f, 180f)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LokeSpacing.PageMargin)
                .padding(bottom = LokeSpacing.Xl),
            verticalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Time control",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Current: ${TimeControls.displayName(current)}",
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LokePillChip(
                    text = "Done",
                    selected = false,
                    onClick = onDismiss,
                )
            }

            TimeControls.categories.forEach { category ->
                val presets = TimeControls.presets.filter { it.category == category }
                if (presets.isEmpty()) return@forEach
                LokeSectionLabel(text = category)
                presets.chunked(3).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
                    ) {
                        rowPresets.forEach { preset ->
                            LokePillChip(
                                text = preset.label,
                                selected = preset.config == current,
                                onClick = {
                                    onSelect(preset.config)
                                    onDismiss()
                                },
                                mono = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(3 - rowPresets.size) {
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            LokeSectionLabel(text = "Custom")
            LokeToggleRow(
                label = "Unlimited",
                checked = unlimited,
                onCheckedChange = { unlimited = it },
            )
            if (!unlimited) {
                Text(
                    text = "Minutes · ${TimeControls.displayName(customConfig(baseMinutes, incrementSeconds))}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Slider(
                    value = baseMinutes,
                    onValueChange = { value ->
                        baseMinutes = ((value / 0.25f).roundToInt() * 0.25f).coerceIn(0.25f, 180f)
                    },
                    valueRange = 0.25f..180f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                )
                Text(
                    text = "Increment · ${incrementSeconds.roundToInt()} s",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Slider(
                    value = incrementSeconds,
                    onValueChange = { incrementSeconds = it.roundToInt().toFloat() },
                    valueRange = 0f..180f,
                    steps = 179,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                )
            }
            LokePrimaryButton(
                text = if (unlimited) "Use unlimited" else "Use ${TimeControls.displayName(customConfig(baseMinutes, incrementSeconds))}",
                onClick = {
                    onSelect(
                        if (unlimited) {
                            ChessClockConfig.UNTIMED
                        } else {
                            TimeControls.sanitizeCustom(
                                baseTimeMs = (baseMinutes * 60_000f).roundToInt().toLong(),
                                incrementMs = (incrementSeconds * 1_000f).roundToInt().toLong(),
                            )
                        },
                    )
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun customConfig(baseMinutes: Float, incrementSeconds: Float): ChessClockConfig =
    TimeControls.sanitizeCustom(
        baseTimeMs = (baseMinutes * 60_000f).roundToInt().toLong(),
        incrementMs = (incrementSeconds * 1_000f).roundToInt().toLong(),
    )
