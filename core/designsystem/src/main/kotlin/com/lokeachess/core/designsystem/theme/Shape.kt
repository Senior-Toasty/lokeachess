package com.lokeachess.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val LokeachessShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Full pill used by primary actions, chips and segmented controls. */
val PillShape = RoundedCornerShape(percent = 50)

/** Crisp board frame radius from the reference. */
val BoardShape = RoundedCornerShape(14.dp)
