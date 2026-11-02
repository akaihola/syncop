package fi.kaihola.syncop

import fi.kaihola.syncop.model.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlinx.serialization.json.*

class SessionStoreTest {
    @get:Rule val directory = TemporaryFolder()
    private val store get() = SessionStore(directory.root)
    private fun session(vararg pcm: Short) = Session().apply { append(pcm, pcm.size); addClick(1) }
    private fun prepare(store: SessionStore, session: Session) =
        store.prepareSave(session, 120, 0, ClickDensity.QUARTER, MeasurementGrid.QUARTER)
    private fun currentFile(extension: String): File {
        val manifest = Json.parseToJsonElement(File(directory.root, "session-manifest.json").readText()).jsonObject
        return File(directory.root, manifest.getValue("current").jsonPrimitive.content + extension)
    }

    @Test fun pendingSaveCannotRestoreErasedData() {
        val store = store
        val save = prepare(store, session(1, 2, 3))
        store.delete()
        assertFalse(save())
        assertNull(SessionStore(directory.root).load(Session()))
    }

    @Test fun saveUsesSnapshotAndOlderSaveCannotReplaceNewerOne() {
        val store = store
        val session = session(1, 2, 3)
        val old = prepare(store, session)
        session.append(shortArrayOf(4), 1)
        session.addClick(3)
        val current = store.prepareSave(session, 90, 10, ClickDensity.HALF, MeasurementGrid.EIGHTH)
        session.clear()
        assertTrue(current())
        assertFalse(old())
        val loaded = Session()
        val settings = store.load(loaded)!!
        assertArrayEquals(shortArrayOf(1, 2, 3, 4), loaded.pcmCopy())
        assertEquals(listOf(1L, 3L), loaded.clicks)
        assertEquals(90, settings.first)
        assertEquals(10, settings.second)
    }

    @Test fun clicksQueuedPastCapturedAudioAreNotSaved() {
        val store = store
        val session = session(1, 2, 3).apply { addClick(3); addClick(480) }
        assertTrue(prepare(store, session)())
        val restored = Session()
        store.load(restored)
        assertEquals(listOf(1L), restored.clicks)
        assertArrayEquals(shortArrayOf(1, 2, 3), restored.pcmCopy())
    }

    @Test fun interruptionAtEachFileBoundaryKeepsEarlierGeneration() {
        for (step in listOf("pcm", "metadata", "manifest")) {
            val store = store
            prepare(store, session(1, 2, 3))()
            store.afterWrite = { if (it == step) error("Interrupted at $step") }
            assertTrue(runCatching { prepare(store, session(4, 5, 6, 7))() }.isFailure)
            val loaded = Session()
            SessionStore(directory.root).load(loaded)
            assertArrayEquals(shortArrayOf(1, 2, 3), loaded.pcmCopy())
        }
    }

