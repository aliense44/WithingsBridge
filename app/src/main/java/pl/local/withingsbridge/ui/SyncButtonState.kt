package pl.local.withingsbridge.ui

import androidx.annotation.StringRes
import pl.local.withingsbridge.R
import pl.local.withingsbridge.security.KlStoreStatus

/** Presentation for the main BLE action. Missing prerequisites are explained on tap, not hidden. */
internal data class SyncButtonState(
    val enabled: Boolean,
    @StringRes val labelRes: Int,
    /** When set, the hint shown under the button is this status's user message. */
    val hintStatus: KlStoreStatus?,
)

internal fun syncButtonState(busy: Boolean, klStatus: KlStoreStatus): SyncButtonState = SyncButtonState(
    enabled = true,
    labelRes = if (busy) R.string.sync_action_cancel else R.string.sync_action_start,
    hintStatus = if (!busy && !klStatus.usable) klStatus else null,
)
