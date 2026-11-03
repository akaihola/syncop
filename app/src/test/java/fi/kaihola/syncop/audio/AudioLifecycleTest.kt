package fi.kaihola.syncop.audio

import fi.kaihola.syncop.model.ClickDensity
import fi.kaihola.syncop.model.Session
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

internal class FakeInput : AudioInput {
    var startError = false
    var result = 480
    var limit = Int.MAX_VALUE
    val reads = AtomicInteger()
    val frames = AtomicInteger()
    val released = AtomicInteger()
    var stopError = false
    var releaseError = false
    var readError = false
    override fun start() { check(!startError) { "input start" } }
    override fun read(data: ShortArray): Int {
        check(!readError) { "read exception" }
        reads.incrementAndGet()
        if (result < 0) return result
        val count = minOf(result, limit - frames.get())
        data.fill(7)
        frames.addAndGet(count)
        return count
    }
    override fun timestamp(): StreamTime? = null
    override fun stop() { check(!stopError) { "input stop" } }
    override fun release() { released.incrementAndGet(); check(!releaseError) { "input release" } }
}

internal class FakeOutput : AudioOutput {
    var startError = false
    var result = 480
    var limit = Int.MAX_VALUE
    var writeError = false
    val samples = ArrayList<Short>()
    val frames = AtomicInteger()
    val released = AtomicInteger()
    override fun start() { check(!startError) { "output start" } }
    override fun write(data: ShortArray, offset: Int, count: Int): Int {
        check(!writeError) { "write exception" }
        if (result < 0) return result
        val accepted = minOf(result, count, limit - frames.get())
        for (i in offset until offset + accepted) samples.add(data[i])
        frames.addAndGet(accepted)
        return accepted
    }
    override fun timestamp(): StreamTime? = null
    override val head get() = frames.get().toLong()
    override fun stop() {}
    override fun release() { released.incrementAndGet() }
}

class AudioLifecycleTest {
    private class Events {
        val states = CopyOnWriteArrayList<RunStatus>()
        val ended = CountDownLatch(1)
        fun accept(status: RunStatus) {
            states.add(status)
            if (status.state == RunState.STOPPED || status.state == RunState.ERROR) ended.countDown()
        }
        fun end(expected: RunState) {
            assertTrue("run did not end", ended.await(4, TimeUnit.SECONDS))
            assertEquals(expected, states.last().state)
            assertEquals(1, states.count { it.state == RunState.STOPPED || it.state == RunState.ERROR })
            assertEquals(RunState.STARTING, states.first().state)
            assertTrue(states.any { it.state == RunState.STOPPING })
        }
    }

