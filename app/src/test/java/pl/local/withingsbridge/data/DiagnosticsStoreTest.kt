package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant

class DiagnosticsStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun store(max: Int = 3) = DiagnosticsStore(
        file = tmp.root.resolve("d/events.log"),
        executor = { it.run() },
        clock = { Instant.parse("2026-01-01T00:00:00Z") },
        maxEntries = max,
    )

    @Test
    fun redactsAtWriteTimeAndBoundsEntries() {
        val s = store()
        s.add("dev 00:11:22:33:44:55")
        (1..5).forEach { s.add("line $it") }
        val text = s.snapshotText()
        assertFalse(text.contains("00:11:22"))
        assertEquals(3, text.lines().size)
        assertTrue(text.endsWith("line 5"))
    }

    @Test
    fun persistsAcrossInstances() {
        store().add("persisted")
        assertTrue(store().snapshotText().contains("persisted"))
    }

    @Test
    fun clearEmptiesJournal() {
        val s = store()
        s.add("x")
        s.clear()
        assertEquals(DiagnosticsStore.EMPTY_TEXT, s.snapshotText())
    }
}
