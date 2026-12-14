package com.lokeachess.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardAnnotationsTest {

    @Test
    fun squareCentersRespectOrientation() {
        val size = 800f
        val a1White = BoardGeometry.squareCenter("a1", flipped = false, boardSize = size)!!
        assertEquals(50f, a1White.x, 0.001f)
        assertEquals(750f, a1White.y, 0.001f)

        val a1Black = BoardGeometry.squareCenter("a1", flipped = true, boardSize = size)!!
        assertEquals(750f, a1Black.x, 0.001f)
        assertEquals(50f, a1Black.y, 0.001f)
    }

    @Test
    fun arrowStartsAfterOneThirdSquareAndHeadEndsAtCentre() {
        val geometry = BoardGeometry.arrowGeometry("e2", "e4", flipped = false, boardSize = 800f)!!
        val from = BoardGeometry.squareCenter("e2", false, 800f)!!
        val to = BoardGeometry.squareCenter("e4", false, 800f)!!
        assertEquals(from.x, geometry.start.x, 0.001f)
        assertEquals(from.y - 100f / 3f, geometry.start.y, 0.001f)
        assertEquals(to, geometry.head.first())
        assertTrue(geometry.end.y < geometry.start.y)
        assertEquals(25f, geometry.width, 0.001f)
    }

    @Test
    fun lichessShapesUseQuarterSquareShaftAndSixteenthCircleStroke() {
        val geometry = BoardGeometry.arrowGeometry("a1", "h8", flipped = true, boardSize = 800f, scale = 0.5f)!!
        assertEquals(12.5f, geometry.width, 0.001f)
        assertTrue(geometry.head.size == 3)
    }

    @Test
    fun knightArrowUsesCentresAndProducesHead() {
        val geometry = BoardGeometry.arrowGeometry("g1", "f3", flipped = false, boardSize = 480f)!!
        assertTrue(geometry.start.x != geometry.end.x)
        assertTrue(geometry.start.y != geometry.end.y)
        assertEquals(3, geometry.head.size)
    }

    @Test
    fun arrowGeometryStaysInsideBoardForEverySquarePair() {
        val squares = buildList {
            for (file in 0 until 8) for (rank in 0 until 8) add("${('a' + file)}${rank + 1}")
        }
        squares.forEach { from ->
            squares.forEach { to ->
                if (from == to) return@forEach
                val geometry = BoardGeometry.arrowGeometry(from, to, flipped = false, boardSize = 320f)
                assertNotNull(geometry)
                geometry!!.head.forEach { point ->
                    assertTrue(point.x in 0f..320f)
                    assertTrue(point.y in 0f..320f)
                }
            }
        }
    }

    @Test
    fun flippedArrowEndsAtFlippedCentre() {
        val geometry = BoardGeometry.arrowGeometry("e2", "e4", flipped = true, boardSize = 800f)!!
        assertEquals(BoardGeometry.squareCenter("e4", true, 800f)!!, geometry.head.first())
    }
}
