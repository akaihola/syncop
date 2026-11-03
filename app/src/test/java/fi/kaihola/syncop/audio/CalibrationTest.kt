package fi.kaihola.syncop.audio

import fi.kaihola.syncop.model.SAMPLE_RATE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalibrationTest {
    private fun windowWithBleed(cal: Calibration, lagFrames: Int): ShortArray =
        ShortArray(cal.searchFrames).also { ClickSynth.mixInto(it, cal.leadFrames + lagFrames, 0.3f) }

    @Test
    fun findsClickLagInWindow() {
        val cal = Calibration()
        val lagFrames = 37 * SAMPLE_RATE / 1000
        repeat(3) {
            val lag = cal.analyse(windowWithBleed(cal, lagFrames))
            assertEquals(lagFrames.toDouble(), lag!!.toDouble(), 10.0)
        }
        assertEquals(37f, cal.estimateMs!!, 0.5f)
    }

    @Test
    fun estimateIsBasePlusLag() {
        val cal = Calibration()
        val lagFrames = 5 * SAMPLE_RATE / 1000
        val base = 30L * SAMPLE_RATE / 1000
        repeat(3) {
            val lag = cal.analyse(windowWithBleed(cal, lagFrames), base)
            assertEquals(lagFrames.toDouble(), lag!!.toDouble(), 10.0)
        }
        assertEquals(35f, cal.estimateMs!!, 0.5f)
    }

    @Test
    fun bleedBeforeClickGivesNegativeLag() {
        val cal = Calibration()
        val lagFrames = -8 * SAMPLE_RATE / 1000
        val lag = cal.analyse(windowWithBleed(cal, lagFrames))
        assertEquals(lagFrames.toDouble(), lag!!.toDouble(), 10.0)
    }

    @Test
    fun resetClearsEstimate() {
        val cal = Calibration()
        repeat(3) { cal.analyse(windowWithBleed(cal, 100)) }
        cal.reset()
        assertNull(cal.estimateMs)
    }

    @Test
    fun silenceGivesNoEstimate() {
        val cal = Calibration()
        assertNull(cal.analyse(ShortArray(cal.searchFrames)))
        assertNull(cal.estimateMs)
    }

    @Test
    fun truncatedBleedAtWindowEndDoesNotUpdateEstimate() {
        val cal = Calibration()
        val window = windowWithBleed(cal, 249 * SAMPLE_RATE / 1000)
        repeat(3) { assertNull(cal.analyse(window)) }
        assertNull(cal.estimateMs)
    }

    @Test
    fun completeBleedNearWindowEndStillCalibrates() {
        val cal = Calibration()
        val lagFrames = 245 * SAMPLE_RATE / 1000
        repeat(3) {
            val lag = cal.analyse(windowWithBleed(cal, lagFrames))
            assertEquals(lagFrames.toDouble(), lag!!.toDouble(), 10.0)
        }
        assertEquals(245f, cal.estimateMs!!, 0.5f)
    }

    @Test
    fun resetRequiresThreeNewSamples() {
        val cal = Calibration()
        repeat(3) { cal.analyse(windowWithBleed(cal, 1440)) }
        cal.reset()
        repeat(2) {
            cal.analyse(windowWithBleed(cal, 480))
            assertNull(cal.estimateMs)
        }
        cal.analyse(windowWithBleed(cal, 480))
        assertEquals(10f, cal.estimateMs!!, 0.5f)
    }

}