    @Test fun stopResumeStopAndEraseDoNotWaitForWritesOrRestoreErasedAudio() {
        for (step in listOf("pcm", "metadata", "manifest")) {
            val store = store
            prepare(store, session(1, 2, 3))()
            val reached = CountDownLatch(1)
            val release = CountDownLatch(1)
            val workers = Executors.newFixedThreadPool(2)
            store.afterWrite = {
                if (it == step) {
                    reached.countDown()
                    check(release.await(5, TimeUnit.SECONDS))
                }
            }
            try {
                val resumed = session(1, 2, 3, 4)
                val firstStop = prepare(store, resumed)
                val write = workers.submit<Boolean> { firstStop() }
                assertTrue(reached.await(5, TimeUnit.SECONDS))
                // Main-thread work must finish while the worker remains blocked.
                val secondStop = workers.submit<() -> Boolean> {
                    resumed.append(shortArrayOf(5), 1)
                    prepare(store, resumed)
                }.get(1, TimeUnit.SECONDS)
                val erase = workers.submit<() -> Boolean> { store.prepareDelete() }.get(1, TimeUnit.SECONDS)
                val beforePublish = Session()
                SessionStore(directory.root).load(beforePublish)
                assertArrayEquals(shortArrayOf(1, 2, 3), beforePublish.pcmCopy())
                release.countDown()
                assertFalse(write.get(5, TimeUnit.SECONDS))
                assertTrue(erase())
                assertFalse(secondStop())
                assertNull(SessionStore(directory.root).load(Session()))
            } finally {
                release.countDown()
                workers.shutdownNow()
                assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS))
            }
        }
    }

    @Test fun newSaveCannotCancelAnEraseAndRecoverOldAudioAfterFailure() {
        val store = store
        prepare(store, session(1, 2, 3))()
        val erase = store.prepareDelete()
        val save = prepare(store, session(7, 8, 9))
        store.afterWrite = { if (it == "pcm") error("Interrupted") }
        assertTrue(runCatching { save() }.isFailure)
        assertTrue(erase())
        assertNull(SessionStore(directory.root).load(Session()))
    }

    @Test fun corruptGenerationReportsErrorAndRetainsPreviousPair() {
        for (damage in listOf("json", "pcm", "clicks", "marker", "format")) {
            val store = store
            prepare(store, session(1, 2, 3))()
            prepare(store, session(4, 5, 6, 7))()
            val pcm = currentFile(".pcm")
            val meta = currentFile(".json")
            when (damage) {
                "json" -> meta.writeText("{")
                "pcm" -> pcm.writeBytes(byteArrayOf(0, 0))
                else -> {
                    val fields = Json.parseToJsonElement(meta.readText()).jsonObject.toMutableMap()
                    when (damage) {
                        "clicks" -> fields["clicks"] = JsonArray(listOf(JsonPrimitive(2), JsonPrimitive(1)))
                        "marker" -> fields["onsets"] = Json.parseToJsonElement("[[99,null]]")
                        "format" -> fields["sampleRate"] = JsonPrimitive(44100)
                    }
                    meta.writeText(JsonObject(fields).toString())
                }
            }
            val before = directory.root.listFiles()!!.associate { it.name to it.readBytes().toList() }
            val errors = mutableListOf<Exception>()
            val restored = Session()
            store.load(restored) { errors.add(it) }
            assertEquals(damage, 1, errors.size)
            assertArrayEquals(shortArrayOf(1, 2, 3), restored.pcmCopy())
            assertEquals(before, directory.root.listFiles()!!.associate { it.name to it.readBytes().toList() })
        }
    }

    @Test fun legacyPairLoadsAndNextSaveUsesManifest() {
        val pcm = File(directory.root, "session.pcm").apply { writeBytes(byteArrayOf(1, 0, 2, 0, 3, 0)) }
        val meta = File(directory.root, "session.json").apply {
            writeText("""{"clicks":[1],"onsets":[],"tempo":90,"latencyMs":10}""")
        }
        val store = store
        val loaded = Session()
        assertEquals(90, store.load(loaded)!!.first)
        assertArrayEquals(shortArrayOf(1, 2, 3), loaded.pcmCopy())
        store.afterWrite = { if (it == "metadata") error("Interrupted") }
        assertTrue(runCatching { prepare(store, loaded)() }.isFailure)
        assertTrue(pcm.exists()); assertTrue(meta.exists())
        store.afterWrite = {}
        assertTrue(prepare(store, loaded)())
        assertTrue(currentFile(".pcm").exists())
        assertFalse(pcm.exists()); assertFalse(meta.exists())
        assertNotNull(SessionStore(directory.root).load(Session()))
    }

    @Test fun failedEraseIsReportedAndDoesNotRestoreDeletedFiles() {
        val store = store
        prepare(store, session(1, 2, 3))()
        // A nonempty directory cannot be deleted as a legacy PCM file.
        val bad = File(directory.root, "session.pcm").apply { mkdir() }
        File(bad, "child").writeText("keep")
        assertTrue(runCatching { store.delete() }.isFailure)
        assertNull(SessionStore(directory.root).load(Session()))
    }
}
