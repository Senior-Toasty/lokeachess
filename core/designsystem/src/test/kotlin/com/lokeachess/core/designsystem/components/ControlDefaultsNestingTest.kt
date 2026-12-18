package com.lokeachess.core.designsystem.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ControlDefaultsNestingTest {
    private val resting = Color(0xFF102030)
    private val selected = Color(0xFF405060)
    private val nestedResting = Color(0xFF708090)
    private val nestedEmphasized = Color(0xFFA0B0C0)

    @Test
    fun aControlInsideABorderedContainerDrawsNoBorder() {
        assertNull(
            resolvedBorder(
                insideBorderedContainer = true,
                selected = false,
                selectedColor = selected,
                restingColor = resting,
            ),
        )
        assertNull(
            resolvedBorder(
                insideBorderedContainer = true,
                selected = true,
                selectedColor = selected,
                restingColor = resting,
            ),
        )
    }

    @Test
    fun aTopLevelControlKeepsTheHairline() {
        val plain = resolvedBorder(
            insideBorderedContainer = false,
            selected = false,
            selectedColor = selected,
            restingColor = resting,
        )
        val chosen = resolvedBorder(
            insideBorderedContainer = false,
            selected = true,
            selectedColor = selected,
            restingColor = resting,
        )
        assertNotNull(plain)
        assertEquals(resting, (plain?.brush as? SolidColor)?.value)
        assertEquals(LokeControlDefaults.BorderWidth, plain?.width)
        assertEquals(selected, (chosen?.brush as? SolidColor)?.value)
    }

    @Test
    fun aNestedControlTakesATonalFillInstead() {
        val nested = resolvedFill(
            insideBorderedContainer = true,
            selected = false,
            emphasized = false,
            resting = resting,
            selectedColor = selected,
            nestedResting = nestedResting,
            nestedEmphasized = nestedEmphasized,
        )
        assertEquals(nestedResting, nested)
        val nestedPressed = resolvedFill(
            insideBorderedContainer = true,
            selected = false,
            emphasized = true,
            resting = resting,
            selectedColor = selected,
            nestedResting = nestedResting,
            nestedEmphasized = nestedEmphasized,
        )
        assertEquals(nestedEmphasized, nestedPressed)
    }

    @Test
    fun aTopLevelControlKeepsItsOwnFill() {
        val topLevel = resolvedFill(
            insideBorderedContainer = false,
            selected = false,
            emphasized = false,
            resting = resting,
            selectedColor = selected,
            nestedResting = nestedResting,
            nestedEmphasized = nestedEmphasized,
        )
        assertEquals(resting, topLevel)
    }

    @Test
    fun selectionStaysVisibleWithoutABorder() {
        val chosen = resolvedFill(
            insideBorderedContainer = true,
            selected = true,
            emphasized = false,
            resting = resting,
            selectedColor = selected,
            nestedResting = nestedResting,
            nestedEmphasized = nestedEmphasized,
        )
        assertEquals(selected, chosen)
        val chosenPressed = resolvedFill(
            insideBorderedContainer = true,
            selected = true,
            emphasized = true,
            resting = resting,
            selectedColor = selected,
            nestedResting = nestedResting,
            nestedEmphasized = nestedEmphasized,
        )
        assertEquals(selected.copy(alpha = 0.88f), chosenPressed)
    }

    @Test
    fun everyBorderedContainerMarksItsContentAsBordered() {
        val sources = File("src/main/kotlin").walkTopDown().filter { it.extension == "kt" }.toList()
        val containers = listOf(
            "LokeSurfaceCard",
            "LokeClickableCard",
            "LokeBorderedSurface",
            "LokeSegmentedPills",
            "LokeFloatingNavBar",
        )
        val found = mutableSetOf<String>()
        sources.forEach { file ->
            val text = file.readText()
            containers.forEach { name ->
                val body = functionBody(text, name) ?: return@forEach
                found += name
                assertTrue(
                    "$name draws a border, so its content must be wrapped in BorderedContent",
                    body.contains("BorderedContent"),
                )
            }
        }
        assertEquals(containers.toSet(), found)
    }

    private fun functionBody(source: String, name: String): String? {
        val signature = source.indexOf("fun $name(")
        if (signature < 0) return null
        var index = signature + "fun $name(".length
        var depth = 1
        while (index < source.length && depth > 0) {
            when (source[index]) {
                '(' -> depth++
                ')' -> depth--
            }
            index++
        }
        val bodyStart = source.indexOf('{', index)
        if (bodyStart < 0) return null
        var braces = 0
        var cursor = bodyStart
        while (cursor < source.length) {
            when (source[cursor]) {
                '{' -> braces++
                '}' -> {
                    braces--
                    if (braces == 0) return source.substring(bodyStart, cursor + 1)
                }
            }
            cursor++
        }
        return null
    }
}
