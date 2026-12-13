package pl.local.withingsbridge.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide owner of "which synchronization session may talk to the scale" and of the shared [SyncUiState].
 *
 * The manual path (ViewModel) and the automatic paths (WorkManager worker, legacy foreground service) all acquire the
 * lease here before opening a GATT connection, and publish their phase here. The UI observes [state] only.
 */
object SyncCoordinator {
    private val lease = SyncLease(clock = System::currentTimeMillis)
    private val _state = MutableStateFlow(SyncUiState())
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    /** Starts a session for [source]; false when another session already owns the radio. */
    fun tryAcquire(source: SyncSource): Boolean = lease.tryAcquire(source)

    /** For a worker that resumes work announced by the receiver (which already holds the automatic lease). */
    fun acquireOrRenew(source: SyncSource): Boolean = lease.acquireOrRenew(source)

    fun release(source: SyncSource) {
        lease.release(source)
    }

    fun holder(): SyncSource? = lease.holder()

    fun isAutomaticSessionActive(): Boolean = lease.holder() == SyncSource.AUTOMATIC

    /** Publishes a phase only when [source] still owns the session or no session is recorded as active. */
    fun publish(source: SyncSource, phase: SyncPhase, failure: SyncFailure = SyncFailure.NONE) {
        _state.value = SyncUiState(
            phase = phase,
            source = source,
            failure = if (phase == SyncPhase.FAILED) failure else SyncFailure.NONE,
            updatedAtMillis = System.currentTimeMillis(),
        )
    }

    /** Publishes that a manual request was refused because an automatic session is running. */
    fun publishRefused(source: SyncSource) {
        publish(source, SyncPhase.FAILED, SyncFailure.OTHER_SESSION_ACTIVE)
    }

    internal fun resetForTests() {
        lease.releaseAny()
        _state.value = SyncUiState()
    }
}
