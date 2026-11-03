package fi.kaihola.syncop

import android.os.Looper
import fi.kaihola.syncop.audio.AudioInput
import fi.kaihola.syncop.audio.AudioOutput
import fi.kaihola.syncop.audio.FakeInput
import fi.kaihola.syncop.audio.FakeOutput
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], manifest = Config.NONE)
class AudioTransportTest {
    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 4_000_000_000L
        while (!condition() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("transport condition timed out", condition())
    }

    @Test fun fastSwitchingWaitsForReleaseAndTransportRecoversAfterError() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("syncop", 0).edit().clear().commit()
        val store = SessionStore(app)
        store.delete()
        val liveOutputs = AtomicInteger()
        val maximum = AtomicInteger()
        val created = AtomicInteger()
        val released = AtomicInteger()
        var inputFailure = false
        val model = SyncopViewModel(app, store,
            inputFactory = {
                val fake = FakeInput().also { it.limit = 9600; if (inputFailure) it.result = -6 }
                object : AudioInput by fake {
                    override fun release() { fake.release(); released.incrementAndGet() }
                }
            },
            outputFactory = {
                created.incrementAndGet()
                maximum.accumulateAndGet(liveOutputs.incrementAndGet(), ::maxOf)
                val fake = FakeOutput().also { it.result = 0 }
                object : AudioOutput by fake {
                    override fun release() { fake.release(); liveOutputs.decrementAndGet() }
                }
            })
        await { !model.loading }
        model.session.append(ShortArray(9600), 9600)
        model.hasPermission = true
        try {
            model.togglePlay()
            await { model.transport == Transport.PLAYING }
            repeat(5) {
                model.toggleRecord()
                await { model.transport == Transport.RECORDING }
                model.togglePlay()
                model.toggleRecord()
                model.togglePlay()
                await { model.transport == Transport.PLAYING }
            }
            model.stop(); model.stop()
            await { model.transport == Transport.STOPPED && liveOutputs.get() == 0 }
            inputFailure = true
            model.toggleRecord()
            await { model.audioMessage != null && model.transport == Transport.STOPPED }
            assertTrue(model.audioMessage!!.contains("Microphone read failed (-6)"))
            model.togglePlay()
            await { model.transport == Transport.PLAYING }
            assertNull(model.audioMessage)
            model.stop()
            await { model.transport == Transport.STOPPED && liveOutputs.get() == 0 }
            assertEquals(1, maximum.get())
            assertTrue(created.get() >= 13)
            assertEquals(6, released.get())
        } finally {
            model.stop()
            await { liveOutputs.get() == 0 }
        }
    }
}
