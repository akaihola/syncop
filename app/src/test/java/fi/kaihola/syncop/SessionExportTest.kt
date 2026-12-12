package fi.kaihola.syncop

import androidx.core.content.FileProvider
import fi.kaihola.syncop.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TemporaryFolder
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SessionExportTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun exportKeepsEarlierWavAndEraseRemovesAllExports() {
        val store = SessionStore(temporary.root)
        assertTrue(store.prepareDelete()())
        val session = Session()
        val first = store.exportWav(session)
        val originalBytes = first.readBytes()
        session.append(shortArrayOf(123), 1)
        val second = store.exportWav(session)

        assertNotEquals(first, second)
        assertArrayEquals(originalBytes, first.readBytes())
        assertEquals(46L, second.length())
        val legacy = first.parentFile!!.resolve("syncop-recording.wav")
        legacy.writeBytes(originalBytes)
        assertTrue(store.prepareDelete()())
        assertEquals(emptyList<String>(), first.parentFile!!.list()!!.toList())
    }

    @Test fun loadAndExportPruneOldWavsAndKeepRecentOnes() {
        val store = SessionStore(temporary.root)
        val session = Session()
        val recent = store.exportWav(session)
        val old = store.exportWav(session)
        val yesterday = System.currentTimeMillis() - 25 * 60 * 60 * 1000L
        assertTrue(old.setLastModified(yesterday))

        assertNull(store.load(session))
        assertFalse(old.exists())
        assertTrue(recent.exists())

        assertTrue(recent.setLastModified(yesterday))
        val latest = store.exportWav(session)
        assertFalse(recent.exists())
        assertTrue(latest.exists())
    }

    @Test fun failedWriteRemovesPartialWav() {
        val store = SessionStore(temporary.root)
        val session = Session().apply { append(shortArrayOf(123), 1) }
        val earlier = store.exportWav(session)
        store.beforePcmWrite = { error("Export disk failure") }

        assertTrue(runCatching { store.exportWav(session) }.isFailure)
        assertEquals(listOf(earlier.name), earlier.parentFile!!.list()!!.toList())
    }

    @Test fun emptyShortAndCaptureLimitWavsKeepEveryByte() {
        val store = SessionStore(temporary.root)
        for (frames in listOf(0L, 7L, MAX_CAPTURE_FRAMES)) {
            val session = Session()
            val block = ShortArray(8192) { (it * 37).toShort() }
            while (session.length < frames) session.append(block, minOf(block.size.toLong(), frames - session.length).toInt())
            val wav = store.exportWav(session)
            assertEquals(44 + frames * 2, wav.length())
            DataInputStream(wav.inputStream().buffered()).use { input ->
                val header = ByteArray(44).also { input.readFully(it) }
                val expected = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put("RIFF".toByteArray()); putInt(36 + frames.toInt() * 2); put("WAVEfmt ".toByteArray())
                    putInt(16); putShort(1); putShort(1); putInt(48000); putInt(96000); putShort(2); putShort(16)
                    put("data".toByteArray()); putInt(frames.toInt() * 2)
                }.array()
                assertArrayEquals(expected, header)
                val bytes = ByteArray(block.size * 2)
                var frame = 0L
                while (frame < frames) {
                    val count = minOf(block.size.toLong(), frames - frame).toInt()
                    input.readFully(bytes, 0, count * 2)
                    repeat(count) { i ->
                        val value = block[i].toInt()
                        if (bytes[i * 2] != value.toByte() || bytes[i * 2 + 1] != (value shr 8).toByte()) {
                            fail("Wrong PCM bytes at frame ${frame + i}")
                        }
                    }
                    frame += count
                }
                assertEquals(-1, input.read())
            }
        }
    }

    @Test fun failedExportLeavesAudioMarkersAndRunsUnchanged() {
        val session = Session().apply {
            beginRun(ClickDensity.HALF)
            append(shortArrayOf(-32768, -1, 0, 32767), 4)
            addClick(1)
            addOnset(2)
            endRun()
        }
        val before = session.snapshot()
        temporary.root.resolve("export").writeText("Blocks the export directory")
        assertTrue(runCatching { SessionStore(temporary.root).exportWav(session) }.isFailure)
        assertArrayEquals(before.pcmCopy(), session.pcmCopy())
        assertEquals(before.clicks, session.clicks)
        assertEquals(before.onsets, session.onsets)
        assertEquals(before.runs, session.runs)
    }

    @Test fun savedAudioAboveCaptureLimitRestoresAndExportsWithoutTruncation() {
        val session = Session()
        val block = ShortArray(8192) { (it * 37).toShort() }
        val frames = MAX_CAPTURE_FRAMES + 1
        while (session.length < frames) session.append(block, minOf(block.size.toLong(), frames - session.length).toInt())
        val store = SessionStore(temporary.root)
        store.prepareSave(session, 120, 0, ClickDensity.QUARTER, MeasurementGrid.QUARTER)()
        val restored = Session()
        store.load(restored)
        assertEquals(frames, restored.length)
        assertEquals(0, restored.appendCaptured(shortArrayOf(5), 1))
        val actual = ShortArray(block.size)
        var frame = 0L
        while (frame < frames) {
            val count = minOf(block.size.toLong(), frames - frame).toInt()
            restored.read(frame, actual, count)
            repeat(count) { if (actual[it] != block[it]) fail("Restored audio changed at ${frame + it}") }
            frame += count
        }
        assertEquals(44 + frames * 2, store.exportWav(restored).length())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class SessionShareUriTest {
    @Test fun shareUrisPointToDifferentWavsAndStopWorkingAfterErase() {
        val app = RuntimeEnvironment.getApplication()
        val store = SessionStore(app)
        val session = Session()
        val authority = "fi.kaihola.syncop.files"
        val first = FileProvider.getUriForFile(app, authority, store.exportWav(session))
        session.append(shortArrayOf(123), 1)
        val second = FileProvider.getUriForFile(app, authority, store.exportWav(session))
        val resolver = app.contentResolver

        assertNotEquals(first, second)
        assertEquals(44, resolver.openInputStream(first)!!.use { it.readBytes().size })
        assertEquals(46, resolver.openInputStream(second)!!.use { it.readBytes().size })

        assertTrue(store.prepareDelete()())
        assertThrows(java.io.FileNotFoundException::class.java) {
            resolver.openInputStream(first)?.close()
        }
        assertThrows(java.io.FileNotFoundException::class.java) {
            resolver.openInputStream(second)?.close()
        }
    }
}
