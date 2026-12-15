package com.lokeachess.core.designsystem.theme

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Minimum interactive size required by the device-test fix list. */
object LokeTouchTargets {
    val MinHeight = 56.dp
    val MinWidth = 48.dp
}

fun Modifier.lokeTouchTarget(): Modifier =
    heightIn(min = LokeTouchTargets.MinHeight).widthIn(min = LokeTouchTargets.MinWidth)
