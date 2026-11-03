package fi.kaihola.syncop.model

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable

const val SAMPLE_RATE = 48_000
const val MAX_CAPTURE_FRAMES = SAMPLE_RATE * 60L * 10
internal const val PCM_BLOCK_FRAMES = 8192

/** One detected attack in the recording. */
data class Onset(val frame: Long, val deviationMs: Float?)

/** One recording run. The end frame is exclusive; the first click is the grid origin. */
@Serializable
data class RecordingRun(
    val startFrame: Long,
    val endFrame: Long,
    val clickDensity: ClickDensity,
    val firstClickFrame: Long? = null,
)

/**
 * The recorded session: mono PCM16 audio plus the click grid and detected attacks.
 * Frame indices are positions in [pcm]. Clicks are the source of truth for scoring,
 * with run records to retain musical phase and click density.
 */
class Session(val captureLimit: Long = MAX_CAPTURE_FRAMES) {
    private val pcm = ArrayList<ShortArray>()
    private var sharedTail = false
    internal val capacityFrames: Long get() = pcm.size.toLong() * PCM_BLOCK_FRAMES
    var length = 0L
        private set
    val clicks = ArrayList<Long>()
    val onsets = ArrayList<Onset>()
    val runs = ArrayList<RecordingRun>()
    var legacyDensity: ClickDensity? = null
        internal set
    private var recording = false

    fun beginRun(density: ClickDensity) {
        check(!recording)
        runs.add(RecordingRun(length, length, density))
        recording = true
    }

    fun endRun() {
        if (!recording) return
        recording = false
        clicks.removeAll { it >= length }
        val run = runs.last()
        if (run.endFrame == run.startFrame) runs.removeAt(runs.lastIndex)
        else runs[runs.lastIndex] = run.copy(firstClickFrame = clicks.firstOrNull { it in run.startFrame until run.endFrame })
    }

    val durationSeconds: Double get() = length.toDouble() / SAMPLE_RATE

    fun append(samples: ShortArray, count: Int) {
        require(count in 0..samples.size)
        var offset = 0
        while (offset < count) {
            val block = (length / PCM_BLOCK_FRAMES).toInt()
            val within = (length % PCM_BLOCK_FRAMES).toInt()
            if (block == pcm.size) pcm.add(ShortArray(PCM_BLOCK_FRAMES))
            else if (sharedTail) pcm[block] = pcm[block].copyOf()
            sharedTail = false
            val size = minOf(count - offset, PCM_BLOCK_FRAMES - within)
            System.arraycopy(samples, offset, pcm[block], within, size)
            offset += size
            length += size
        }
        if (recording) runs[runs.lastIndex] = runs.last().copy(endFrame = length)
    }

    /** Apply the capture limit only to new microphone input, never to restored audio. */
    fun appendCaptured(samples: ShortArray, count: Int): Int {
        val accepted = minOf(count.toLong(), (captureLimit - length).coerceAtLeast(0)).toInt()
        append(samples, accepted)
        return accepted
    }

    fun sample(frame: Long): Short = if (frame in 0 until length) pcm[(frame / PCM_BLOCK_FRAMES).toInt()][(frame % PCM_BLOCK_FRAMES).toInt()] else 0

    /** Copy [count] frames starting at [from] into [dest], zero-padding beyond the end. */
    fun read(from: Long, dest: ShortArray, count: Int) {
        for (i in 0 until count) dest[i] = sample(from + i)
    }

    /** Peak absolute amplitude (0..1) over [from, to). */
    fun peak(from: Long, to: Long): Float {
        var max = 0
        val start = from.coerceAtLeast(0).toInt()
        val end = to.coerceAtMost(length).toInt()
        for (i in start until end) {
            val v = abs(sample(i.toLong()).toInt())
            if (v > max) max = v
        }
        return max / 32768f
    }

    fun addClick(frame: Long) {
        clicks.add(frame)
        if (recording && runs.last().firstClickFrame == null) {
            runs[runs.lastIndex] = runs.last().copy(firstClickFrame = frame)
        }
    }

    fun addOnset(frame: Long, grid: MeasurementGrid = MeasurementGrid.QUARTER, clickDensity: ClickDensity = ClickDensity.QUARTER) {
        onsets.add(Onset(frame, deviationMs(frame, grid, clickDensity)))
    }

    /** Signed distance in ms from [frame] to the nearest click, or null if no clicks. */
    fun deviationMs(frame: Long): Float? {
        if (clicks.isEmpty()) return null
        var idx = clicks.binarySearch(frame)
        if (idx < 0) idx = -idx - 1
        var best: Long? = null
        for (i in listOf(idx - 1, idx)) {
            val c = clicks.getOrNull(i) ?: continue
            if (best == null || abs(frame - c) < abs(frame - best)) best = c
        }
        return best?.let { (frame - it) * 1000f / SAMPLE_RATE }
    }

