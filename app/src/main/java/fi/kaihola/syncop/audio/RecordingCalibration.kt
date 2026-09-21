package fi.kaihola.syncop.audio

/** Collect complete, isolated click windows on the session time line. */
internal class RecordingCalibration {
    private val calibration = Calibration()
    private val pending = ArrayDeque<Long>()
    private val window = ShortArray(calibration.searchFrames)
    private var fill = -1
    private var click = 0L
    private var appliedFrames = 0L

    val estimateMs: Float? get() = calibration.estimateMs

    fun reset(totalAppliedFrames: Long) {
        calibration.reset()
        synchronized(pending) { pending.clear() }
        fill = -1
        appliedFrames = totalAppliedFrames
    }

    fun addClick(frame: Long, previous: Long?, next: Long) {
        // Include the full burst so a previous click's tail cannot enter the window.
        val separation = window.size + ClickSynth.template.size
        if (next - frame < separation ||
            (previous != null && frame - previous < separation)) return
        synchronized(pending) { pending.addLast(frame) }
    }

    fun feed(data: ShortArray, count: Int, startFrame: Long, aligned: Boolean = true, onBleed: (Long) -> Unit) {
        if (!aligned) {
            synchronized(pending) { pending.clear() }
            fill = -1
            return
        }
        for (i in 0 until count) {
            val frame = startFrame + i
            if (fill < 0) {
                val next = synchronized(pending) {
                    while (pending.isNotEmpty() && pending.first() - calibration.leadFrames < frame) {
                        pending.removeFirst()
                    }
                    pending.firstOrNull()?.takeIf { it - calibration.leadFrames == frame }
                        ?.also { pending.removeFirst() }
                } ?: continue
                click = next
                fill = 0
            }
            window[fill++] = data[i]
            if (fill == window.size) {
                fill = -1
                calibration.analyse(window, appliedFrames)?.let { onBleed(click + it) }
            }
        }
    }
}
