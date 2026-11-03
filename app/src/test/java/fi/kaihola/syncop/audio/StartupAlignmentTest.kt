package fi.kaihola.syncop.audio

import org.junit.Assert.*
import org.junit.Test

class StartupAlignmentTest {
    private val samples = ArrayList<Short>()
    private val results = ArrayList<Boolean>()
    private var frame = 21L
    private fun aligner(applied: Long = 0) = StartupAlignment(frame, applied, {
        assertTrue(samples.isEmpty())
        results.add(it)
    }) { data, count, start ->
        assertEquals(frame, start)
        samples.addAll(data.take(count))
        frame += count
    }

    private fun feed(input: StartupAlignment, outNanos: Long, outFrame: Long, inNanos: Long, inFrame: Long) {
        input.feed(shortArrayOf(1, 2, 99), 2) { StreamTime(outNanos, outFrame) to StreamTime(inNanos, inFrame) }
    }

    @Test fun waitsForAdvancingFrameAndTime() {
        val input = aligner()
        feed(input, 30_000_000, 480, 40_000_000, 1920)
        feed(input, 30_000_000, 480, 50_000_000, 2400)
        assertTrue(results.isEmpty())
        feed(input, 40_000_000, 960, 50_000_000, 2400)
        assertEquals(listOf(true), results)
        // The 960-frame trim spans all held chunks and later input.
        input.feed(ShortArray(955) { 3 }, 955) { error("Timestamp read after alignment") }
        assertEquals(listOf<Short>(3), samples)
    }

    @Test fun lateInputKeepsNegativeAlignment() {
        val input = aligner(240)
        feed(input, 30_000_000, 480, 30_000_000, 0)
        feed(input, 40_000_000, 960, 40_000_000, 480)
        assertEquals(listOf(true), results)
        assertEquals(List<Short>(240) { 0 } + listOf<Short>(1, 2, 1, 2), samples)
    }

    @Test fun heldChunksReplayAfterFirstValidTimestamp() {
        val input = aligner()
        val reused = shortArrayOf(1, 2, 99)
        input.feed(reused, 2)
        reused[0] = 3
        input.feed(reused, 1) { StreamTime(10_000_000, 480) to StreamTime(10_000_000, 480) }
        assertTrue(samples.isEmpty())
        input.feed(shortArrayOf(4, 5), 2) { StreamTime(20_000_000, 960) to StreamTime(20_000_000, 960) }
        input.feed(shortArrayOf(6), 1) { error("Timestamp read after alignment") }
        input.finish()
        assertEquals(listOf<Short>(1, 2, 3, 4, 5, 6), samples)
        assertEquals(listOf(true), results)
    }

    @Test fun timestampShiftIncludesAppliedLatency() {
        val input = aligner(1440)
        feed(input, 30_000_000, 480, 40_000_000, 1920)
        feed(input, 40_000_000, 960, 50_000_000, 2400)
        input.feed(ShortArray(2397) { 7 }, 2397)
        assertEquals(listOf<Short>(7), samples)
        assertEquals(listOf(true), results)
    }

    @Test fun missingTimestampFallsBackAtCapturedFrameLimit() {
        val input = aligner(1440)
        input.feed(ShortArray(23_999) { 7 }, 23_999)
        assertTrue(samples.isEmpty())
        assertTrue(results.isEmpty())
        input.feed(shortArrayOf(8), 1)
        input.feed(shortArrayOf(9), 1) { error("Timestamp read after fallback") }
        assertEquals(List<Short>(23_999 - 1440) { 7 } + listOf<Short>(8, 9), samples)
        assertEquals(listOf(false), results)
    }

    @Test fun stoppedShortRunReplaysOnceWithFallback() {
        val input = aligner(1)
        input.feed(shortArrayOf(1, 2, 3), 3)
        input.finish()
        input.finish()
        assertEquals(listOf<Short>(2, 3), samples)
        assertEquals(listOf(false), results)
    }

    @Test fun newRunDoesNotReusePreviousTimestamp() {
        repeat(3) {
            val input = aligner()
            feed(input, 30_000_000, 480, 40_000_000, 1920)
            assertTrue(results.isEmpty())
        }
    }

    private fun alignmentSkipFrames(outNanos: Long, outFrame: Long, inNanos: Long, inFrame: Long): Long {
        var produced = 0L
        val input = StartupAlignment(0, 0, { assertTrue(it) }) { _, count, _ -> produced += count }
        input.feed(shortArrayOf(1), 1) {
            StreamTime(outNanos - 1, outFrame - 1) to StreamTime(inNanos, inFrame)
        }
        input.feed(ShortArray(24_000) { 1 }, 24_000) {
            StreamTime(outNanos, outFrame) to StreamTime(inNanos, inFrame)
        }
        return 24_001 - produced
    }

    @Test
    fun alignmentSkipsInputCapturedBeforeOutputStart() {
        // Output frame 480 was presented at 30 ms, so output frame 0 was presented at 20 ms.
        // Input frame 1920 was captured at 40 ms, so input frame 0 was captured at 0 ms.
        // The 20 ms of input before the output start is 960 frames.
        val skip = alignmentSkipFrames(outNanos = 30_000_000, outFrame = 480, inNanos = 40_000_000, inFrame = 1920)
        assertEquals(960L, skip)
    }

    @Test
    fun alignmentIsNegativeWhenInputStartsLate() {
        // Input started 10 ms after output frame 0 was presented: 480 frames of padding needed.
        val skip = alignmentSkipFrames(outNanos = 30_000_000, outFrame = 480, inNanos = 30_000_000, inFrame = 0)
        assertEquals(-480L, skip)
    }

    @Test
    fun warmZenfoneInputStarts85MsLate() {
        val skip = alignmentSkipFrames(
            outNanos = 200_000_000, outFrame = 9600,
            inNanos = 185_000_000, inFrame = 4800,
        )
        assertEquals(-4080L, skip)
    }

    @Test
    fun equalStartTimesNeedNoAlignment() {
        assertEquals(0L, alignmentSkipFrames(200_000_000, 9600, 100_000_000, 4800))
    }
}
