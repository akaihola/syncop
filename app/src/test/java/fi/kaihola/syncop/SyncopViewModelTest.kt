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
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
        SessionStore(app).prepareSave(model.session, 120, 0, ClickDensity.QUARTER, MeasurementGrid.QUARTER).invoke()
        model.erase()
        assertEquals(0L, model.session.length)
        assertFalse(app.filesDir.resolve("session.pcm").exists())
        assertFalse(app.filesDir.resolve("session.json").exists())
        assertEquals(30f, model.autoLatencyMs!!, 0f)
        assertEquals(1440L, model.totalLatencyFrames)
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (model.storageMessage == "Erasing recording…" && System.nanoTime() < deadline) {
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertEquals("Recording erased", model.storageMessage)
        val restored = SyncopViewModel(app)
        assertEquals(0L, restored.session.length)
        assertEquals(30f, restored.autoLatencyMs!!, 0f)
        assertEquals(1440L, restored.totalLatencyFrames)
    }

    @Test
    fun settingsSurviveRestartWithoutRecordingAndAfterErase() {
        val model = SyncopViewModel(app)
        model.changeTempo(87)
        model.changeClickDensity(ClickDensity.HALF)
        model.changeMeasurementGrid(MeasurementGrid.EIGHTH)
        model.manualLatencyMs = -35
        model.clicksOnPlayback = true
        model.erase()
        val restored = SyncopViewModel(app)
        assertEquals(87, restored.tempo)
        assertEquals(ClickDensity.HALF, restored.clickDensity)
        assertEquals(MeasurementGrid.EIGHTH, restored.measurementGrid)
        assertEquals(-35, restored.manualLatencyMs)
        assertTrue(restored.clicksOnPlayback)
    }

    private fun awaitStorage(model: SyncopViewModel, pending: String) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (model.storageMessage == pending && System.nanoTime() < deadline) {
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertNotEquals(pending, model.storageMessage)
    }

    @Test
    fun saveFailureIsVisibleAndPriorRecordingStillLoads() {
        val store = SessionStore(app)
        val model = SyncopViewModel(app, store)
        model.session.append(shortArrayOf(1, 2, 3), 3)
        model.persist()
        awaitStorage(model, "Saving recording…")
        assertEquals("Recording saved", model.storageMessage)
        model.session.append(shortArrayOf(4), 1)
        store.afterWrite = { if (it == "pcm") error("Disk write failed") }
        model.persist()
        awaitStorage(model, "Saving recording…")
        assertEquals("Cannot save recording: Disk write failed", model.storageMessage)
        assertArrayEquals(shortArrayOf(1, 2, 3), SyncopViewModel(app).session.pcmCopy())
    }

    @Test
    fun changedGridRestoresMatchingScoresWithoutAnotherRecording() {
        val model = SyncopViewModel(app)
        model.session.append(ShortArray(10000), 10000)
        model.session.addClick(1000)
        model.session.addClick(5000)
        model.session.addOnset(3000)
        model.persist()
        awaitStorage(model, "Saving recording…")
        model.changeMeasurementGrid(MeasurementGrid.EIGHTH)
        assertEquals(0f, model.session.onsets.single().deviationMs!!, 0f)
        val restored = SyncopViewModel(app)
        assertEquals(MeasurementGrid.EIGHTH, restored.measurementGrid)
        assertEquals(0f, restored.session.onsets.single().deviationMs!!, 0f)
    }

    @Test
    fun damagedRecordingGivesVisibleLoadMessage() {
        for (damage in listOf("json", "pcm", "clicks")) {
            val store = SessionStore(app)
            val session = fi.kaihola.syncop.model.Session().apply { append(shortArrayOf(1, 2, 3), 3) }
            store.prepareSave(session, 120, 0, ClickDensity.QUARTER, MeasurementGrid.QUARTER)()
            val manifest = kotlinx.serialization.json.Json.parseToJsonElement(app.filesDir.resolve("session-manifest.json").readText())
            val name = manifest.jsonObject.getValue("current").jsonPrimitive.content
            val meta = app.filesDir.resolve("$name.json")
            when (damage) {
                "json" -> meta.writeText("{")
                "pcm" -> app.filesDir.resolve("$name.pcm").writeBytes(byteArrayOf(0, 0))
                "clicks" -> meta.writeText(meta.readText().replace("\"clicks\":[]", "\"clicks\":[2,1]"))
            }
            val model = SyncopViewModel(app)
            assertTrue(damage, model.storageMessage!!.startsWith("Cannot load saved recording:"))
            assertEquals(0L, model.session.length)
            assertTrue(meta.exists())
        }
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
