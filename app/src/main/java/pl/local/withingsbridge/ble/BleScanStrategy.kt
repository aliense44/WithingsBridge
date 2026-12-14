package pl.local.withingsbridge.ble

import android.bluetooth.BluetoothAdapter
import android.content.Context

internal enum class BleScanMode { WPP_UUID_FILTERED, UNFILTERED }

internal fun BleScanMode.label(): String = when (this) {
    BleScanMode.WPP_UUID_FILTERED -> "WPP UUID filtered"
    BleScanMode.UNFILTERED -> "unfiltered"
}

/** WBS13 keeps a device-specific tail in the WPP service UUID; that tail is deliberately masked. */
internal object WppServiceUuidFilter {
    const val SERVICE_UUID = "00000020-5749-5448-0010-000000000000"
    const val SERVICE_UUID_MASK = "FFFFFFFF-FFFF-FFFF-FFFF-000000000000"

    fun matches(uuid: String): Boolean {
        val actual = runCatching { java.util.UUID.fromString(uuid) }.getOrNull() ?: return false
        val value = java.util.UUID.fromString(SERVICE_UUID)
        val mask = java.util.UUID.fromString(SERVICE_UUID_MASK)
        return (actual.mostSignificantBits and mask.mostSignificantBits) ==
            (value.mostSignificantBits and mask.mostSignificantBits) &&
            (actual.leastSignificantBits and mask.leastSignificantBits) ==
            (value.leastSignificantBits and mask.leastSignificantBits)
    }
}

internal object BleScanStrategy {
    const val FILTERED_SCAN_WINDOW_MS = 12_000L

    fun initialMode(knownWbs13: Boolean): BleScanMode =
        if (knownWbs13) BleScanMode.WPP_UUID_FILTERED else BleScanMode.UNFILTERED

    fun shouldFallback(mode: BleScanMode, fallbackUsed: Boolean, elapsedMillis: Long): Boolean =
        mode == BleScanMode.WPP_UUID_FILTERED && !fallbackUsed && elapsedMillis >= FILTERED_SCAN_WINDOW_MS
}

internal data class ServiceUuidScanFilter(val uuid: String, val mask: String)

/** Match the WBS13 service/model prefix while leaving its device-specific identity tail unconstrained. */
internal object Wbs13PendingIntentFilterPlan {
    val filter = ServiceUuidScanFilter(
        uuid = WppServiceUuidFilter.SERVICE_UUID,
        mask = WppServiceUuidFilter.SERVICE_UUID_MASK,
    )
    val filters: List<ServiceUuidScanFilter> = listOf(filter)
}

/** Android fills scan results into this broadcast, so the PendingIntent must be mutable on S+. */
internal object PendingIntentScanConfiguration {
    const val REQUEST_CODE = 8301
    const val RECEIVER_ACTION = "pl.local.withingsbridge.action.WBS13_SCAN_RESULT"
    const val EXTRA_CORRELATION_ID = "pl.local.withingsbridge.extra.BG_SCAN_CORRELATION_ID"

    fun flagsForApi(apiLevel: Int): Int = android.app.PendingIntent.FLAG_UPDATE_CURRENT or
        (if (apiLevel >= 31) android.app.PendingIntent.FLAG_MUTABLE else 0)

    fun create(context: android.content.Context, correlationId: String?, requestCode: Int = REQUEST_CODE): android.app.PendingIntent =
        android.app.PendingIntent.getBroadcast(
            context,
            requestCode,
            android.content.Intent(context, Wbs13ScanReceiver::class.java)
                .setAction(RECEIVER_ACTION)
                .putExtra(EXTRA_CORRELATION_ID, correlationId),
            flagsForApi(android.os.Build.VERSION.SDK_INT),
        )
}

internal object BackgroundBleWorkPolicy {
    const val UNIQUE_WORK_NAME = "withings-background-ble-sync"

    /**
     * KEEP never replaces a running worker or a scheduled retry. A duplicate scan is rejected before enqueueing, so
     * the new request is accepted only when the previous chain has finished; this avoids APPEND_OR_REPLACE building
     * a queue of redundant GATT sessions behind a running read. A genuine failed attempt still uses WorkManager's
     * retry mechanism, and a finished chain accepts the next real measurement normally.
     */
    fun existingWorkPolicy(): androidx.work.ExistingWorkPolicy = androidx.work.ExistingWorkPolicy.KEEP
    fun input(requestId: String, correlationId: String): BackgroundBleWorkInput = BackgroundBleWorkInput(requestId, correlationId)
}

internal data class BackgroundBleWorkInput(val requestId: String, val correlationId: String)

internal object BackgroundBleScanSettingsPlan {
    const val SCAN_MODE = android.bluetooth.le.ScanSettings.SCAN_MODE_BALANCED
    const val CALLBACK_TYPE = android.bluetooth.le.ScanSettings.CALLBACK_TYPE_ALL_MATCHES
    const val REPORT_DELAY_MS = 3_000L
}

/** Stores model/service-family facts only. A rotating BLE address is never persisted. */
internal class KnownScaleStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    val isWbs13Configured: Boolean
        get() = preferences.getBoolean(KEY_CONFIGURED, false) &&
            preferences.getString(KEY_MODEL, null) == MODEL_WBS13 &&
            preferences.getString(KEY_SERVICE_PREFIX, null) == Wpp.SERVICE_PREFIX

    fun rememberWbs13() {
        preferences.edit()
            .putBoolean(KEY_CONFIGURED, true)
            .putString(KEY_MODEL, MODEL_WBS13)
            .putString(KEY_SERVICE_PREFIX, Wpp.SERVICE_PREFIX)
            .apply()
    }

    private companion object {
        const val PREFERENCES = "known_withings_scale"
        const val KEY_CONFIGURED = "wbs13_configured"
        const val KEY_MODEL = "model"
        const val KEY_SERVICE_PREFIX = "wpp_service_prefix"
        const val MODEL_WBS13 = "WBS13"
    }
}

