package pl.local.withingsbridge.sync

/**
 * Mutual exclusion for the single physical BLE session the scale allows.
 *
 * A session owns the lease until it releases it or the lease expires. The expiry protects against a lock that stays
 * held forever when a deferred work request never runs or a process is killed in an unfortunate moment.
 *
 * The class is intentionally free of Android types so that it can be unit-tested on the JVM.
 */
/**
 * Proof of ownership of one synchronization session. [id] is unique per lease instance and never reused, so a late
 * callback or release from an older session of the same [source] cannot affect a newer one.
 */
internal data class SyncToken(val source: SyncSource, val id: Long)

internal class SyncLease(
    private val clock: () -> Long,
    private val leaseMillis: Long = DEFAULT_LEASE_MILLIS,
) {
    private var current: SyncToken? = null
    private var expiresAt = 0L
    private var lastId = 0L

    /** Takes the lease if it is free (or expired) and returns a fresh token; null when another session holds it. */
    @Synchronized
    fun tryAcquire(source: SyncSource): SyncToken? {
        if (isHeldLocked()) return null
        return issue(source)
    }

    /**
     * Used by a worker that resumes work already announced by the scan receiver: when [source] already holds the
     * lease, the existing token is shared and the expiry is renewed; when the lease is free a fresh token is issued.
     * Returns null only when the other source holds it.
     */
    @Synchronized
    fun acquireOrRenew(source: SyncSource): SyncToken? {
        if (isHeldLocked()) {
            val held = current ?: return null
            if (held.source != source) return null
            expiresAt = clock() + leaseMillis
            return held
        }
        return issue(source)
    }

    /** Releases the lease only when [token] is the current one. Returns true when the lease was released. */
    @Synchronized
    fun release(token: SyncToken): Boolean {
        if (!isHeldLocked() || current != token) return false
        clear()
        return true
    }

    /** True while [token] is the current, unexpired session. */
    @Synchronized
    fun isCurrent(token: SyncToken): Boolean = isHeldLocked() && current == token

    /**
     * Source-level release for code that never received a token (a scan receiver whose dispatch failed, or the
     * monitoring-disabled path). Prefer [release] with a token everywhere a session object exists.
     */
    @Synchronized
    fun releaseSource(source: SyncSource) {
        if (current?.source == source) clear()
    }

    @Synchronized
    fun releaseAny() = clear()

    @Synchronized
    fun holder(): SyncSource? = if (isHeldLocked()) current?.source else null

    @Synchronized
    fun currentToken(): SyncToken? = if (isHeldLocked()) current else null

    private fun issue(source: SyncSource): SyncToken {
        val token = SyncToken(source, ++lastId)
        current = token
        expiresAt = clock() + leaseMillis
        return token
    }

    private fun isHeldLocked(): Boolean {
        if (current == null) return false
        if (clock() >= expiresAt) {
            clear()
            return false
        }
        return true
    }

    private fun clear() {
        current = null
        expiresAt = 0L
    }

    companion object {
        /** A full background session is capped at 9 minutes by the worker; the lease outlives it slightly. */
        const val DEFAULT_LEASE_MILLIS = 12 * 60_000L
    }
}