    fun deviationMs(frame: Long, grid: MeasurementGrid, clickDensity: ClickDensity): Float? {
        val run = runs.firstOrNull { frame in it.startFrame until it.endFrame }
        if (run != null) return runDeviation(frame, grid, run)
        if (runs.isNotEmpty() && frame >= runs.first().startFrame) return null
        // No run history exists for this part of the recording.
        val legacyClicks = clicks.filter { it < (runs.firstOrNull()?.startFrame ?: Long.MAX_VALUE) }
        return legacyDeviation(frame, grid, legacyDensity ?: clickDensity, legacyClicks)
    }

    private fun runDeviation(frame: Long, grid: MeasurementGrid, run: RecordingRun): Float? {
        val origin = run.firstClickFrame ?: return null
        val runClicks = clicks.filter { it >= origin && it < run.endFrame }
        if (runClicks.size < 2) return null // There is no measured beat period.
        var index = runClicks.binarySearch(frame)
        if (index < 0) index = -index - 2
        index = index.coerceIn(0, runClicks.lastIndex - 1)
        val interval = runClicks[index + 1] - runClicks[index]
        val clicksPerLine = run.clickDensity.denominator.toDouble() / grid.denominator
        val position = index + (frame - runClicks[index]).toDouble() / interval
        val lower = floor(position / clicksPerLine) * clicksPerLine
        val lines = listOf(lower + clicksPerLine, lower).map { linePosition ->
            // Convert each candidate with its own local tempo, including the ends.
            val lineIndex = floor(linePosition).toInt().coerceIn(0, runClicks.lastIndex - 1)
            runClicks[lineIndex] +
                (linePosition - lineIndex) * (runClicks[lineIndex + 1] - runClicks[lineIndex])
        }
        val line = lines.minBy { abs(frame - it) }
        return ((frame - line) * 1000 / SAMPLE_RATE).toFloat()
    }

    private fun legacyDeviation(frame: Long, grid: MeasurementGrid, clickDensity: ClickDensity, clicks: List<Long>): Float? {
        if (clicks.isEmpty()) return null
        if (grid == MeasurementGrid.WHOLE || clicks.size < 2) {
            val nearest = clicks.minBy { abs(frame - it) }
            return (frame - nearest) * 1000f / SAMPLE_RATE
        }
        var index = clicks.binarySearch(frame)
        if (index < 0) index = (-index - 1).coerceIn(0, clicks.lastIndex)
        val anchor = clicks[index]
        val interval = if (index > 0) anchor - clicks[index - 1] else clicks[1] - anchor
        val step = (interval.toDouble() * clickDensity.denominator / grid.denominator).roundToLong().coerceAtLeast(1)
        val line = anchor + ((frame - anchor).toDouble() / step).roundToLong() * step
        return (frame - line) * 1000f / SAMPLE_RATE
    }

    fun updateOnsetDeviations(grid: MeasurementGrid, clickDensity: ClickDensity) {
        for (i in onsets.indices) {
            val onset = onsets[i]
            onsets[i] = onset.copy(deviationMs = deviationMs(onset.frame, grid, clickDensity))
        }
    }

    fun clear() {
        pcm.clear()
        pcm.trimToSize()
        sharedTail = false
        length = 0
        clicks.clear()
        clicks.trimToSize()
        onsets.clear()
        onsets.trimToSize()
        runs.clear()
        runs.trimToSize()
        legacyDensity = null
        recording = false
    }

    fun pcmCopy(): ShortArray = ShortArray(length.toInt()).also { read(0, it, it.size) }

    fun load(samples: ShortArray, clicks: List<Long>, onsets: List<Onset>, runs: List<RecordingRun> = emptyList(), legacyDensity: ClickDensity? = null) {
        clear()
        append(samples, samples.size)
        this.clicks.addAll(clicks)
        this.onsets.addAll(onsets)
        this.runs.addAll(runs)
        this.legacyDensity = legacyDensity
    }

    /** Share completed blocks. A later append copies only the shared tail block. */
    fun snapshot(): Session = synchronized(this) {
        Session().also { copy ->
            copy.pcm.addAll(pcm)
            copy.length = length
            copy.clicks.addAll(clicks)
            copy.onsets.addAll(onsets)
            copy.runs.addAll(runs)
            copy.legacyDensity = legacyDensity
            sharedTail = true
            copy.sharedTail = true
        }
    }

    fun replaceWith(source: Session) {
        clear()
        pcm.addAll(source.pcm)
        length = source.length
        clicks.addAll(source.clicks)
        onsets.addAll(source.onsets)
        runs.addAll(source.runs)
        legacyDensity = source.legacyDensity
        sharedTail = true
        source.sharedTail = true
    }

    /** Attacks must be in frame order. Return only the requested half-open range. */
    fun visibleOnsets(from: Long, to: Long): List<Onset> = onsetRange(onsets, from, to)
}

internal fun onsetRange(onsets: List<Onset>, from: Long, to: Long): List<Onset> {
    fun lowerBound(frame: Long): Int {
        var low = 0
        var high = onsets.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (onsets[mid].frame < frame) low = mid + 1 else high = mid
        }
        return low
    }
    val start = lowerBound(from)
    val end = lowerBound(to).coerceAtLeast(start)
    return onsets.subList(start, end).toList()
}
