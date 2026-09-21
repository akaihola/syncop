package fi.kaihola.syncop.audio

import org.junit.Assert.*
import org.junit.Test

class StartupAlignmentTest {
    @Test fun waitsForAdvancingFrameAndTime() {
        val alignment = StartupAlignment()
        assertNull(alignment.observe(30_000_000, 480, 40_000_000, 1920))
        assertNull(alignment.observe(30_000_000, 480, 50_000_000, 2400))
        assertEquals(960L, alignment.observe(40_000_000, 960, 50_000_000, 2400))
    }

    @Test fun lateInputKeepsNegativeAlignment() {
        val alignment = StartupAlignment()
        assertNull(alignment.observe(30_000_000, 480, 30_000_000, 0))
        assertEquals(-480L, alignment.observe(40_000_000, 960, 40_000_000, 480))
        assertEquals(-240L, initialInputSkip(-480, 480, 240))
    }

    @Test fun missingTimestampFallsBackAtCapturedFrameLimit() {
        assertNull(initialInputSkip(null, 23_999, 1440))
        assertEquals(1440L, initialInputSkip(null, 24_000, 1440))
        assertEquals(2400L, initialInputSkip(960, 480, 1440))
    }

    @Test fun newRunDoesNotReusePreviousTimestamp() {
        repeat(3) {
            assertNull(StartupAlignment().observe(30_000_000, 480, 40_000_000, 1920))
        }
    }
}
