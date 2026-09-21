package fi.kaihola.syncop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TempoControlTest {
    @Test
    fun ticksFollowDragInBothDirections() {
        for (pixels in listOf(-18f, 18f)) {
            val tempo = TempoDrag(120, 6f).move(pixels)!!
            assertEquals(120 + (pixels / 6f).toInt(), tempo)
            for (bpm in listOf(110, 120, 130)) {
                val before = tempoTickOffset(bpm, 120, 6f)
                val after = tempoTickOffset(bpm, tempo, 6f)
                assertEquals(pixels, after - before, 0f)
            }
        }
    }

    @Test
    fun smallDragsAccumulateAndKeepRemainder() {
        for (direction in listOf(-1, 1)) {
            val drag = TempoDrag(120, 6f)
            assertNull(drag.move(direction * 2f))
            assertNull(drag.move(direction * 3f))
            assertEquals(120 + direction, drag.move(direction * 2f))
            assertEquals(120 + direction * 2, drag.move(direction * 5f))
        }
    }

    @Test
    fun repeatedDragsUseCurrentGestureTempo() {
        val drag = TempoDrag(120, 6f)
        assertEquals(122, drag.move(12f))
        assertEquals(124, drag.move(12f))
        assertEquals(123, drag.move(-6f))
    }

    @Test
    fun limitsAllowImmediateReverseDrag() {
        val upper = TempoDrag(299, 6f)
        assertEquals(300, upper.move(60f))
        assertEquals(300, upper.move(60f))
        assertEquals(299, upper.move(-6f))
        val lower = TempoDrag(2, 6f)
        assertEquals(1, lower.move(-60f))
        assertEquals(1, lower.move(-60f))
        assertEquals(2, lower.move(6f))
    }

    @Test
    fun newGestureUsesLatestTempoAndClearsRemainder() {
        val previous = TempoDrag(120, 6f)
        assertNull(previous.move(5f))
        val next = TempoDrag(180, 6f)
        assertNull(next.move(1f))
        assertEquals(181, next.move(5f))
    }
}
