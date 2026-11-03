package fi.kaihola.syncop.audio

import fi.kaihola.syncop.model.SAMPLE_RATE
import fi.kaihola.syncop.model.ClickDensity
import fi.kaihola.syncop.model.Session

/** One worker pumps nonblocking microphone input and metronome output. */
class RecordEngine(
    private val session: Session,
    private val tempoBpm: () -> Int,
    private val clickDensity: () -> ClickDensity,
    private val latencyFrames: () -> Long,
    private val onClick: (Long) -> Unit,
    private val onOnset: (Long) -> Unit,
    private val onBleed: (Long) -> Unit,
    private val onProgress: (Long) -> Unit,
    onState: (RunStatus) -> Unit = {},
    private val inputFactory: () -> AudioInput = { AndroidAudio.input() },
    private val outputFactory: () -> AudioOutput = { AndroidAudio.output(true) },
) {
    private val run = AudioRun(onState)
    private val detector = OnsetDetector()
    private val calibration = RecordingCalibration()
    private var timestampAligned = false
    val calibrationMs: Float? get() = calibration.estimateMs
    val isRunning get() = run.busy

    fun start() = run.start { loop() }
    fun stop() = run.stop()

    private fun loop() {
        var output: AudioOutput? = null
        var record: AudioInput? = null
        try {
            Thread.currentThread().priority = Thread.MAX_PRIORITY
            val start = session.length
            detector.reset(start)
            val latency = latencyFrames()
            calibration.reset(latency)
            timestampAligned = false
            val density = clickDensity()
            synchronized(session) { session.beginRun(density) }
            val clicks = RecordingClicks(start) { density.framesAt(tempoBpm()) }
            output = outputFactory()
            if (!run.active) return
            record = inputFactory()
            if (!run.active) return
            output.start()
            if (!run.active) return
            record.start()
            run.started()
            val inputChunk = ShortArray(SAMPLE_RATE / 100)
            val outputChunk = ShortArray(SAMPLE_RATE / 100)
            val readProgress = StreamProgress()
            val writeProgress = StreamProgress()
            val alignment = StartupAlignment()
            val held = ArrayList<ShortArray>()
            var heldFrames = 0
            var input: AlignedInput? = null
            var frame = start
            var offset = outputChunk.size
            var pending = emptyList<RecordingClick>()
            while (run.active) {
                if (offset == outputChunk.size) {
                    pending = clicks.render(outputChunk, frame)
                    offset = 0
                }
                val written = output.write(outputChunk, offset, outputChunk.size - offset)
                writeProgress.update(written, outputChunk.size - offset, "Speaker write")
                val acceptedEnd = frame + offset + written
                for (click in pending) {
                    if (click.frame >= frame + offset && click.frame < acceptedEnd) {
                        calibration.addClick(click.frame, click.previous, click.next)
                        onClick(click.frame)
                    }
                }
                offset += written
                if (offset == outputChunk.size) frame += outputChunk.size

                val count = record.read(inputChunk)
                readProgress.update(count, inputChunk.size, "Microphone read")
                if (count > 0) {
                    if (input == null) {
                        held.add(inputChunk.copyOf(count))
                        heldFrames += count
                        val out = output.timestamp()
                        val inp = record.timestamp()
                        val align = if (out != null && inp != null)
                            alignment.observe(out.nanos, out.frame, inp.nanos, inp.frame) else null
                        val skip = initialInputSkip(align, heldFrames, latency)
                        if (skip != null) {
                            timestampAligned = align != null
                            input = AlignedInput(start, skip, ::consume)
                            for (chunk in held) input.feed(chunk, chunk.size)
                            held.clear()
                        }
                    } else input.feed(inputChunk, count)
                }
                if (written == 0 && count == 0) run.pause()
            }
            // A short stopped run still keeps its input, with the fallback correction.
            if (input == null) {
                val fallback = AlignedInput(start, latency, ::consume)
                for (chunk in held) fallback.feed(chunk, chunk.size)
            }
        } finally {
            run.stop()
            record?.let { run.close(it::stop, it::release) }
            output?.let { run.close(it::stop, it::release) }
            synchronized(session) {
                session.endRun()
                session.clicks.sort()
            }
        }
    }

    private fun consume(samples: ShortArray, count: Int, frame: Long) {
        synchronized(session) {
            session.append(samples, count)
            calibration.feed(samples, count, frame, timestampAligned) { bleed ->
                onBleed(bleed)
                detector.maskUntil(bleed + ClickSynth.template.size * 3)
            }
            detector.feed(samples, count, onOnset)
        }
        onProgress(frame + count)
    }
}

internal data class RecordingClick(val frame: Long, val previous: Long?, val next: Long)

/** Keep the previous tail separate from the next click and live tempo. */
internal class RecordingClicks(start: Long, private val interval: () -> Long) {
    private var next = start + interval()
    private var previous: Long? = null
    fun render(chunk: ShortArray, frame: Long): List<RecordingClick> {
        chunk.fill(0)
        previous?.takeIf { it >= frame - ClickSynth.template.size }?.let { ClickSynth.mixInto(chunk, (it - frame).toInt()) }
        val events = ArrayList<RecordingClick>()
        while (next < frame + chunk.size) {
            ClickSynth.mixInto(chunk, (next - frame).toInt())
            val following = next + interval()
            events.add(RecordingClick(next, previous, following))
            previous = next
            next = following
        }
        return events
    }
}

/** Applies the signed startup shift once, across input chunks. */
internal class AlignedInput(
    startFrame: Long,
    private var skip: Long,
    private val consume: (ShortArray, Int, Long) -> Unit,
) {
    private var frame = startFrame

    fun feed(data: ShortArray, count: Int) {
        if (skip < 0) {
            val pad = ShortArray((-skip).toInt())
            consume(pad, pad.size, frame)
            frame += pad.size
            skip = 0
        }
        val offset = minOf(skip, count.toLong()).toInt()
        skip -= offset
        val n = count - offset
        if (n <= 0) return
        val samples = if (offset == 0) data else data.copyOfRange(offset, count)
        consume(samples, n, frame)
        frame += n
    }
}
