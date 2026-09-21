package fi.kaihola.syncop.audio

import fi.kaihola.syncop.model.SAMPLE_RATE

/** Wait for output timestamps to advance before using their clock mapping. */
internal class StartupAlignment {
    private var outputFrame: Long? = null
    private var outputNanos = 0L

    fun observe(outNanos: Long, outFrame: Long, inNanos: Long, inFrame: Long): Long? {
        val previous = outputFrame
        val advances = previous != null && outFrame > previous && outNanos > outputNanos
        outputFrame = outFrame
        outputNanos = outNanos
        if (!advances || outFrame <= 0 || inFrame < 0) return null
        return alignmentSkipFrames(outNanos, outFrame, inNanos, inFrame)
    }
}

/** Fall back after 500 ms of captured input, not 500 ms of wall-clock time. */
internal fun initialInputSkip(alignment: Long?, heldFrames: Int, appliedFrames: Long): Long? {
    if (alignment == null && heldFrames < SAMPLE_RATE / 2) return null
    return (alignment ?: 0L) + appliedFrames
}
