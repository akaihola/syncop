package fi.kaihola.syncop

import fi.kaihola.syncop.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SessionExportTest {
    @get:Rule val temporary = TemporaryFolder()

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
