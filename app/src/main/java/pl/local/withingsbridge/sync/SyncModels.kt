package pl.local.withingsbridge.sync

/** Who started the current synchronization session. */
enum class SyncSource { MANUAL, AUTOMATIC }

/**
 * Coarse, UI-facing phase of one synchronization session. The BLE client maps its internal GATT/WPP states onto
 * these values; the UI never inspects status strings to decide what is happening.
 */
enum class SyncPhase {
    IDLE,
    SCANNING,
    CONNECTING,
    PAIRING,
    AUTHENTICATING,
    READING,
    SAVING,
    FINALIZING,
    DONE,
    FAILED,
}

/** Machine-readable failure reason. Display text is resolved from Android string resources in the UI layer. */
enum class SyncFailure {
    NONE,
    GENERIC,
    BLUETOOTH_OFF,
    PERMISSION,
    KL_MISSING,
    KL_UNREADABLE,
    KL_MISMATCH,
    AUTH_REJECTED,
    PAIRING_FAILED,
    SCALE_NOT_FOUND,
    TIMEOUT,
    DISCONNECTED,
    SAVE_FAILED,
    PROTOCOL,
    OTHER_SESSION_ACTIVE,
}

/** Immutable snapshot of the synchronization state shared by the UI, the worker and the service. */
data class SyncUiState(
    val phase: SyncPhase = SyncPhase.IDLE,
    val source: SyncSource? = null,
    val failure: SyncFailure = SyncFailure.NONE,
    /** Epoch millis of the last transition; used by the UI to show recency, never to drive logic. */
    val updatedAtMillis: Long = 0L,
) {
    /** True while a session owns the radio, so a second session must not be started. */
    val isBusy: Boolean
        get() = phase != SyncPhase.IDLE && phase != SyncPhase.DONE && phase != SyncPhase.FAILED

    val isFailed: Boolean get() = phase == SyncPhase.FAILED
}
