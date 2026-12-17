package com.lokeachess.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lokeachess.app.R
import com.lokeachess.core.designsystem.components.LokeIconButton
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.PillShape
import com.lokeachess.core.rust.ChessVariant

private val LichessIconFamily = FontFamily(
    Font(R.font.lichess_icons, FontWeight.Normal),
)

/**
 * Glyphs copied from the Lichess icon font so variant symbols match the
 * reference app without importing Flutter code. The font and its GPL-3.0
 * notice live in `third_party/lichess-icons/`.
 */
enum class LichessGlyph(val codePoint: Int) {
    STANDARD(0xe81a),
    CHESS960(0xe813),
    FROM_POSITION(0xe815),
    ANTICHESS(0xe80e),
    KING_OF_THE_HILL(0xe80f),
    THREE_CHECK(0xe811),
    ATOMIC(0xe810),
    HORDE(0xe80d),
    RACING_KINGS(0xe814),
    CRAZYHOUSE(0xe812),
    STREAK(0xe816),
    STORM(0xe80c),
    TARGET(0xe801),
    MICROSCOPE(0xe817),
    TAGS(0xf02c),
    CHESS(0xf439),
}

/** Duck Chess ships the app's own drawing instead of a glyph from the icon font. */
fun ChessVariant.usesOwnVariantArtwork(): Boolean = this == ChessVariant.DUCK_CHESS

fun ChessVariant.lichessGlyph(): LichessGlyph = when (this) {
    ChessVariant.STANDARD -> LichessGlyph.STANDARD
    ChessVariant.CHESS960 -> LichessGlyph.CHESS960
    ChessVariant.FROM_POSITION -> LichessGlyph.FROM_POSITION
    ChessVariant.ANTICHESS -> LichessGlyph.ANTICHESS
    ChessVariant.KING_OF_THE_HILL -> LichessGlyph.KING_OF_THE_HILL
    ChessVariant.THREE_CHECK -> LichessGlyph.THREE_CHECK
    ChessVariant.ATOMIC -> LichessGlyph.ATOMIC
    ChessVariant.HORDE -> LichessGlyph.HORDE
    ChessVariant.RACING_KINGS -> LichessGlyph.RACING_KINGS
    ChessVariant.CRAZYHOUSE -> LichessGlyph.CRAZYHOUSE
    ChessVariant.DUCK_CHESS -> LichessGlyph.CHESS
}

fun ChessVariant.lichessDescription(): String = when (this) {
    ChessVariant.STANDARD -> "Standard rules of chess (FIDE)"
    ChessVariant.CHESS960 -> "The starting position of the home rank pieces is randomised."
    ChessVariant.KING_OF_THE_HILL -> "Bring your King to the centre to win the game."
    ChessVariant.THREE_CHECK -> "Check your opponent 3 times to win the game."
    ChessVariant.CRAZYHOUSE -> "Captured pieces can be dropped back on the board instead of moving a piece."
    ChessVariant.ANTICHESS -> "Lose all your pieces (or get stalemated) to win the game."
    ChessVariant.ATOMIC -> "Nuke your opponent's king to win."
    ChessVariant.HORDE -> "One side has a large number of pawns, the other has a normal army."
    ChessVariant.RACING_KINGS -> "Get your king to the other side of the board to win."
    ChessVariant.FROM_POSITION -> "Standard chess from a custom position."
    ChessVariant.DUCK_CHESS -> "Move a piece, then move the duck to any empty square. The duck blocks every line. Capture the king to win."
}

@Composable
fun LichessGlyphIcon(
    glyph: LichessGlyph,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    fontSize: Int = 24,
) {
    val descriptionModifier = if (contentDescription == null) {
        modifier
    } else {
        modifier.semantics { this.contentDescription = contentDescription }
    }
    Text(
        text = String(Character.toChars(glyph.codePoint)),
        style = TextStyle(
            fontFamily = LichessIconFamily,
            fontWeight = FontWeight.Normal,
            fontSize = fontSize.sp,
            lineHeight = fontSize.sp,
            color = tint,
        ),
        modifier = descriptionModifier,
    )
}

/** Variant symbol: Duck Chess uses the app's own duck drawing, others use the icon font. */
@Composable
fun VariantGlyphIcon(
    variant: ChessVariant,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    fontSize: Int = 24,
) {
    if (variant == ChessVariant.DUCK_CHESS) {
        DuckVariantIcon(
            contentDescription = contentDescription,
            modifier = modifier,
            fontSize = fontSize,
        )
    } else {
        LichessGlyphIcon(
            glyph = variant.lichessGlyph(),
            contentDescription = contentDescription,
            modifier = modifier,
            tint = tint,
            fontSize = fontSize,
        )
    }
}

@Composable
fun VariantPickerDialog(
    selectedVariant: ChessVariant,
    onSelect: (ChessVariant) -> Unit,
    onDismiss: () -> Unit,
    variants: List<ChessVariant> = ChessVariant.entries,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.94f),
        ) {
            Column(modifier = Modifier.padding(vertical = LokeSpacing.Lg)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LokeSpacing.Lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Sm),
                ) {
                    Text(
                        text = "Choose variant",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    LokeIconButton(
                        icon = Icons.Filled.Close,
                        contentDescription = "Close variant picker",
                        onClick = onDismiss,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .padding(top = LokeSpacing.Sm),
                ) {
                    items(variants, key = { it.name }) { variant ->
                        VariantRow(
                            variant = variant,
                            selected = variant == selectedVariant,
                            onClick = { onSelect(variant) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VariantRow(
    variant: ChessVariant,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            Color.Transparent
        },
        shape = PillShape,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LokeSpacing.Md, vertical = 2.dp)
            .heightIn(min = 64.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = LokeSpacing.Md, vertical = LokeSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LokeSpacing.Md),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .padding(2.dp),
                contentAlignment = Alignment.Center,
            ) {
                VariantGlyphIcon(
                    variant = variant,
                    contentDescription = null,
                    tint = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontSize = 28,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = variant.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = variant.lichessDescription(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
