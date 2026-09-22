package fi.kaihola.syncop

import android.app.Application
import android.content.Context
import fi.kaihola.syncop.audio.Calibration
import fi.kaihola.syncop.audio.ClickSynth
import fi.kaihola.syncop.model.ClickDensity
import fi.kaihola.syncop.model.MeasurementGrid
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], manifest = Config.NONE)
class SyncopViewModelTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val prefs get() = app.getSharedPreferences("syncop", Context.MODE_PRIVATE)

    @Before
    fun clearStorage() {
        prefs.edit().clear().commit()
        SessionStore(app).delete()
    }

    @Test
    fun shortRunKeepsEstimateAcrossEraseAndRecreation() {
        prefs.edit().putFloat("auto_latency_ms", 30f).commit()
        val model = SyncopViewModel(app)
        val calibration = Calibration()
        val window = ShortArray(calibration.searchFrames).also {
            ClickSynth.mixInto(it, calibration.leadFrames, 0.3f)
        }
        repeat(2) {
            calibration.analyse(window, 1440)
            assertNull(calibration.estimateMs)
            model.updateCalibration(calibration.estimateMs)
            assertEquals(30f, model.autoLatencyMs!!, 0f)
            assertEquals(1440L, model.totalLatencyFrames)
            assertEquals(30f, prefs.getFloat("auto_latency_ms", -1f), 0f)
        }
        model.session.append(shortArrayOf(1, 2, 3), 3)
        SessionStore(app).save(model.session, 120, 0, ClickDensity.QUARTER, MeasurementGrid.QUARTER)
        model.erase()
        assertEquals(0L, model.session.length)
        assertFalse(app.filesDir.resolve("session.pcm").exists())
        assertFalse(app.filesDir.resolve("session.json").exists())
        assertEquals(30f, model.autoLatencyMs!!, 0f)
        assertEquals(1440L, model.totalLatencyFrames)
        val restored = SyncopViewModel(app)
        assertEquals(0L, restored.session.length)
        assertEquals(30f, restored.autoLatencyMs!!, 0f)
        assertEquals(1440L, restored.totalLatencyFrames)
    }

    @Test
    fun freshInstallAndNoBleedDoNotCreateAnEstimate() {
        val model = SyncopViewModel(app)
        model.updateCalibration(null)
        model.erase()
        assertNull(model.autoLatencyMs)
        assertEquals(0L, model.totalLatencyFrames)
        assertFalse(prefs.contains("auto_latency_ms"))
        assertNull(SyncopViewModel(app).autoLatencyMs)
    }

    @Test
    fun newEstimateReplacesStoredValueIncludingZero() {
        val model = SyncopViewModel(app)
        for (estimate in listOf(30f, 35f, 0f)) {
            model.updateCalibration(estimate)
            model.updateCalibration(null)
            assertEquals(estimate, model.autoLatencyMs!!, 0f)
            assertEquals(estimate, prefs.getFloat("auto_latency_ms", -1f), 0f)
            assertEquals(estimate, SyncopViewModel(app).autoLatencyMs!!, 0f)
        }
    }

    @Test
    fun manualOffsetDoesNotChangeStoredAutoEstimate() {
        val model = SyncopViewModel(app)
        model.updateCalibration(30f)
        for ((manual, frames) in listOf(10 to 1920L, -10 to 960L, -40 to 0L)) {
            model.manualLatencyMs = manual
            assertEquals(frames, model.totalLatencyFrames)
            assertEquals(30f, prefs.getFloat("auto_latency_ms", -1f), 0f)
        }
    }
}
