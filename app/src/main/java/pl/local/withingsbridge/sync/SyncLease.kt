package pl.local.withingsbridge.sync

/**
 * Mutual exclusion for the single physical BLE session the scale allows.
 *
 * A session owns the lease until it releases it or the lease expires. The expiry protects against a lock that stays
 * held forever when a deferred work request never runs or a process is killed in an unfortunate moment.
 *
 * The class is intentionally free of Android types so that it can be unit-tested on the JVM.
 */
internal class SyncLease(
    private val clock: () -> Long,
    private val leaseMillis: Long = DEFAULT_LEASE_MILLIS,
) {
    private var owner: SyncSource? = null
    private var expiresAt = 0L

    /** Takes the lease if it is free (or expired). Returns false when another session holds it. */
    @Synchronized
    fun tryAcquire(source: SyncSource): Boolean {
        if (isHeldLocked()) return false
        owner = source
        expiresAt = clock() + leaseMillis
        return true
    }

    /**
     * Used by a worker that resumes work already announced by the scan receiver: succeeds when the lease is free or
     * already belongs to [source], and renews the expiry. Returns false only when the other source holds it.
     */
    @Synchronized
    fun acquireOrRenew(source: SyncSource): Boolean {
        if (isHeldLocked() && owner != source) return false
        owner = source
        expiresAt = clock() + leaseMillis
        return true
    }

    /** Releases the lease only when [source] owns it, so a late release cannot free another session's lease. */
    @Synchronized
    fun release(source: SyncSource) {
        if (owner == source) clear()
    }

    @Synchronized
    fun releaseAny() = clear()

    @Synchronized
    fun holder(): SyncSource? = if (isHeldLocked()) owner else null

    private fun isHeldLocked(): Boolean {
        if (owner == null) return false
        if (clock() >= expiresAt) {
            clear()
            return false
        }
        return true
    }

    private fun clear() {
        owner = null
        expiresAt = 0L
    }

    companion object {
        /** A full background session is capped at 9 minutes by the worker; the lease outlives it slightly. */
        const val DEFAULT_LEASE_MILLIS = 12 * 60_000L
    }
}
