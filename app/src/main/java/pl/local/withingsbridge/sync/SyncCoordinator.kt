package pl.local.withingsbridge.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lease plus shared UI state. Free of Android types so that the ownership rules can be unit-tested on the JVM.
 *
 * Rule: a phase is published only by the holder of the current [SyncToken]. A callback from an older, released or
 * expired session carries a token that is no longer current and is ignored, so it can never overwrite the state of
 * a newer session.
 */
internal class SyncCoordinatorCore(
    private val lease: SyncLease,
    private val clock: () -> Long,
) {
    private val _state = MutableStateFlow(SyncUiState())
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    /** Token of the session that published the current state (used to clear a stuck busy state on release). */
    private var publisher: SyncToken? = null

    @Synchronized
    fun tryAcquire(source: SyncSource): SyncToken? = lease.tryAcquire(source)

    @Synchronized
    fun acquireOrRenew(source: SyncSource): SyncToken? = lease.acquireOrRenew(source)

    /**
     * Releases the lease when [token] is current. If that session left a busy phase behind (for example the client
     * stopped without a terminal phase), the state is reset to IDLE so the UI cannot stay busy forever.
     */
    @Synchronized
    fun release(token: SyncToken): Boolean {
        val released = lease.release(token)
        if (released && publisher == token && _state.value.isBusy) {
            _state.value = SyncUiState(phase = SyncPhase.IDLE, source = token.source, updatedAtMillis = clock())
        }
        return released
    }

    /** Token-less release for paths that never obtained a token. See [SyncLease.releaseSource]. */
    @Synchronized
    fun releaseSource(source: SyncSource) {
        lease.releaseSource(source)
    }

    @Synchronized
    fun holder(): SyncSource? = lease.holder()

    @Synchronized
    fun isAutomaticSessionActive(): Boolean = lease.holder() == SyncSource.AUTOMATIC

    /** Publishes only while [token] is the current session. Returns false (and changes nothing) otherwise. */
    @Synchronized
    fun publish(token: SyncToken, phase: SyncPhase, failure: SyncFailure = SyncFailure.NONE): Boolean {
        if (!lease.isCurrent(token)) return false
        _state.value = SyncUiState(
            phase = phase,
            source = token.source,
            failure = if (phase == SyncPhase.FAILED) failure else SyncFailure.NONE,
            updatedAtMillis = clock(),
        )
        publisher = token
        return true
    }

    /**
     * Reports a failure of a request that never started a session (for example a missing permission). Accepted only
     * while no session holds the lease, so it cannot overwrite an active session's state.
     */
    @Synchronized
    fun publishWithoutSession(source: SyncSource, phase: SyncPhase, failure: SyncFailure = SyncFailure.NONE): Boolean {
        if (lease.holder() != null) return false
        _state.value = SyncUiState(
            phase = phase,
            source = source,
            failure = if (phase == SyncPhase.FAILED) failure else SyncFailure.NONE,
            updatedAtMillis = clock(),
        )
        publisher = null
        return true
    }

    /**
     * A request was refused because another session owns the radio. The shared [state] belongs to the running
     * session and is never touched here; the caller reports the refusal through its own status message. Only in the
     * unlikely race where the lease was freed in the meantime is the refusal recorded as state (the caller's own
     * request was not started, so there is no running session to protect). Returns true when state was changed.
     */
    @Synchronized
    fun publishRefused(source: SyncSource): Boolean {
        if (lease.holder() != null) return false
        _state.value = SyncUiState(
            phase = SyncPhase.FAILED,
            source = source,
            failure = SyncFailure.OTHER_SESSION_ACTIVE,
            updatedAtMillis = clock(),
        )
        publisher = null
        return true
    }

    @Synchronized
    fun reset() {
        lease.releaseAny()
        publisher = null
        _state.value = SyncUiState()
    }
}

/** Process-wide instance used by the manual path (ViewModel) and the automatic paths (worker, legacy service). */
object SyncCoordinator {
    private val core = SyncCoordinatorCore(SyncLease(clock = System::currentTimeMillis), System::currentTimeMillis)

    val state: StateFlow<SyncUiState> get() = core.state

    internal fun tryAcquire(source: SyncSource): SyncToken? = core.tryAcquire(source)
    internal fun acquireOrRenew(source: SyncSource): SyncToken? = core.acquireOrRenew(source)
    internal fun release(token: SyncToken): Boolean = core.release(token)
    internal fun releaseSource(source: SyncSource) = core.releaseSource(source)
    fun holder(): SyncSource? = core.holder()
    fun isAutomaticSessionActive(): Boolean = core.isAutomaticSessionActive()
    internal fun publish(token: SyncToken, phase: SyncPhase, failure: SyncFailure = SyncFailure.NONE): Boolean =
        core.publish(token, phase, failure)
    fun publishWithoutSession(source: SyncSource, phase: SyncPhase, failure: SyncFailure = SyncFailure.NONE): Boolean =
        core.publishWithoutSession(source, phase, failure)
    fun publishRefused(source: SyncSource): Boolean = core.publishRefused(source)
    internal fun resetForTests() = core.reset()
}
