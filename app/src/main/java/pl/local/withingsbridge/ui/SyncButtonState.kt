package pl.local.withingsbridge.ui

import pl.local.withingsbridge.security.KlStoreStatus

/** Presentation for the main BLE action. Missing prerequisites are explained on tap, not hidden. */
internal data class SyncButtonState(
    val enabled: Boolean,
    val label: String,
    val hint: String?,
)

internal fun syncButtonState(busy: Boolean, klStatus: KlStoreStatus): SyncButtonState = SyncButtonState(
    enabled = true,
    label = if (busy) "Przerwij" else "Skanuj i synchronizuj",
    hint = when {
        busy -> null
        !klStatus.usable -> klStatus.userMessage()
        else -> null
    },
)
