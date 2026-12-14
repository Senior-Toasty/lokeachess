package com.lokeachess.app.ui.components

import com.lokeachess.core.rust.ChessPieceRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StauntyPieceVectorsTest {

    @Test
    fun everyPieceRoleHasAStauntyVector() {
        assertEquals(ChessPieceRole.entries.toSet(), StauntyPieceVectors.pieces.keys)
    }

    @Test
    fun everyPieceKeepsBaseGeometryAndShadingLayers() {
        StauntyPieceVectors.pieces.forEach { (role, vector) ->
            assertTrue("$role viewBox size", vector.size > 0f)
            assertTrue("$role paths", vector.paths.isNotEmpty())
            assertTrue(
                "$role needs at least one base path",
                vector.paths.any { it.kind == PiecePathKind.BASE },
            )
            assertTrue(
                "$role needs highlight or shade layers",
                vector.paths.any {
                    it.kind == PiecePathKind.HIGHLIGHT || it.kind == PiecePathKind.SHADE
                },
            )
            assertTrue(
                "$role path data must not be blank",
                vector.paths.all { it.pathData.isNotBlank() },
            )
        }
    }
}
