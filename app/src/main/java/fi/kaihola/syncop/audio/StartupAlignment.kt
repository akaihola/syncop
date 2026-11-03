package fi.kaihola.syncop.audio

import fi.kaihola.syncop.model.SAMPLE_RATE

/** Hold input until its fixed session shift is known, then replay it in order. */
internal class StartupAlignment(
    private val startFrame: Long,
    private val appliedFrames: Long,
    private val onAlignment: (Boolean) -> Unit,
    private val consume: (ShortArray, Int, Long) -> Unit,
) {
    private var outputFrame: Long? = null
    private var outputNanos = 0L
    private val held = ArrayList<ShortArray>()
    private var heldFrames = 0
    private var input: AlignedInput? = null

    fun feed(
        data: ShortArray,
        count: Int,
        timestamps: () -> Pair<StreamTime?, StreamTime?> = { null to null },
    ) {
        input?.let { it.feed(data, count); return }
        held.add(data.copyOf(count))
        heldFrames += count
        val (out, inp) = timestamps()
        val alignment = if (out != null && inp != null) observe(out, inp) else null
        if (alignment != null || heldFrames >= SAMPLE_RATE / 2) resolve(alignment)
    }

    /** Keep input from a short stopped run with the fallback correction. */
    fun finish() {
        if (input == null) resolve(null)
    }

    private fun observe(out: StreamTime, inp: StreamTime): Long? {
        val previous = outputFrame
        val advances = previous != null && out.frame > previous && out.nanos > outputNanos
        outputFrame = out.frame
        outputNanos = out.nanos
        if (!advances || out.frame <= 0 || inp.frame < 0) return null
        return alignmentSkipFrames(out.nanos, out.frame, inp.nanos, inp.frame)
    }

    private fun resolve(alignment: Long?) {
        onAlignment(alignment != null)
        val aligned = AlignedInput(startFrame, (alignment ?: 0L) + appliedFrames, consume)
        input = aligned
        for (chunk in held) aligned.feed(chunk, chunk.size)
        held.clear()
    }
}

/** Applies the signed startup shift once, across input chunks. */
private class AlignedInput(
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

/**
 * Number of input frames captured before output frame 0 was presented, from one
 * [StreamTime] of each stream on the same monotonic clock. Negative when
 * the input started after output frame 0: the caller must then pad that many frames of
 * silence in front of the input. A warm output stream can start well before the microphone.
 */
private fun alignmentSkipFrames(outNanos: Long, outFrame: Long, inNanos: Long, inFrame: Long): Long {
    val outStartNanos = outNanos - outFrame * 1_000_000_000L / SAMPLE_RATE
    val framesUntilOutStart = (outStartNanos - inNanos) * SAMPLE_RATE / 1_000_000_000L
    return inFrame + framesUntilOutStart
}
