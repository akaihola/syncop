package fi.kaihola.syncop.model

import org.junit.Assert.*
import org.junit.Test

class RecordingRunTest {
    @Test fun resumedDensityAndPauseDoNotChangeEarlierScores() {
        val session = Session()
        session.beginRun(ClickDensity.QUARTER)
        session.append(ShortArray(100_000), 100_000)
        listOf(24_000L, 48_000L, 72_000L).forEach(session::addClick)
        session.endRun()
        session.addOnset(36_000)
        session.beginRun(ClickDensity.EIGHTH)
        session.append(ShortArray(60_000), 60_000)
        listOf(112_000L, 124_000L, 136_000L).forEach(session::addClick)
        session.endRun()
        session.addOnset(118_000)
        session.updateOnsetDeviations(MeasurementGrid.EIGHTH, ClickDensity.EIGHTH)
        assertEquals(listOf(0f, -125f), session.onsets.map { it.deviationMs })
        session.updateOnsetDeviations(MeasurementGrid.QUARTER, ClickDensity.WHOLE)
        assertEquals(listOf(-250f, 125f), session.onsets.map { it.deviationMs })
        assertEquals(-250f, session.deviationMs(84_000, MeasurementGrid.QUARTER, ClickDensity.WHOLE)!!, 0.01f)
    }

    @Test fun missingPeriodDoesNotUseAnotherRun() {
        val session = Session()
        session.beginRun(ClickDensity.QUARTER)
        session.append(ShortArray(50_000), 50_000)
        session.addClick(24_000)
        session.endRun()
        session.beginRun(ClickDensity.EIGHTH)
        session.append(ShortArray(50_000), 50_000)
        session.addClick(62_000)
        session.endRun()
        assertNull(session.deviationMs(24_000, MeasurementGrid.HALF, ClickDensity.QUARTER))
        assertNull(session.deviationMs(62_000, MeasurementGrid.HALF, ClickDensity.QUARTER))
        session.clear()
        assertTrue(session.runs.isEmpty())
    }

    @Test fun coarseGridKeepsMusicalPhaseAcrossTempoChange() {
        val session = Session()
        session.beginRun(ClickDensity.QUARTER)
        session.append(ShortArray(160_000), 160_000)
        listOf(24_000L, 48_000L, 72_000L, 108_000L, 144_000L).forEach(session::addClick)
        session.endRun()
        assertEquals(0f, session.deviationMs(72_000, MeasurementGrid.HALF, ClickDensity.QUARTER)!!, 0.01f)
        assertEquals(-750f, session.deviationMs(108_000, MeasurementGrid.HALF, ClickDensity.QUARTER)!!, 0.01f)
        assertEquals(0f, session.deviationMs(144_000, MeasurementGrid.WHOLE, ClickDensity.QUARTER)!!, 0.01f)
    }
}
