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

    private fun ready(model: SyncopViewModel): SyncopViewModel {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (model.loading && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
        assertFalse("Restore did not finish", model.loading)
        return model
    }

    @Test
    fun shortRunKeepsEstimateAcrossEraseAndRecreation() {
        prefs.edit().putFloat("auto_latency_ms", 30f).commit()
        val model = ready(SyncopViewModel(app))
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
        val restored = ready(SyncopViewModel(app))
        assertEquals(0L, restored.session.length)
        assertEquals(30f, restored.autoLatencyMs!!, 0f)
        assertEquals(1440L, restored.totalLatencyFrames)
    }

    @Test
    fun settingsSurviveRestartWithoutRecordingAndAfterErase() {
        val model = ready(SyncopViewModel(app))
        model.changeTempo(87)
        model.changeClickDensity(ClickDensity.HALF)
        model.changeMeasurementGrid(MeasurementGrid.EIGHTH)
        model.manualLatencyMs = -35
        model.clicksOnPlayback = true
        model.erase()
        val restored = ready(SyncopViewModel(app))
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
        val model = ready(SyncopViewModel(app, store))
        model.session.append(shortArrayOf(1, 2, 3), 3)
        model.persist()
        awaitStorage(model, "Saving recording…")
        assertEquals("Recording saved", model.storageMessage)
        model.session.append(shortArrayOf(4), 1)
        store.afterWrite = { if (it == "pcm") error("Disk write failed") }
        model.persist()
        awaitStorage(model, "Saving recording…")
        assertEquals("Cannot save recording: Disk write failed", model.storageMessage)
        assertArrayEquals(shortArrayOf(1, 2, 3), ready(SyncopViewModel(app)).session.pcmCopy())
    }

    @Test
    fun changedGridRestoresMatchingScoresWithoutAnotherRecording() {
        val model = ready(SyncopViewModel(app))
        model.session.append(ShortArray(10000), 10000)
        model.session.addClick(1000)
        model.session.addClick(5000)
        model.session.addOnset(3000)
        model.persist()
        awaitStorage(model, "Saving recording…")
        model.changeMeasurementGrid(MeasurementGrid.EIGHTH)
        assertEquals(0f, model.session.onsets.single().deviationMs!!, 0f)
        val restored = ready(SyncopViewModel(app))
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
            val model = ready(SyncopViewModel(app))
            assertTrue(damage, model.storageMessage!!.startsWith("Cannot load saved recording:"))
            assertEquals(0L, model.session.length)
            assertTrue(meta.exists())
        }
    }

    @Test
    fun freshInstallAndNoBleedDoNotCreateAnEstimate() {
        val model = ready(SyncopViewModel(app))
        model.updateCalibration(null)
        model.erase()
        assertNull(model.autoLatencyMs)
        assertEquals(0L, model.totalLatencyFrames)
        assertFalse(prefs.contains("auto_latency_ms"))
        assertNull(ready(SyncopViewModel(app)).autoLatencyMs)
    }

    @Test
    fun newEstimateReplacesStoredValueIncludingZero() {
        val model = ready(SyncopViewModel(app))
        for (estimate in listOf(30f, 35f, 0f)) {
            model.updateCalibration(estimate)
            model.updateCalibration(null)
            assertEquals(estimate, model.autoLatencyMs!!, 0f)
            assertEquals(estimate, prefs.getFloat("auto_latency_ms", -1f), 0f)
            assertEquals(estimate, ready(SyncopViewModel(app)).autoLatencyMs!!, 0f)
        }
    }

    @Test
    fun manualOffsetDoesNotChangeStoredAutoEstimate() {
        val model = ready(SyncopViewModel(app))
        model.updateCalibration(30f)
        for ((manual, frames) in listOf(10 to 1920L, -10 to 960L, -40 to 0L)) {
            model.manualLatencyMs = manual
            assertEquals(frames, model.totalLatencyFrames)
            assertEquals(30f, prefs.getFloat("auto_latency_ms", -1f), 0f)
        }
    }
    @Test
    fun loadSaveAndExportUseWorkersAndReportExportErrors() {
        val store = SessionStore(app)
        val saved = fi.kaihola.syncop.model.Session().apply { append(shortArrayOf(1, 2, 3), 3) }
        store.prepareSave(saved, 120, 0, ClickDensity.QUARTER, MeasurementGrid.QUARTER)()
        val main = Thread.currentThread()
        val reading = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val threads = java.util.concurrent.CopyOnWriteArrayList<Thread>()
        store.beforeRead = {
            threads.add(Thread.currentThread())
            reading.countDown()
            check(release.await(5, TimeUnit.SECONDS))
        }
        val model = SyncopViewModel(app, store)
        try {
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(reading.await(5, TimeUnit.SECONDS))
            assertTrue(model.loading)
            assertEquals("Loading recording…", model.storageMessage)
            model.hasPermission = true
            model.toggleRecord()
            model.erase()
            assertEquals(Transport.STOPPED, model.transport)
        } finally { release.countDown() }
        ready(model)
        assertArrayEquals(shortArrayOf(1, 2, 3), model.session.pcmCopy())
        store.beforePcmWrite = { threads.add(Thread.currentThread()) }
        model.persist()
        awaitStorage(model, "Saving recording…")
        assertEquals("Recording saved", model.storageMessage)
        var shared = false
        model.exportWav {
            assertSame(main, Thread.currentThread())
            shared = true
        }
        assertEquals("Exporting recording…", model.storageMessage)
        awaitStorage(model, "Exporting recording…")
        assertTrue(shared)
        assertEquals("Recording exported", model.storageMessage)
        assertTrue(threads.size >= 3)
        assertTrue(threads.all { it !== main })
        store.beforePcmWrite = { error("Export disk failure") }
        model.exportWav { fail("Failed export must not open sharing") }
        awaitStorage(model, "Exporting recording…")
        assertEquals("Cannot export recording: Export disk failure", model.storageMessage)
        assertFalse(model.exporting)
        assertArrayEquals(shortArrayOf(1, 2, 3), model.session.pcmCopy())
    }

    @Test
    fun captureLimitHasVisibleExplanationAndKeepsPlaybackAvailable() {
        val input = fi.kaihola.syncop.audio.FakeInput()
        val output = fi.kaihola.syncop.audio.FakeOutput()
        val model = ready(SyncopViewModel(app, SessionStore(app), { input }, { output }))
        val block = ShortArray(8192)
        val beforeLimit = fi.kaihola.syncop.model.MAX_CAPTURE_FRAMES - 1
        while (model.session.length < beforeLimit) {
            model.session.append(block, minOf(block.size.toLong(), beforeLimit - model.session.length).toInt())
        }
        model.hasPermission = true
        model.toggleRecord()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while ((model.audioMessage == null || model.transport != Transport.STOPPED) && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
        assertEquals(Transport.STOPPED, model.transport)
        assertEquals(1, input.released.get())
        assertEquals(1, output.released.get())
        awaitStorage(model, "Saving recording…")
        assertEquals("Recording saved", model.storageMessage)
        model.toggleRecord()
        assertEquals(Transport.STOPPED, model.transport)
        assertEquals(SyncopViewModel.CAPTURE_LIMIT_MESSAGE, model.audioMessage)
        assertEquals(fi.kaihola.syncop.model.MAX_CAPTURE_FRAMES, model.session.length)
        assertFalse(model.storageBusy)
        model.erase()
        awaitStorage(model, "Erasing recording…")
        assertEquals(0L, model.session.length)
    }

}
