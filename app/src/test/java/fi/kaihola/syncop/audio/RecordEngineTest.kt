package fi.kaihola.syncop.audio

import fi.kaihola.syncop.model.Session
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordEngineTest {
    private fun aligned(alignment: Long?, latency: Long, prefix: ShortArray = shortArrayOf()): ShortArray {
        val session = Session()
        session.append(prefix, prefix.size)
        val input = AlignedInput(session.length, initialInputSkip(alignment, 24000, latency)!!) { samples, count, frame ->
            assertEquals(session.length, frame)
            session.append(samples, count)
        }
        // The first two chunks stand for input held while timestamps were unavailable.
        input.feed(shortArrayOf(1, 2, 3), 3)
        input.feed(shortArrayOf(4, 5, 6), 3)
        input.feed(shortArrayOf(7, 8, 99), 2)
        return session.pcmCopy()
    }

    @Test
    fun warmZenfonePadsOnceBeforeHeldInput() {
        assertArrayEquals(ShortArray(2640) + shortArrayOf(1, 2, 3, 4, 5, 6, 7, 8), aligned(-4080, 1440))
    }

    @Test
    fun latencyCanCancelOrExceedNegativeAlignment() {
        assertArrayEquals(shortArrayOf(1, 2, 3, 4, 5, 6, 7, 8), aligned(-4080, 4080))
        assertArrayEquals(shortArrayOf(6, 7, 8), aligned(-4080, 4085))
    }

    @Test
    fun positiveAlignmentDropsAcrossChunks() {
        assertArrayEquals(shortArrayOf(6, 7, 8), aligned(3, 2))
        assertArrayEquals(shortArrayOf(), aligned(10, 0))
    }

    @Test
    fun zeroAlignmentAndMissingTimestampKeepFallbackBehavior() {
        assertArrayEquals(shortArrayOf(1, 2, 3, 4, 5, 6, 7, 8), aligned(0, 0))
        assertArrayEquals(shortArrayOf(3, 4, 5, 6, 7, 8), aligned(null, 2))
    }

    @Test
    fun resumedInputKeepsExistingSamplesAndFramePositions() {
        assertArrayEquals(shortArrayOf(21, 22, 0, 0, 1, 2, 3, 4, 5, 6, 7, 8), aligned(-2, 0, shortArrayOf(21, 22)))
        assertArrayEquals(shortArrayOf(21, 22, 6, 7, 8), aligned(5, 0, shortArrayOf(21, 22)))
    }
}
