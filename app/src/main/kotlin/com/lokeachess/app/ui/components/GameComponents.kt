package com.lokeachess.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lokeachess.core.designsystem.theme.LokeSpacing
import com.lokeachess.core.designsystem.theme.LokeType
import com.lokeachess.core.designsystem.theme.LocalLokeTints
import com.lokeachess.core.chess.analysis.MoveClassification
import com.lokeachess.core.designsystem.theme.PillShape
import com.lokeachess.core.rust.ChessPieceModel
import com.lokeachess.core.rust.ChessPieceRole
import com.lokeachess.core.rust.ChessSide
import com.lokeachess.core.rust.PocketPieceModel


@Composable
fun PocketRow(
    pieces: List<PocketPieceModel>,
    modifier: Modifier = Modifier,
    selectedRole: ChessPieceRole? = null,
    enabled: Boolean = false,
    onPieceClick: ((ChessPieceRole) -> Unit)? = null,
) {
    val visible = pieces.filter { it.count > 0 }
    if (visible.isEmpty()) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        visible.forEach { pocket ->
            val selected = pocket.role == selectedRole
            val content: @Composable () -> Unit = {
                Row(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChessPieceArt(
                        piece = ChessPieceModel(side = pocket.side, role = pocket.role),
                        modifier = Modifier.size(22.dp),
                    )
                    if (pocket.count > 1) {
                        Text(
                            text = pocket.count.toString(),
                            style = LokeType.MonoSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (enabled && onPieceClick != null) {
                Surface(
                    onClick = { onPieceClick(pocket.role) },
                    shape = PillShape,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .heightIn(min = 56.dp)
                        .widthIn(min = 48.dp),
                ) { content() }
            } else {
                content()
            }
        }
    }
}

@Composable
fun ClockPill(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    lowTime: Boolean = false,
) {
    val container by animateColorAsState(
        targetValue = when {
            lowTime -> MaterialTheme.colorScheme.errorContainer
            active -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.surfaceContainerLowest
        },
        animationSpec = tween(durationMillis = 100),
        label = "clock-pill",
    )
    val content = when {
        lowTime -> MaterialTheme.colorScheme.onErrorContainer
        active -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(modifier = modifier, shape = PillShape, color = container, contentColor = content) {
        Text(
            text = text,
            style = LokeType.MonoMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun CapturedPiecesRow(
    captured: List<ChessPieceModel>,
    modifier: Modifier = Modifier,
) {
    if (captured.isEmpty()) return
    val visible = captured.take(6)
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        visible.forEach { piece ->
            ChessPieceArt(
                piece = piece,
                modifier = Modifier.size(16.dp),
            )
        }
        if (captured.size > visible.size) {
            Text(
                text = "+${captured.size - visible.size}",
                style = LokeType.MonoSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Player block above/below the board, matching the reference's colour blocks.
 */
@Composable
fun PlayerBar(
    name: String,
    sideLabel: String,
    clockText: String?,
    active: Boolean,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    captured: List<ChessPieceModel> = emptyList(),
    lowTime: Boolean = false,
    checksRemaining: Int? = null,
) {
    val container by animateColorAsState(
        targetValue = if (active) {
            LocalLokeTints.current.washMint
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = tween(durationMillis = 220),
        label = "player-bar",
    )
    Surface(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = container) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLowest,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = sideLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (active) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CapturedPiecesRow(captured = captured)
                }
            }
            if (checksRemaining != null) {
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                ) {
                    Text(
                        text = "$checksRemaining checks",
                        style = LokeType.MonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
            if (clockText != null) {
                ClockPill(text = clockText, active = active, lowTime = lowTime)
            }
        }
    }
}

/**
 * Vertical evaluation bar with the score pinned to the white side.
 */
@Composable
fun EvaluationBar(
    whiteFraction: Float,
    label: String,
    modifier: Modifier = Modifier,
) {
    val fraction = whiteFraction.coerceIn(0f, 1f)
    val white = Color(0xFFF1F5EF)
    val black = Color(0xFF1E2024)
    Box(
        modifier = modifier
            .width(36.dp)
            .clip(MaterialTheme.shapes.small)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
            .semantics { contentDescription = "Evaluation $label" },
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawRect(black)
            val whiteHeight = size.height * fraction
            drawRect(
                color = white,
                topLeft = Offset(0f, size.height - whiteHeight),
                size = Size(size.width, whiteHeight),
            )
        }
        Text(
            text = label,
            style = LokeType.MonoSmall.copy(fontSize = 9.sp),
            color = if (fraction > 0.12f) black else white,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp),
        )
    }
}

data class MovePairRow(
    val number: Int,
    val whiteSan: String?,
    val blackSan: String?,
    val whitePly: Int,
    val blackPly: Int?,
    val whiteClassification: MoveClassification? = null,
    val blackClassification: MoveClassification? = null,
)

fun movePairs(
    moves: List<String>,
    classifications: List<MoveClassification?> = emptyList(),
): List<MovePairRow> {
    val rows = mutableListOf<MovePairRow>()
    var index = 0
    var number = 1
    while (index < moves.size) {
        rows += MovePairRow(
            number = number,
            whiteSan = moves[index],
            blackSan = moves.getOrNull(index + 1),
            whitePly = index + 1,
            blackPly = if (index + 1 < moves.size) index + 2 else null,
            whiteClassification = classifications.getOrNull(index),
            blackClassification = classifications.getOrNull(index + 1),
        )
        index += 2
        number += 1
    }
    return rows
}

/**
 * Move table. [currentPly] is the number of half-moves applied to the board.
 */
@Composable
fun MoveList(
    moves: List<String>,
    currentPly: Int,
    onPlySelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    classifications: List<MoveClassification?> = emptyList(),
) {
    val rows = movePairs(moves, classifications)
    Column(modifier = modifier.fillMaxWidth()) {
        rows.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${row.number}.",
                    style = LokeType.MonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(30.dp),
                )
                MoveCell(
                    san = row.whiteSan,
                    classification = row.whiteClassification,
                    selected = currentPly == row.whitePly,
                    onClick = { onPlySelected(row.whitePly) },
                    modifier = Modifier.weight(1f),
                )
                MoveCell(
                    san = row.blackSan,
                    classification = row.blackClassification,
                    selected = row.blackPly != null && currentPly == row.blackPly,
                    onClick = { row.blackPly?.let(onPlySelected) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MoveCell(
    san: String?,
    classification: MoveClassification?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxHeight()
            .padding(vertical = 1.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f) else Color.Transparent,
        shape = MaterialTheme.shapes.extraSmall,
        onClick = onClick,
        enabled = san != null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (classification != null) {
                ClassificationBadge(
                    classification = classification,
                    size = 13.dp,
                )
            }
            Text(
                text = san ?: "",
                style = LokeType.MonoSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ResultBanner(
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    isPositive: Boolean = true,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (isPositive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        },
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun PromotionDialog(
    side: ChessSide,
    onSelect: (ChessPieceRole) -> Unit,
    onDismiss: () -> Unit,
) {
    val choices = listOf(
        ChessPieceRole.QUEEN,
        ChessPieceRole.ROOK,
        ChessPieceRole.BISHOP,
        ChessPieceRole.KNIGHT,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Promote pawn", style = MaterialTheme.typography.titleLarge) },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { role ->
                    Surface(
                        onClick = { onSelect(role) },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.size(56.dp),
                    ) {
                        ChessPieceArt(
                            piece = ChessPieceModel(side = side, role = role),
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 56.dp)) { Text(text = "Cancel") }
        },
    )
}

@Composable
fun ConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(text = message, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = 56.dp)) {
                Text(
                    text = confirmLabel,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 56.dp)) { Text(text = "Cancel") }
        },
    )
}

@Composable
fun CheckBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(PillShape)
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(
            text = "Check",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
fun ThinDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
fun SideBadge(side: ChessSide, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (side == ChessSide.WHITE) "W" else "B",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun SpacerHeight(height: Int) {
    Box(modifier = Modifier.height(height.dp))
}

@Composable
fun ScreenSectionGap() {
    Box(modifier = Modifier.height(LokeSpacing.Lg))
}

data class PendingPromotion(
    val fromSquare: String,
    val toSquare: String,
    val options: List<ChessPieceRole>,
)
