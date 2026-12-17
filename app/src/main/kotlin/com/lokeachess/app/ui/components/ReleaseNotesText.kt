package com.lokeachess.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.lokeachess.app.update.NotesBlock
import com.lokeachess.app.update.NotesBlockKind
import com.lokeachess.app.update.NotesSpanStyle
import com.lokeachess.app.update.ReleaseNotesFormatter

/** Release notes from GitHub, shown as normal text instead of raw Markdown. */
@Composable
fun ReleaseNotesText(
    notes: String,
    modifier: Modifier = Modifier,
    emptyText: String = "No release notes were provided.",
) {
    val parsed = remember(notes) { ReleaseNotesFormatter.format(notes) }
    if (parsed.isEmpty) {
        Text(
            text = emptyText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
        return
    }
    val linkColor = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        parsed.blocks.forEach { block -> NotesBlockText(block, linkColor) }
    }
}

@Composable
private fun NotesBlockText(block: NotesBlock, linkColor: Color) {
    val annotated = block.annotated(linkColor)
    when (block.kind) {
        NotesBlockKind.HEADING -> Text(
            text = annotated,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )

        NotesBlockKind.BULLET -> Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                text = "•",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = annotated,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        NotesBlockKind.PARAGRAPH -> Text(
            text = annotated,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun NotesBlock.annotated(linkColor: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    spans.forEach { span ->
        val start = span.start.coerceIn(0, text.length)
        val end = span.end.coerceIn(start, text.length)
        if (start == end) return@forEach
        addStyle(
            when (span.style) {
                NotesSpanStyle.BOLD -> SpanStyle(fontWeight = FontWeight.SemiBold)
                NotesSpanStyle.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                NotesSpanStyle.CODE -> SpanStyle(fontFamily = FontFamily.Monospace)
                NotesSpanStyle.LINK -> SpanStyle(
                    color = linkColor,
                    textDecoration = TextDecoration.Underline,
                )
            },
            start,
            end,
        )
    }
}
