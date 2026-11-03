package fi.kaihola.syncop.audio

import fi.kaihola.syncop.model.SAMPLE_RATE
import org.junit.Assert.*
import org.junit.Test

class RecordingCalibrationTest {
    private fun runClicks(
        calibration: RecordingCalibration,
        start: Long = 0,
        lag: Int = 1440,
        spacing: Int = SAMPLE_RATE / 2,
        count: Int = 4,
        chunkSize: Int = 479,
    ): List<Long> {
        val pcm = ShortArray(spacing * (count + 1))
        val clicks = (1..count).map { start + it * spacing }
        for ((i, click) in clicks.withIndex()) {
            calibration.addClick(click, clicks.getOrNull(i - 1), click + spacing)
            ClickSynth.mixInto(pcm, (click - start).toInt() + lag, 0.3f)
        }
        val found = mutableListOf<Long>()
        var estimates = 0
        for (offset in pcm.indices step chunkSize) {
            val chunk = pcm.copyOfRange(offset, minOf(offset + chunkSize, pcm.size))
            calibration.feed(chunk, chunk.size, start + offset) { frame, estimate ->
                found.add(frame)
                assertEquals(calibration.estimateMs, estimate)
                if (estimate != null) estimates++
            }
        }
        assertEquals((found.size - 2).coerceAtLeast(0), estimates)
        return found
    }

    @Test fun estimateStaysStableAcrossRunsAndManualOffsets() {
        val calibration = RecordingCalibration()
        for (manualMs in listOf(0, 10, -10, -50)) {
            var autoFrames = 1440L
            repeat(6) { run ->
                val total = (autoFrames + manualMs * 48).coerceAtLeast(0)
                calibration.reset(total)
                calibration.setAlignment(true)
                val start = if (run % 2 == 0) 0L else 480_000L
                val found = runClicks(calibration, start, (1440 - total).toInt())
                assertEquals(4, found.size)
                assertEquals((start + 24_000 + 1440 - total).toDouble(), found.first().toDouble(), 10.0)
                assertEquals(30f, calibration.estimateMs!!, 0.25f)
                autoFrames = (calibration.estimateMs!! * 48).toLong()
            }
        }
    }

    @Test fun resetDropsPartialWindowAndQueuedClicks() {
        val calibration = RecordingCalibration()
        calibration.reset(0)
        calibration.setAlignment(true)
        calibration.addClick(24_000, null, 48_000)
        calibration.addClick(48_000, 24_000, 72_000)
        calibration.feed(ShortArray(24_000), 24_000, 0) { _, _ -> fail("Incomplete window") }
        calibration.reset(0)
        calibration.setAlignment(true)
        val silence = ShortArray(96_000)
        calibration.feed(silence, silence.size, 0) { _, _ -> fail("Old window survived reset") }
        assertNull(calibration.estimateMs)
        assertEquals(4, runClicks(calibration).size)
        assertEquals(30f, calibration.estimateMs!!, 0.25f)
    }

    @Test fun lateWindowCannotBecomeAnEstimate() {
        val calibration = RecordingCalibration()
        calibration.reset(0)
        calibration.setAlignment(true)
        calibration.addClick(24_000, null, 48_000)
        val pcm = ShortArray(24_000)
        ClickSynth.mixInto(pcm, 1440, 0.3f)
        calibration.feed(pcm, pcm.size, 24_000) { _, _ -> fail("Window started after its lead") }
        assertNull(calibration.estimateMs)
    }

    @Test fun denseClicksDoNotProduceAnAmbiguousEstimate() {
        val calibration = RecordingCalibration()
        calibration.reset(0)
        calibration.setAlignment(true)
        assertTrue(runClicks(calibration, spacing = 2400, count = 30).isEmpty())
        assertNull(calibration.estimateMs)
    }

    @Test fun zeroOneOrTwoDetectionsDoNotProduceANewEstimate() {
        val calibration = RecordingCalibration()
        for (count in 0..2) {
            calibration.reset(1440)
            calibration.setAlignment(true)
            assertEquals(count, runClicks(calibration, lag = 0, count = count).size)
            assertNull(calibration.estimateMs)
        }
    }

    @Test fun fallbackDiscardsPendingWindowsWithoutAnEstimate() {
        val calibration = RecordingCalibration()
        calibration.reset(1440)
        calibration.addClick(24_000, null, 48_000)
        calibration.setAlignment(false)
        calibration.feed(ShortArray(480), 480, 0) { _, _ -> fail("Fallback calibrated") }
        val pcm = ShortArray(48_000)
        ClickSynth.mixInto(pcm, 24_000, 0.3f)
        calibration.feed(pcm, pcm.size, 0) { _, _ -> fail("Fallback retained a pending click") }
        assertNull(calibration.estimateMs)
    }

    @Test fun fallbackRemainsDisabledForTheWholeRun() {
        val calibration = RecordingCalibration()
        calibration.reset(0)
        calibration.setAlignment(false)
        assertTrue(runClicks(calibration).isEmpty())
        assertNull(calibration.estimateMs)
    }

    @Test(expected = IllegalStateException::class)
    fun alignmentCannotChangeWithinTheRun() {
        val calibration = RecordingCalibration()
        calibration.reset(0)
        calibration.setAlignment(false)
        calibration.setAlignment(true)
    }

    @Test fun firstCalibrationConvergesAndDoesNotShiftWithinTheRun() {
        val calibration = RecordingCalibration()
        calibration.reset(0)
        calibration.setAlignment(true)
        val first = runClicks(calibration)
        for ((index, frame) in first.withIndex()) {
            assertEquals(((index + 1) * 24_000 + 1440).toDouble(), frame.toDouble(), 10.0)
        }
        val applied = (calibration.estimateMs!! * 48).toLong()
        calibration.reset(applied)
        calibration.setAlignment(true)
        val next = runClicks(calibration, lag = (1440 - applied).toInt())
        assertEquals(24_000.0, next.first().toDouble(), 10.0)
        assertEquals(30f, calibration.estimateMs!!, 0.25f)
    }

    @Test fun previousClickTailCannotBecomeANegativeLag() {
        val calibration = RecordingCalibration()
        calibration.reset(0)
        calibration.setAlignment(true)
        // At 222 BPM, a late previous burst extends into the next window.
        val spacing = fi.kaihola.syncop.model.ClickDensity.QUARTER.framesAt(222).toInt()
        assertTrue(runClicks(calibration, spacing = spacing, lag = 249 * 48).isEmpty())
        assertNull(calibration.estimateMs)
    }
}
