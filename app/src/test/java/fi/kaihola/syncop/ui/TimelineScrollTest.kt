package fi.kaihola.syncop.ui

import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import fi.kaihola.syncop.model.Onset
import fi.kaihola.syncop.model.SAMPLE_RATE
import fi.kaihola.syncop.model.Session
import fi.kaihola.syncop.model.deviationColor

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class TimelineScrollTest {
    @get:Rule val compose = createComposeRule()
    private val session = Session().apply {
        append(ShortArray(SAMPLE_RATE * 10), SAMPLE_RATE * 10)
    }
    private val playhead = mutableLongStateOf(SAMPLE_RATE * 5L)
    private val seconds = mutableFloatStateOf(6f)
    private val revision = mutableIntStateOf(0)
    private val positions = mutableListOf<Long>()

    private fun timeline() {
        compose.setContent {
            Timeline(session, revision.intValue, playhead.longValue, seconds.floatValue, true,
                onScroll = {
                    positions.add(it)
                    playhead.longValue = it.coerceIn(0L, session.length)
                },
                onZoom = { seconds.floatValue = it },
                modifier = Modifier.testTag("timeline"),
            )
        }
    }

    @Test fun reverseDragMovesAtOnceAtBothEnds() {
        timeline()
        val node = compose.onNodeWithTag("timeline")
        val framesPerPx = 6f * SAMPLE_RATE / node.fetchSemanticsNode().size.width
        for (direction in listOf(1f, -1f)) {
            node.performTouchInput {
                down(center)
                moveBy(Offset(direction * 10_000f, 0f))
                moveBy(Offset(direction * -10f, 0f))
                up()
            }
            compose.runOnIdle {
                val limit = if (direction > 0f) 0L else session.length
                assertEquals(limit, positions[positions.lastIndex - 1])
                assertEquals(panFrame(limit, direction * -10f, framesPerPx), positions.last())
                assertTrue(positions.all { it in 0L..session.length })
            }
        }
    }

    @Test fun firstDragAfterEraseStartsAtZero() {
        timeline()
        val node = compose.onNodeWithTag("timeline")
        node.performTouchInput {
            down(center)
            moveBy(Offset(-100f, 0f))
            up()
        }
        compose.runOnIdle {
            assertTrue(playhead.longValue > SAMPLE_RATE * 5L)
            session.clear()
            playhead.longValue = 0L
            revision.intValue++
        }
        // Recompose the empty session before new content is added, as after Erase.
        compose.runOnIdle {
            session.append(ShortArray(SAMPLE_RATE * 10), SAMPLE_RATE * 10)
            revision.intValue++
        }
        node.performTouchInput {
            down(center)
            moveBy(Offset(-100f, 0f))
            up()
        }
        val framesPerPx = 6f * SAMPLE_RATE / node.fetchSemanticsNode().size.width
        compose.runOnIdle {
            assertEquals(panFrame(0L, -100f, framesPerPx), positions.last())
            session.clear()
            playhead.longValue = 0L
            revision.intValue++
        }
        node.performTouchInput {
            down(center)
            moveBy(Offset(-100f, 0f))
            up()
        }
        compose.runOnIdle { assertEquals(0L, positions.last()) }
    }

    @Test fun pinchZoomAccumulatesAcrossGestures() {
        timeline()
        val node = compose.onNodeWithTag("timeline")
        repeat(2) {
            node.performTouchInput {
                down(0, center + Offset(-100f, 0f))
                down(1, center + Offset(100f, 0f))
                updatePointerTo(0, center + Offset(-200f, 0f))
                updatePointerTo(1, center + Offset(200f, 0f))
                move()
                up(0)
                up(1)
            }
        }
        compose.runOnIdle {
            assertEquals(1.5f, seconds.floatValue, 0.001f)
            assertEquals(SAMPLE_RATE * 5L, playhead.longValue)
        }
    }

    @Test fun mixedPanAndZoomUsesAccumulatedZoom() {
        timeline()
        val node = compose.onNodeWithTag("timeline")
        val width = node.fetchSemanticsNode().size.width
        node.performTouchInput {
            down(0, center + Offset(-100f, 0f))
            down(1, center + Offset(100f, 0f))
            updatePointerTo(0, center + Offset(-150f, 0f))
            updatePointerTo(1, center + Offset(250f, 0f))
            move()
            updatePointerTo(0, center + Offset(-140f, 0f))
            updatePointerTo(1, center + Offset(260f, 0f))
            move()
            up(0)
            up(1)
        }
        compose.runOnIdle {
            assertEquals(3f, seconds.floatValue, 0.001f)
            val firstPan = panFrame(SAMPLE_RATE * 5L, 50f, 6f * SAMPLE_RATE / width)
            assertEquals(panFrame(firstPan, 10f, 3f * SAMPLE_RATE / width), playhead.longValue)
        }
    }

    @Test
    fun repeatedZoomsAccumulate() {
        var seconds = 6f
        repeat(3) { seconds = zoomSeconds(seconds, 2f) }

        assertEquals(1f, seconds, 0.0001f)
    }

    @Test
    fun zoomIsClampedToVisibleRange() {
        assertEquals(1f, zoomSeconds(2f, 10f), 0f)
        assertEquals(30f, zoomSeconds(20f, 0.5f), 0f)
    }

    @Test
    fun accumulatedSmallPansMatchOneBigPan() {
        val framesPerPx = 133f
        var accumulated = 1_000L
        repeat(10) { accumulated = panFrame(accumulated, 5f, framesPerPx) }

        val direct = panFrame(1_000L, 50f, framesPerPx)

        assertEquals(direct, accumulated)
    }

    @Test
    fun panRightMovesPlayheadBackward() {
        assertEquals(1_000L - (20f * 133f).toLong(), panFrame(1_000L, 20f, 133f))
    }

    @Test
    fun markerKeepsOnsetFrameAndAccuracyColor() {
        val onset = Onset(5_000L, 25f)

        assertEquals(5_000L, onset.frame)
        assertEquals(deviationColor(25f), deviationColor(onset.deviationMs))
    }
}