/**
 * Android's BLE stack can reject a connect with status 133 when connectGatt() follows stopScan() immediately.
 * A short bounded settle delay lets the controller finish releasing the scan before the central opens GATT.
 */
internal object GattConnectPolicy {
    const val SETTLE_DELAY_MS = 500L
}

internal enum class GattFailureAction { RETRY_AFTER_RESCAN, FAIL }

/** Guarantees cleanup happens before either a fresh scan or terminal error handling. */
internal object GattRecoveryPolicy {
    const val GATT_ERROR_133 = 133
    const val GATT_CONNECTION_TIMEOUT = 147

    /**
     * Bounded recovery for a transient controller/stack failure. The first retry stays close to the previous
     * behaviour; the second one waits longer so the controller can finish releasing the closed client. Two retries
     * are enough to cover a transient rejection without turning a real outage into an endless reconnect loop.
     */
    const val MAX_RETRIES = 2
    private val RETRY_DELAYS_MS = longArrayOf(1_200L, 3_000L)

    fun retryDelayMillis(retryIndex: Int): Long = RETRY_DELAYS_MS[retryIndex.coerceIn(0, RETRY_DELAYS_MS.lastIndex)]

    fun connectionStatusName(status: Int): String = when (status) {
        0 -> "GATT_SUCCESS"
        GATT_ERROR_133 -> "GATT_ERROR_133"
        GATT_CONNECTION_TIMEOUT -> "GATT_CONNECTION_TIMEOUT"
        5 -> "GATT_INSUFFICIENT_AUTHENTICATION"
        8 -> "GATT_CONNECTION_TIMEOUT_OR_SUPERVISION_TIMEOUT"
        19 -> "REMOTE_USER_TERMINATED_CONNECTION"
        22 -> "CONNECTION_TERMINATED_BY_LOCAL_HOST"
        34 -> "LMP_RESPONSE_TIMEOUT"
        62 -> "CONNECTION_FAILED_TO_BE_ESTABLISHED"
        15 -> "GATT_INSUFFICIENT_ENCRYPTION"
        else -> "GATT_STATUS_UNKNOWN"
    }

    /** Controller/stack statuses that commonly clear after a fresh scan and reconnect. Everything else fails fast. */
    private val TRANSIENT_STATUSES = setOf(GATT_ERROR_133, GATT_CONNECTION_TIMEOUT, 8, 34, 62)

    fun isTransient(status: Int): Boolean = status in TRANSIENT_STATUSES

    fun descriptorStatusName(status: Int): String = when (status) {
        0 -> "GATT_SUCCESS"
        5 -> "GATT_INSUFFICIENT_AUTHENTICATION"
        13 -> "GATT_INVALID_ATTRIBUTE_LENGTH"
        15 -> "GATT_INSUFFICIENT_ENCRYPTION"
        else -> "GATT_STATUS_UNKNOWN"
    }

    fun handleConnectionFailure(
        status: Int,
        retriesUsed: Int,
        closeExistingGatt: () -> Unit,
        rescan: () -> Unit,
        fail: () -> Unit,
    ): GattFailureAction {
        closeExistingGatt()
        if (isTransient(status) && retriesUsed < MAX_RETRIES) {
            rescan()
            return GattFailureAction.RETRY_AFTER_RESCAN
        }
        fail()
        return GattFailureAction.FAIL
    }
}

/** Identity check used by every GATT callback so a late callback can never act on a newer client/session. */
internal object GattCallbackPolicy {
    fun isCurrent(callbackGatt: Any?, callbackSession: Long, activeGatt: Any?, activeSession: Long?): Boolean =
        callbackGatt != null && callbackGatt === activeGatt && callbackSession == activeSession
}

/**
 * Manifest receivers cannot receive BluetoothAdapter.ACTION_STATE_CHANGED on API 26+: it is not an implicit
 * broadcast exception. The action therefore has to be handled by a runtime receiver while the process exists.
 * STATE_ON always invalidates the old registration first because Android drops scans when the adapter is turned off.
 */
internal enum class AutoBleBluetoothAction { REREGISTER, INVALIDATE, IGNORE }

internal object AutoBleBluetoothStatePolicy {
    fun actionFor(state: Int): AutoBleBluetoothAction = when (state) {
        BluetoothAdapter.STATE_ON -> AutoBleBluetoothAction.REREGISTER
        BluetoothAdapter.STATE_OFF, BluetoothAdapter.STATE_TURNING_OFF -> AutoBleBluetoothAction.INVALIDATE
        else -> AutoBleBluetoothAction.IGNORE
    }

    fun stateName(state: Int): String = when (state) {
        BluetoothAdapter.STATE_ON -> "STATE_ON"
        BluetoothAdapter.STATE_OFF -> "STATE_OFF"
        BluetoothAdapter.STATE_TURNING_ON -> "STATE_TURNING_ON"
        BluetoothAdapter.STATE_TURNING_OFF -> "STATE_TURNING_OFF"
        else -> "STATE_UNKNOWN($state)"
    }
}

/** A periodic worker only repairs a missing registration; it never competes with a running BLE session. */
internal object AutoBleWatchdogPolicy {
    const val INTERVAL_MINUTES = 15L

    fun shouldRefreshRegistration(enabled: Boolean, bluetoothEnabled: Boolean, sessionActive: Boolean): Boolean =
        enabled && bluetoothEnabled && !sessionActive
}
