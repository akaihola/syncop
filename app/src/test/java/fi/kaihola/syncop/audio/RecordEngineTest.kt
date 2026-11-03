package fi.kaihola.syncop.audio

import fi.kaihola.syncop.model.Session
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordEngineTest {
    private fun aligned(alignment: Long?, latency: Long, prefix: ShortArray = shortArrayOf()): ShortArray {
        val session = Session()
        session.append(prefix, prefix.size)
        val input = StartupAlignment(session.length, latency, {}) { samples, count, frame ->
            assertEquals(session.length, frame)
            session.append(samples, count)
        }
        // The first two chunks stand for input held while timestamps were unavailable.
        input.feed(shortArrayOf(1, 2, 3), 3) {
            StreamTime(100_000_000, 4800) to StreamTime(100_000_000, 4800 + (alignment ?: 0))
        }
        input.feed(shortArrayOf(4, 5, 6), 3) {
            if (alignment == null) null to null
            else StreamTime(200_000_000, 9600) to StreamTime(200_000_000, 9600 + alignment)
        }
        input.feed(shortArrayOf(7, 8, 99), 2)
        input.finish()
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

    @Test
    fun engineDeliversEstimateInsteadOfBleedFrame() {
        val pcm = ShortArray(144_000)
        for (click in 24_000..120_000 step 24_000) ClickSynth.mixInto(pcm, click + 1440, 0.3f)
        var captured = 0
        var reads = 0
        val input = object : AudioInput by FakeInput() {
            override fun read(data: ShortArray): Int {
                // Output is queued before capture starts; its clock follows presented frames.
                if (reads++ < 5) return 0
                val count = minOf(data.size, pcm.size - captured)
                pcm.copyInto(data, 0, captured, captured + count)
                captured += count
                return count
            }
            override fun timestamp() = StreamTime(captured * 1_000_000_000L / 48_000, captured.toLong())
        }
        val fakeOutput = FakeOutput()
        val output = object : AudioOutput by fakeOutput {
            override fun timestamp() = StreamTime(captured * 1_000_000_000L / 48_000, captured.toLong())
        }
        val values = java.util.concurrent.CopyOnWriteArrayList<Any>()
        val estimateReady = java.util.concurrent.CountDownLatch(1)
        val ended = java.util.concurrent.CountDownLatch(1)
        val statuses = java.util.concurrent.CopyOnWriteArrayList<RunStatus>()
        val engine = RecordEngine(Session(), { 120 }, { fi.kaihola.syncop.model.ClickDensity.QUARTER }, { 480 },
            {}, {}, { values.add(it); estimateReady.countDown() }, {},
            { statuses.add(it); if (it.state == RunState.STOPPED || it.state == RunState.ERROR) ended.countDown() },
            { input }, { output })
        engine.start()
        try {
            org.junit.Assert.assertTrue("No estimate callback: $statuses", estimateReady.await(4, java.util.concurrent.TimeUnit.SECONDS))
        } finally {
            engine.stop()
            org.junit.Assert.assertTrue("Recording did not stop", ended.await(4, java.util.concurrent.TimeUnit.SECONDS))
        }
        org.junit.Assert.assertTrue("Callback returned a bleed frame: ${values.first()}", values.first() is Float)
        assertEquals(30f, values.first() as Float, 0.25f)
    }
    @Test
    fun captureLimitStopsAtExactFrameAndReleasesBothStreams() {
        val session = Session(captureLimit = 1001)
        val input = FakeInput()
        val output = FakeOutput()
        val ended = java.util.concurrent.CountDownLatch(1)
        val states = java.util.concurrent.CopyOnWriteArrayList<RunStatus>()
        val engine = RecordEngine(session, { 120 }, { fi.kaihola.syncop.model.ClickDensity.QUARTER }, { 0 },
            { session.addClick(it) }, {}, {}, {},
            { states.add(it); if (it.state == RunState.STOPPED || it.state == RunState.ERROR) ended.countDown() },
            { input }, { output })
        engine.start()
        try {
            org.junit.Assert.assertTrue("Capture did not stop: $states", ended.await(5, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(RunState.STOPPED, states.last().state)
            assertEquals(1001L, session.length)
            assertEquals(1001L, session.runs.single().endFrame)
            assertEquals(1, input.released.get())
            assertEquals(1, output.released.get())
            org.junit.Assert.assertTrue(session.clicks.all { it < session.length })
        } finally { engine.stop() }
    }

}
