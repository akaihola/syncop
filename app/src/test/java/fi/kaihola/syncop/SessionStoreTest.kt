package fi.kaihola.syncop

import fi.kaihola.syncop.model.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SessionStoreTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun pendingSaveCannotRestoreErasedData() {
        val store = SessionStore(directory.root)
        val session = Session().apply { append(shortArrayOf(1, 2, 3), 3); addClick(1) }
        val save = store.prepareSave(session, 120, 0, ClickDensity.QUARTER, MeasurementGrid.QUARTER)
        session.clear()
        store.delete()
        save()
        assertNull(store.load(Session()))
        assertFalse(File(directory.root, "session.pcm").exists())
        assertFalse(File(directory.root, "session.json").exists())
    }

    @Test fun saveUsesSnapshotAndOlderSaveCannotReplaceNewerOne() {
        val store = SessionStore(directory.root)
        val session = Session().apply { append(shortArrayOf(1, 2, 3), 3); addClick(1) }
        val old = store.prepareSave(session, 120, 0, ClickDensity.QUARTER, MeasurementGrid.QUARTER)
        session.append(shortArrayOf(4), 1)
        session.addClick(3)
        val current = store.prepareSave(session, 90, 10, ClickDensity.HALF, MeasurementGrid.EIGHTH)
        session.clear()
        current()
        old()
        val loaded = Session()
        val settings = store.load(loaded)!!
        assertArrayEquals(shortArrayOf(1, 2, 3, 4), loaded.pcmCopy())
        assertEquals(listOf(1L, 3L), loaded.clicks)
        assertEquals(90, settings.first)
        assertEquals(10, settings.second)
        store.delete()
        assertNull(store.load(Session()))
    }
}