    private fun record(session: Session, input: FakeInput, output: FakeOutput, events: Events) = RecordEngine(
        session, { 300 }, { ClickDensity.SIXTEENTH }, { 0 },
        { session.addClick(it) }, {}, {}, {}, events::accept, { input }, { output },
    )

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
        while (!condition() && System.nanoTime() < deadline) Thread.sleep(1)
        assertTrue("condition timed out", condition())
    }

    @Test fun recordingStartAndReadAndWriteFailuresReleaseBothStreamsOnce() {
        repeat(8) { mode ->
            val input = FakeInput().also {
                it.startError = mode == 0
                if (mode == 1) it.result = -6 // A dead audio object.
                it.stopError = mode == 5
                it.releaseError = mode == 6
                it.readError = mode == 7
            }
            val output = FakeOutput().also {
                it.startError = mode == 2
                if (mode == 3) it.result = -6
                it.writeError = mode == 4
            }
            val events = Events()
            val engine = record(Session(), input, output, events)
            engine.start()
            if (mode == 5 || mode == 6) { await { input.reads.get() > 0 }; engine.stop() }
            events.end(RunState.ERROR)
            engine.stop(); engine.stop()
            assertEquals(1, input.released.get())
            assertEquals(1, output.released.get())
            assertFalse(engine.isRunning)
        }
    }

    @Test fun constructionFailureReleasesAlreadyCreatedOutput() {
        val output = FakeOutput()
        val events = Events()
        val engine = RecordEngine(Session(), { 120 }, { ClickDensity.QUARTER }, { 0 }, {}, {}, {}, {},
            events::accept, { error("permission changed") }, { output })
        engine.start()
        events.end(RunState.ERROR)
        assertEquals(1, output.released.get())
        assertFalse(engine.isRunning)
    }

    @Test fun stopDuringConstructionWaitsForCleanupBeforeAnotherStart() {
        val entered = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val output = FakeOutput()
        val events = Events()
        val constructions = AtomicInteger()
        val engine = PlaybackEngine(Session(), { false }, {}, {}, events::accept, {
            constructions.incrementAndGet()
            entered.countDown()
            check(resume.await(2, TimeUnit.SECONDS))
            output
        })
        engine.start(0)
        assertTrue(entered.await(2, TimeUnit.SECONDS))
        engine.stop()
        engine.start(0)
        assertEquals(1, constructions.get())
        resume.countDown()
        events.end(RunState.STOPPED)
        assertEquals(1, output.released.get())
        assertFalse(events.states.any { it.state == RunState.RUNNING })
    }

    @Test fun outputConstructionFailureEndsOnceAndEngineCanStartAgain() {
        val events = Events()
        var fail = true
        val output = FakeOutput()
        val engine = PlaybackEngine(Session(), { false }, {}, {}, events::accept,
            { if (fail) error("route unavailable") else output })
        engine.start(0)
        events.end(RunState.ERROR)
        fail = false
        engine.start(0)
        await { output.released.get() == 1 && !engine.isRunning }
        assertEquals(RunState.STOPPED, events.states.last().state)
    }

    @Test fun unavailableInputDoesNotBlockStopAndRepeatedStopIsSafe() {
        val input = FakeInput().also { it.result = 0 }
        val output = FakeOutput().also { it.result = 0 }
        val events = Events()
        val engine = record(Session(), input, output, events)
        engine.start()
        await { input.reads.get() > 2 }
        val before = System.nanoTime()
        repeat(10) { engine.stop() }
        assertTrue(System.nanoTime() - before < TimeUnit.MILLISECONDS.toNanos(100))
        events.end(RunState.STOPPED)
        assertEquals(1, input.released.get())
        assertEquals(1, output.released.get())
    }

    @Test fun deadStreamWithNoProgressReportsError() {
        val input = FakeInput().also { it.result = 0 }
        val output = FakeOutput().also { it.result = 0 }
        val events = Events()
        record(Session(), input, output, events).start()
        events.end(RunState.ERROR)
        assertTrue(events.states.last().error!!.contains("no progress"))
        assertEquals(1, input.released.get())
        assertEquals(1, output.released.get())
    }

    @Test fun playbackShortWritesKeepEverySampleAndExactFinalLength() {
        val session = Session()
        val pcm = ShortArray(1301) { (it - 600).toShort() }
        session.append(pcm, pcm.size)
        val output = FakeOutput().also { it.result = 73 }
        val events = Events()
        val finished = AtomicInteger()
        val positions = CopyOnWriteArrayList<Long>()
        PlaybackEngine(session, { false }, { positions.add(it) }, { finished.incrementAndGet() },
            events::accept, { output }).start(0)
        events.end(RunState.STOPPED)
        assertArrayEquals(pcm, output.samples.toShortArray())
        assertEquals(1301L, positions.last())
        assertEquals(1, finished.get())
        assertEquals(1, output.released.get())
    }

    @Test fun playbackWriteFailureDoesNotReportNaturalEnd() {
        for (result in listOf(-6, 0)) {
            val session = Session().also { it.append(ShortArray(20), 20) }
            val output = FakeOutput().also { it.result = result }
            val events = Events()
            val finished = AtomicInteger()
            val engine = PlaybackEngine(session, { false }, {}, { finished.incrementAndGet() }, events::accept, { output })
            engine.start(0)
            if (result == 0) { await { events.states.any { it.state == RunState.RUNNING } }; engine.stop() }
            events.end(if (result == 0) RunState.STOPPED else RunState.ERROR)
            assertEquals(0, finished.get())
            assertEquals(1, output.released.get())
        }
    }

    @Test fun resumedDenseRecordingTrimsFutureClicksAndPreservesOrder() {
        val session = Session()
        repeat(3) {
            val input = FakeInput().also { it.limit = 9600 }
            val output = FakeOutput().also { it.limit = 48000; it.result = 137 }
            val events = Events()
            val engine = record(session, input, output, events)
            engine.start()
            await { output.frames.get() == 48000 && input.frames.get() == 9600 }
            engine.stop()
            events.end(RunState.STOPPED)
            assertEquals((it + 1) * 9600L, session.length)
            assertEquals(it + 1, session.runs.size)
            val savedRun = session.runs.last()
            assertEquals(it * 9600L, savedRun.startFrame)
            assertEquals(session.length, savedRun.endFrame)
            assertEquals(ClickDensity.SIXTEENTH, savedRun.clickDensity)
            assertEquals(savedRun.startFrame + 2400, savedRun.firstClickFrame)
            assertTrue(session.clicks.all { click -> click < session.length })
            assertTrue(session.clicks.all { click -> click <= session.length })
            assertEquals(session.clicks.sorted().distinct(), session.clicks)
            assertEquals(1, input.released.get())
            assertEquals(1, output.released.get())
            val expected = ShortArray(48000)
            for (click in 2400 until 48000 step 2400) ClickSynth.mixInto(expected, click)
            assertArrayEquals(expected, output.samples.toShortArray())
        }
    }

    @Test fun tempoChangeAtChunkBoundaryKeepsPreviousTail() {
        var interval = 2800L
        val clicks = RecordingClicks(0) { interval }
        val actual = ShortArray(6240)
        for (frame in 0 until actual.size step 480) {
            if (frame == 2880) interval = 2400
            val chunk = ShortArray(480)
            clicks.render(chunk, frame.toLong())
            chunk.copyInto(actual, frame)
        }
        val expected = ShortArray(actual.size)
        ClickSynth.mixInto(expected, 2800)
        ClickSynth.mixInto(expected, 5600)
        assertArrayEquals(expected, actual)
    }
}
