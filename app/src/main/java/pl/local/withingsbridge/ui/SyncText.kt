package pl.local.withingsbridge.ui

import androidx.annotation.StringRes
import pl.local.withingsbridge.R
import pl.local.withingsbridge.sync.SyncFailure
import pl.local.withingsbridge.sync.SyncPhase

@StringRes
internal fun SyncPhase.labelRes(): Int = when (this) {
    SyncPhase.IDLE -> R.string.sync_phase_idle
    SyncPhase.SCANNING -> R.string.sync_phase_scanning
    SyncPhase.CONNECTING -> R.string.sync_phase_connecting
    SyncPhase.PAIRING -> R.string.sync_phase_pairing
    SyncPhase.AUTHENTICATING -> R.string.sync_phase_authenticating
    SyncPhase.READING -> R.string.sync_phase_reading
    SyncPhase.SAVING -> R.string.sync_phase_saving
    SyncPhase.FINALIZING -> R.string.sync_phase_finalizing
    SyncPhase.DONE -> R.string.sync_phase_done
    SyncPhase.FAILED -> R.string.sync_phase_failed
}

@StringRes
internal fun SyncFailure.messageRes(): Int? = when (this) {
    SyncFailure.NONE -> null
    SyncFailure.GENERIC -> R.string.sync_fail_generic
    SyncFailure.BLUETOOTH_OFF -> R.string.sync_fail_bluetooth_off
    SyncFailure.PERMISSION -> R.string.sync_fail_permission
    SyncFailure.KL_MISSING -> R.string.sync_fail_kl_missing
    SyncFailure.KL_UNREADABLE -> R.string.sync_fail_kl_unreadable
    SyncFailure.KL_MISMATCH -> R.string.sync_fail_kl_mismatch
    SyncFailure.AUTH_REJECTED -> R.string.sync_fail_auth_rejected
    SyncFailure.PAIRING_FAILED -> R.string.sync_fail_pairing
    SyncFailure.SCALE_NOT_FOUND -> R.string.sync_fail_not_found
    SyncFailure.TIMEOUT -> R.string.sync_fail_timeout
    SyncFailure.DISCONNECTED -> R.string.sync_fail_disconnected
    SyncFailure.SAVE_FAILED -> R.string.sync_fail_save
    SyncFailure.PROTOCOL -> R.string.sync_fail_protocol
    SyncFailure.OTHER_SESSION_ACTIVE -> R.string.sync_fail_other_session
}

/** The ordered phases shown in the Device timeline. */
internal val syncTimeline = listOf(
    SyncPhase.SCANNING, SyncPhase.CONNECTING, SyncPhase.AUTHENTICATING, SyncPhase.READING, SyncPhase.SAVING, SyncPhase.DONE,
)
