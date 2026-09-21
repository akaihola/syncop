package fi.kaihola.syncop

import android.app.Application
import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import fi.kaihola.syncop.audio.Calibration
import fi.kaihola.syncop.audio.ClickSynth
import fi.kaihola.syncop.model.*
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class CalibrationLifecycleTest {
    private lateinit var directory: File
    private lateinit var app: Application

    @Before fun prepare() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        directory = File(context.cacheDir, "calibration-${System.nanoTime()}").apply { mkdirs() }
        app = object : Application() {
            init {
                attachBaseContext(object : ContextWrapper(context) {
                    override fun getFilesDir() = directory
                    override fun getSharedPreferences(name: String, mode: Int) =
                        super.getSharedPreferences("${directory.name}-$name", mode)
                })
            }
        }
    }

    @After fun cleanUp() {
        directory.deleteRecursively()
        app.deleteSharedPreferences("${directory.name}-syncop")
    }

    @Test fun shortRunsAndEraseKeepCalibrationForNextRunAndReload() {
        val vm = SyncopViewModel(app)
        vm.updateCalibration(30f)
        vm.manualLatencyMs = 10
        val calibration = Calibration()
        for (detections in 0..2) {
            calibration.reset()
            repeat(detections) {
                val window = ShortArray(calibration.searchFrames)
                ClickSynth.mixInto(window, calibration.leadFrames, 0.3f)
                calibration.analyse(window, 1440)
                vm.updateCalibration(calibration.estimateMs)
            }
            vm.stop()
            assertEquals(30f, vm.autoLatencyMs!!, 0f)
            assertEquals(1920L, vm.totalLatencyFrames)
            vm.session.append(shortArrayOf(1, 2), 2)
            vm.erase()
            assertEquals(0L, vm.session.length)
            assertEquals(30f, vm.autoLatencyMs!!, 0f)
            assertEquals(1920L, vm.totalLatencyFrames)
            val restored = SyncopViewModel(app)
            assertEquals(0L, restored.session.length)
            assertEquals(30f, restored.autoLatencyMs!!, 0f)
            assertEquals(1440L, restored.totalLatencyFrames)
        }
        vm.updateCalibration(31f)
        assertEquals(31f, SyncopViewModel(app).autoLatencyMs!!, 0f)
    }
}
