package fi.kaihola.syncop.ui

import android.app.Application
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import fi.kaihola.syncop.SessionStore
import fi.kaihola.syncop.SyncopViewModel
import fi.kaihola.syncop.model.*
import fi.kaihola.syncop.ui.theme.SyncopTheme
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-port-xxhdpi")
class SyncopAppTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var directory: File
    private lateinit var app: Application
    private val models = ViewModelStore()

    @Before fun prepare() {
        val context = RuntimeEnvironment.getApplication()
        directory = File(context.cacheDir, "rhythm-${System.nanoTime()}").apply { mkdirs() }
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
        InstrumentationRegistry.getInstrumentation().runOnMainSync { models.clear() }
        directory.deleteRecursively()
        app.deleteSharedPreferences("${directory.name}-syncop")
    }

    private fun model(): SyncopViewModel = SyncopViewModel(app).also {
        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5)
        while (it.loading && System.nanoTime() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
        assertFalse("Restore did not finish", it.loading)
        models.put("model", it)
    }

    private fun screen(vm: SyncopViewModel) {
        compose.setContent { SyncopTheme { SyncopApp(vm, {}, {}) } }
    }

    private fun checkText(label: String) {
        compose.onNodeWithText(label).assertIsDisplayed().performSemanticsAction(
            SemanticsActions.GetTextLayoutResult,
        ) { action ->
            val results = mutableListOf<TextLayoutResult>()
            assertTrue(action(results))
            // The paragraph can retain the available width after the text node shrinks.
            // Check the rendered lines against the node bounds.
            assertTrue("Clipped text: $label", results.all { result ->
                !result.didOverflowHeight && (0 until result.lineCount).all { line ->
                    result.getLineLeft(line) >= 0f &&
                        result.getLineRight(line) <= result.size.width &&
                        !result.isLineEllipsized(line)
                }
            })
        }
    }

    private fun checkTempo(value: Int) {
        compose.onNodeWithText(value.toString()).assertIsDisplayed()
        checkText("BPM, quarter notes/min")
    }

    @Test fun defaultsAndTempoControls() {
        val vm = model()
        screen(vm)
        checkText("Clicks: 1/4")
        checkText("Measure claps: 1/4")
        checkTempo(120)
        compose.onNodeWithContentDescription("Faster").performClick()
        checkTempo(121)
        compose.onNodeWithContentDescription("Slower").performClick()
        checkTempo(120)
    }

    @Test fun menusKeepIndependentStateAndQuarterNoteTempo() {
        val vm = model()
        screen(vm)
        var selected = "1/4"
        for (density in ClickDensity.entries) {
            compose.onNodeWithText("Clicks: $selected").performClick()
            compose.onNodeWithText(density.label).performClick()
            selected = density.label
            compose.onNodeWithText("Clicks: $selected").assertIsDisplayed()
            checkText("Measure claps: 1/4")
            compose.runOnIdle { assertEquals(density, vm.clickDensity) }
            checkTempo(120)
        }
        selected = "1/4"
        for (grid in MeasurementGrid.entries) {
            compose.onNodeWithText("Measure claps: $selected").performClick()
            compose.onNodeWithText(grid.label).performClick()
            selected = grid.label
            compose.onNodeWithText("Measure claps: $selected").assertIsDisplayed()
            compose.onNodeWithText("Clicks: 1/16").assertIsDisplayed()
            compose.runOnIdle { assertEquals(grid, vm.measurementGrid) }
            checkTempo(120)
        }
    }

    @Test fun gridSelectionUpdatesRecordedClaps() {
        val vm = model()
        vm.session.addClick(24_000)
        vm.session.addClick(48_000)
        vm.session.addOnset(36_000)
        val revision = vm.revision
        screen(vm)
        compose.onNodeWithText("Measure claps: 1/4").performClick()
        compose.onNodeWithText("1/8").performClick()
        compose.runOnIdle {
            assertEquals(0f, vm.session.onsets.single().deviationMs!!, 0.01f)
            assertTrue(vm.revision > revision)
        }
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun landscapeShowsBothControlsAndTempoUnits() {
        screen(model())
        checkText("Clicks: 1/4")
        checkText("Measure claps: 1/4")
        checkTempo(120)
        compose.onNodeWithContentDescription("Faster").assertIsDisplayed().performClick()
        checkTempo(121)
        compose.onNodeWithContentDescription("Slower").assertIsDisplayed().performClick()
        checkTempo(120)
        compose.onNodeWithText("Measure claps: 1/4").performClick()
        compose.onNodeWithText("1/32").performClick()
        compose.onNodeWithText("Measure claps: 1/32").assertIsDisplayed()
    }

    @Test fun compactTempoKeepsBothButtonsVisible() {
        val tempo = mutableIntStateOf(120)
        compose.setContent {
            SyncopTheme {
                TempoControl(tempo.intValue, { tempo.intValue = it }, Modifier.width(248.dp))
            }
        }
        for (label in listOf("Slower", "Faster")) {
            compose.onNodeWithContentDescription(label).assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
        }
        checkTempo(120)
        compose.onNodeWithContentDescription("Faster").performClick()
        checkTempo(121)
        compose.runOnIdle { tempo.intValue = 300 }
        checkText("300")
        compose.onNodeWithContentDescription("Faster").assertIsNotEnabled()
    }

    @Test fun disabledControlsDoNotOpenMenus() {
        compose.setContent {
            SyncopTheme {
                Column {
                    ClickDensityControl(ClickDensity.QUARTER, false) { fail("Disabled click control changed") }
                    GridControl(MeasurementGrid.QUARTER, false) { fail("Disabled grid control changed") }
                }
            }
        }
        for (label in listOf("Clicks: 1/4", "Measure claps: 1/4")) {
            compose.onNodeWithText(label).assertIsNotEnabled().performClick()
            compose.onNodeWithText("1/8").assertDoesNotExist()
        }
    }

    @Test fun savedSelectionsAreRestored() {
        SessionStore(app).prepareSave(Session(), 90, 0, ClickDensity.HALF, MeasurementGrid.EIGHTH).invoke()
        val vm = model()
        screen(vm)
        compose.onNodeWithText("Clicks: 1/2").assertIsDisplayed()
        compose.onNodeWithText("Measure claps: 1/8").assertIsDisplayed()
        checkTempo(90)
    }

    @Test fun oldMetadataUsesQuarterNoteDefaults() {
        File(directory, "session.pcm").writeBytes(byteArrayOf())
        File(directory, "session.json").writeText("""{"clicks":[],"onsets":[],"tempo":120,"latencyMs":0}""")
        val loaded = SessionStore(app).load(Session())!!
        assertEquals(ClickDensity.QUARTER, loaded.third)
        assertEquals(MeasurementGrid.QUARTER, loaded.fourth)
    }
}
