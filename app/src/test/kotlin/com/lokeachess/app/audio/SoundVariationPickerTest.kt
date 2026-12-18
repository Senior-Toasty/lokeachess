package com.lokeachess.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SoundVariationPickerTest {

    @Test
    fun theRotationVisitsEveryVariationInTurn() {
        var cursor = 0
        val played = mutableListOf<Int>()
        repeat(6) {
            val index = SoundVariationPicker.pick(cursor, count = 3) { true }!!
            played += index
            cursor = SoundVariationPicker.advance(index, count = 3)
        }

        assertEquals(listOf(0, 1, 2, 0, 1, 2), played)
    }

    @Test
    fun theSameVariationNeverPlaysTwiceInARow() {
        var cursor = 0
        var previous = -1
        repeat(10) {
            val index = SoundVariationPicker.pick(cursor, count = 3) { true }!!
            assertNotEquals("variation repeated back to back", previous, index)
            previous = index
            cursor = SoundVariationPicker.advance(index, count = 3)
        }
    }

    @Test
    fun aSampleThatIsStillDecodingIsSkipped() {
        val index = SoundVariationPicker.pick(cursor = 0, count = 3) { it != 0 }

        assertEquals(1, index)
    }

    @Test
    fun nothingPlaysUntilASampleIsReady() {
        assertNull(SoundVariationPicker.pick(cursor = 0, count = 3) { false })
    }

    @Test
    fun aSingleSampleSoundAlwaysPlaysThatSample() {
        assertEquals(0, SoundVariationPicker.pick(cursor = 7, count = 1) { true })
        assertEquals(0, SoundVariationPicker.advance(0, count = 1))
    }

    @Test
    fun anEmptySoundPlaysNothing() {
        assertNull(SoundVariationPicker.pick(cursor = 0, count = 0) { true })
        assertEquals(0, SoundVariationPicker.advance(2, count = 0))
    }
}
