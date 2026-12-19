package com.lokeachess.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.theme.LokeSpacing

/**
 * One short line about the last action, with a dismiss button. Used where a full snackbar would
 * cover the board or the bottom navigation.
 */
@Composable
fun LokeMessageBanner(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(
                start = LokeSpacing.Lg,
                end = LokeSpacing.Sm,
                top = LokeSpacing.Sm,
                bottom = LokeSpacing.Sm,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            LokeIconButton(
                icon = Icons.Filled.Close,
                contentDescription = "Dismiss",
                onClick = onDismiss,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                size = 40,
            )
        }
    }
}
