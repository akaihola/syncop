package fi.kaihola.syncop.model

import kotlin.math.abs
import kotlin.math.roundToLong
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class RunScoringTest(private val density: ClickDensity, private val grid: MeasurementGrid) {
    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0} clicks, {1} grid")
        fun parameters() = ClickDensity.entries.flatMap { density ->
            MeasurementGrid.entries.map { grid -> arrayOf(density, grid) }
        }
    }

    @Test fun allClicksAndOffsetsKeepTheFirstQuarterBeatPhase() {
        val interval = density.framesAt(120)
        val origin = interval
        val session = Session()
        session.beginRun(density)
        val frames = ShortArray((origin + 9 * interval).toInt())
        session.append(frames, frames.size)
        repeat(9) { session.addClick(origin + it * interval) }
        session.endRun()
        val step = SAMPLE_RATE * 2.0 / grid.denominator
        // Include the first and last click, plus attacks on either side of each.
        for (click in session.clicks) {
            for (offset in listOf(-120L, 0L, 120L)) {
                val frame = click + offset
                val line = origin + ((frame - origin) / step).roundToLong() * step
                val expected = ((frame - line) * 1000 / SAMPLE_RATE).toFloat()
                assertEquals("$density $grid frame $frame", expected,
                    session.deviationMs(frame, grid, ClickDensity.WHOLE)!!, 0.01f)
            }
        }
        if (density == ClickDensity.QUARTER && grid == MeasurementGrid.HALF) {
            assertEquals(listOf(0f, 500f, 0f), session.clicks.take(3).map {
                abs(session.deviationMs(it, grid, density)!!)
            })
        }
    }
}
