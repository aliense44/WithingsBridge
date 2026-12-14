package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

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

    @Test
    fun clearPersistsAcrossInstances() {
        val s = store()
        s.add("x")
        s.clearAndAwait()
        assertEquals(DiagnosticsStore.EMPTY_TEXT, store().snapshotText())
    }

    @Test
    fun emptyJournalReturnsPlaceholder() {
        assertEquals(DiagnosticsStore.EMPTY_TEXT, store().snapshotText())
    }

    @Test
    fun largeJournalKeepsChronologicalOrderAndBound() {
        val s = store(max = 5)
        (1..100).forEach { s.add("line $it") }
        val messages = s.snapshotText().lines().map { it.substringAfter("  ") }
        assertEquals(listOf("line 96", "line 97", "line 98", "line 99", "line 100"), messages)
    }

    @Test
    fun clearAndAwaitCanLeaveOneSafeMarker() {
        val s = store()
        s.add("before")
        s.clearAndAwait(Diagnostics.CLEARED_MARKER)
        val lines = s.snapshotText().lines()
        assertEquals(1, lines.size)
        assertTrue(lines.single().endsWith(Diagnostics.CLEARED_MARKER))
        assertFalse(s.snapshotText().contains("before"))
    }

    @Test
    fun clearKeepsEntryQueuedAfterIt() {
        val executor = QueueExecutor()
        val s = DiagnosticsStore(
            file = tmp.root.resolve("d/events.log"),
            executor = executor,
            clock = { Instant.parse("2026-01-01T00:00:00Z") },
        )
        s.add("before")
        executor.runAll()

        val clearer = Thread { s.clearAndAwait("cleared") }
        clearer.start()
        val clearTask = executor.awaitTask()
        s.add("after")
        clearTask.run()
        clearer.join(5_000)
        executor.runAll()

        val messages = s.snapshotText().lines().map { it.substringAfter("  ") }
        assertEquals(listOf("cleared", "after"), messages)
    }

    @Test
    fun clearDeletesOnlyTheDiagnosticsJournal() {
        val unrelated = tmp.root.resolve("d/measurements.db")
        unrelated.parentFile?.mkdirs()
        unrelated.writeText("keep-me")
        val s = store()
        s.add("x")
        s.clear()
        assertTrue(unrelated.exists())
        assertEquals("keep-me", unrelated.readText())
    }

    private class QueueExecutor : Executor {
        private val tasks = LinkedBlockingQueue<Runnable>()

        override fun execute(command: Runnable) {
            tasks.add(command)
        }

        fun awaitTask(): Runnable = requireNotNull(tasks.poll(5, TimeUnit.SECONDS)) { "task was not queued" }

        fun runAll() {
            while (true) (tasks.poll() ?: return).run()
        }
    }
}
