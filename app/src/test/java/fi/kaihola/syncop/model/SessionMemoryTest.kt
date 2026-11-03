package fi.kaihola.syncop.model

import org.junit.Assert.*
import org.junit.Test

class SessionMemoryTest {
    @Test fun captureBoundaryAndEraseReleaseAllBlocks() {
        val session = Session(5)
        assertEquals(3, session.appendCaptured(shortArrayOf(1, 2, 3), 3))
        assertEquals(2, session.appendCaptured(shortArrayOf(4, 5, 6), 3))
        assertEquals(0, session.appendCaptured(shortArrayOf(7), 1))
        assertArrayEquals(shortArrayOf(1, 2, 3, 4, 5), session.pcmCopy())
        session.append(ShortArray(PCM_BLOCK_FRAMES * 3), PCM_BLOCK_FRAMES * 3)
        assertEquals(4L * PCM_BLOCK_FRAMES, session.capacityFrames)
        session.clear()
        assertEquals(0L, session.capacityFrames)
        session.append(shortArrayOf(9), 1)
        assertEquals(PCM_BLOCK_FRAMES.toLong(), session.capacityFrames)
        assertEquals(9.toShort(), session.sample(0))
    }

    @Test fun snapshotsKeepAudioAndRunRecordsAcrossAppendAndErase() {
        val session = Session()
        session.beginRun(ClickDensity.EIGHTH)
        session.append(ShortArray(PCM_BLOCK_FRAMES + 1) { it.toShort() }, PCM_BLOCK_FRAMES + 1)
        session.addClick(10)
        session.endRun()
        val snapshot = session.snapshot()
        session.append(shortArrayOf(33), 1)
        assertEquals(0.toShort(), snapshot.sample(snapshot.length))
        session.clear()
        assertEquals(PCM_BLOCK_FRAMES + 1L, snapshot.length)
        assertEquals(PCM_BLOCK_FRAMES.toShort(), snapshot.sample(PCM_BLOCK_FRAMES.toLong()))
        assertEquals(ClickDensity.EIGHTH, snapshot.runs.single().clickDensity)
        assertEquals(listOf(10L), snapshot.clicks)
    }

    @Test fun markerLookupReadsOnlyLogarithmicBoundsAndVisibleAttacks() {
        var reads = 0
        val attacks = object : AbstractList<Onset>() {
            override val size = 1_000_000
            override fun get(index: Int): Onset {
                reads++
                return Onset(index * 100L, null)
            }
        }
        assertEquals(listOf(50000000L, 50000100L, 50000200L),
            onsetRange(attacks, 50000000, 50000300).map { it.frame })
        assertTrue("Read $reads attacks outside the view", reads <= 45)
        assertTrue(onsetRange(attacks, -100, 0).isEmpty())
        assertTrue(onsetRange(attacks, 100000000, 100000100).isEmpty())
    }
}
