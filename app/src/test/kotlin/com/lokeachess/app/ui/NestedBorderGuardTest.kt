package com.lokeachess.app.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the design rule from the outside: screens may not draw their own borders,
 * because every border must come from the design system, which drops it automatically
 * inside another bordered container.
 */
class NestedBorderGuardTest {
    private val sources = File("src/main/kotlin").walkTopDown().filter { it.extension == "kt" }.toList()

    /** Shapes that draw a rim rather than a container hairline (board squares, move badge). */
    private val rimDrawingFiles = setOf("ChessBoard.kt", "ClassificationBadge.kt")

    @Test
    fun noScreenPassesItsOwnBorderToASurface() {
        val offenders = sources.filter { file ->
            file.readLines().any { line -> line.trimStart().startsWith("border = ") }
        }
        assertTrue(
            "Screens must use LokeBorderedSurface/LokeClickableSurface instead of Surface(border = ...): " +
                offenders.joinToString { it.path },
            offenders.isEmpty(),
        )
    }

    @Test
    fun onlyShapesDrawRawBorders() {
        val rawBorder = Regex("""(?<!LokeControlDefaults)\.border\((?!it,)""")
        val offenders = sources.filter { file ->
            file.name !in rimDrawingFiles && rawBorder.containsMatchIn(file.readText())
        }
        assertTrue(
            "Hairlines must come from LokeControlDefaults.border() so they disappear inside a " +
                "bordered container: " + offenders.joinToString { it.path },
            offenders.isEmpty(),
        )
    }

    @Test
    fun borderedContainersAndControlsComeFromTheDesignSystem() {
        val usages = sources.count { it.readText().contains("LokeBorderedSurface(") } +
            sources.count { it.readText().contains("LokeSurfaceCard(") } +
            sources.count { it.readText().contains("LokeClickableSurface(") }
        assertTrue("Screens must build on the shared bordered components", usages >= 5)
    }
}
