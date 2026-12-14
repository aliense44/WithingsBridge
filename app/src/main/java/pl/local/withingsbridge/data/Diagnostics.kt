package pl.local.withingsbridge.data

import android.content.Context
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Public facade used across the app. All instances share one process-wide [DiagnosticsStore], so there is a single
 * writer regardless of how many short-lived facades the receivers, workers and services create.
 *
 * [add] never blocks the caller on disk I/O. [copyableText] may read the journal from disk the first time it is called
 * and therefore must be called off the main thread.
 */
class Diagnostics(context: Context) {
    private val store = DiagnosticsStore.get(context.applicationContext)

    fun add(message: String) = store.add(message)

    fun copyableText(): String = store.snapshotText()

    fun clear() = store.clear()

    /** Clears the journal and waits until the clear is durable; optionally records one new entry atomically. */
    fun clearAndAwait(message: String? = null) = store.clearAndAwait(message)

    companion object {
        const val CLEARED_MARKER = "Diagnostics: cleared by user."
    }
}

/**
 * Bounded journal persisted as plain text in the no-backup directory.
 *
 * Concurrency model: every mutation of the in-memory list and of the file happens while holding [lock]; disk writes
 * are queued on a single-thread [executor], so writers cannot interleave and lost updates are impossible.
 */
internal class DiagnosticsStore(
    private val file: File,
    private val executor: Executor,
    private val clock: () -> Instant = Instant::now,
    private val maxEntries: Int = MAX_ENTRIES,
    private val maxMessageLength: Int = MAX_MESSAGE_LENGTH,
) {
    private val lock = Any()
    private val entries = ArrayDeque<String>()
    private var loaded = false
    private var linesOnDisk = 0
    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())

    fun add(message: String) {
        val line = formatLine(message)
        executor.execute {
            synchronized(lock) {
                ensureLoaded()
                appendLineLocked(line)
            }
        }
    }

    fun snapshotText(): String = synchronized(lock) {
        ensureLoaded()
        if (entries.isEmpty()) EMPTY_TEXT else entries.joinToString("\n")
    }

    fun clear() {
        executor.execute {
            synchronized(lock) { clearLocked() }
        }
    }

    /**
     * The caller may wait off the main thread. The optional message is appended under the same lock, so it cannot be
     * lost to a concurrent add, while an add queued after this call is never removed by the clear.
     */
    fun clearAndAwait(message: String? = null) {
        val done = CountDownLatch(1)
        executor.execute {
            try {
                synchronized(lock) {
                    clearLocked()
                    if (!message.isNullOrBlank()) appendLineLocked(formatLine(message))
                }
            } finally {
                done.countDown()
            }
        }
        done.await()
    }

    private fun formatLine(message: String): String =
        "${formatter.format(clock())}  ${DiagnosticsRedactor.sanitizeLine(message, maxMessageLength)}"

    private fun clearLocked() {
        entries.clear()
        loaded = true
        linesOnDisk = 0
        // Truncate rather than delete: even if deletion is refused, a restart must not resurrect old entries.
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText("", Charsets.UTF_8)
        }
    }

    private fun appendLineLocked(line: String) {
        entries.addLast(line)
        var trimmed = false
        while (entries.size > maxEntries) { entries.removeFirst(); trimmed = true }
        runCatching {
            file.parentFile?.mkdirs()
            if (trimmed && linesOnDisk >= maxEntries * REWRITE_FACTOR) rewrite() else {
                file.appendText(line + "\n", Charsets.UTF_8)
                linesOnDisk++
            }
        }
    }

    private fun rewrite() {
        file.writeText(entries.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
        linesOnDisk = entries.size
    }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val stored = runCatching { if (file.exists()) file.readLines(Charsets.UTF_8) else emptyList() }.getOrDefault(emptyList())
        linesOnDisk = stored.size
        stored.filter(String::isNotBlank).takeLast(maxEntries).forEach(entries::addLast)
    }

    companion object {
        const val MAX_ENTRIES = 300
        const val MAX_MESSAGE_LENGTH = 900
        private const val REWRITE_FACTOR = 1.5
        private const val LEGACY_PREFERENCES = "bridge_diagnostics"
        const val EMPTY_TEXT = "No diagnostic entries."

        @Volatile private var instance: DiagnosticsStore? = null

        fun get(appContext: Context): DiagnosticsStore = instance ?: synchronized(this) {
            val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "diagnostics-writer").apply { isDaemon = true } }
            // The pre-2.1 journal lived in SharedPreferences and could contain full device addresses. Drop it once.
            executor.execute { runCatching { appContext.deleteSharedPreferences(LEGACY_PREFERENCES) } }
            DiagnosticsStore(
                file = File(appContext.noBackupFilesDir, "diagnostics/events.log"),
                executor = executor,
            ).also { instance = it }
        }
    }
}
