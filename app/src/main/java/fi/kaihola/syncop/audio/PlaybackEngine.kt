package fi.kaihola.syncop.audio

import fi.kaihola.syncop.model.SAMPLE_RATE
import fi.kaihola.syncop.model.Session

/** Streams the session from a start frame, optionally mixing the clicks back in. */
class PlaybackEngine(
    private val session: Session,
    private val withClicks: () -> Boolean,
    private val onProgress: (Long) -> Unit,
    private val onFinished: () -> Unit,
    onState: (RunStatus) -> Unit = {},
    private val outputFactory: () -> AudioOutput = { AndroidAudio.output(false) },
) {
    private val run = AudioRun(onState)
    val isRunning get() = run.busy

    fun start(fromFrame: Long) = run.start { loop(fromFrame.coerceIn(0, session.length)) }
    fun stop() = run.stop()

    private fun loop(fromFrame: Long) {
        var output: AudioOutput? = null
        var finished = false
        try {
            output = outputFactory()
            if (!run.active) return
            output.start()
            run.started()
            val progress = StreamProgress()
            val chunk = ShortArray(SAMPLE_RATE / 50)
            var frame = fromFrame
            while (run.active && frame < session.length) {
                val count = minOf(chunk.size.toLong(), session.length - frame).toInt()
                session.read(frame, chunk, count)
                if (withClicks()) mixClicks(chunk, frame)
                var offset = 0
                while (run.active && offset < count) {
                    val written = output.write(chunk, offset, count - offset)
                    progress.update(written, count - offset, "Speaker write")
                    offset += written
                    onProgress((fromFrame + output.head).coerceIn(fromFrame, frame + offset))
                    if (written == 0) run.pause()
                }
                frame += offset
            }
            // Drain only accepted frames. Cancellation also ends this wait.
            val drain = StreamProgress()
            var previousHead = output.head
            while (run.active && fromFrame + output.head < frame) {
                val head = output.head
                drain.update(if (head > previousHead) 1 else 0, 1, "Speaker playback")
                previousHead = head
                onProgress((fromFrame + head).coerceIn(fromFrame, frame))
                run.pause()
            }
            finished = run.active && frame == session.length
            if (finished) onProgress(frame)
        } finally {
            run.stop()
            output?.let { run.close(it::stop, it::release) }
        }
        if (finished) onFinished()
    }

    private fun mixClicks(chunk: ShortArray, frame: Long) {
        val clicks = session.clicks
        val len = ClickSynth.template.size
        var idx = clicks.binarySearch(frame - len)
        if (idx < 0) idx = -idx - 1
        while (idx < clicks.size && clicks[idx] < frame + chunk.size) {
            ClickSynth.mixInto(chunk, (clicks[idx] - frame).toInt(), 0.7f)
            idx++
        }
    }
}
