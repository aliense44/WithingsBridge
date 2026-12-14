package pl.local.withingsbridge.ble

import android.Manifest
import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.WorkManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.Diagnostics
import pl.local.withingsbridge.ls
import pl.local.withingsbridge.sync.SyncCoordinator
import pl.local.withingsbridge.sync.SyncToken
import pl.local.withingsbridge.sync.SyncSource
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

data class AutoBleSnapshot(
    val enabled: Boolean = false,
    val registered: Boolean = false,
    val message: String = "",
    val lastSyncMillis: Long? = null,
    val lastError: String? = null,
    val activeDurationMillis: Long = 0L,
    val backgroundReceiverCount: Int = 0,
    val backgroundScanResultCount: Int = 0,
    val backgroundWbs13MatchCount: Int = 0,
    val lastBackgroundEvent: String? = null,
    val reconciliationPending: Boolean = false,
    val registrationAcceptedAtMillis: Long? = null,
    val lastScanDeliveryMillis: Long? = null,
    val deliveryConfirmedForCurrentRegistration: Boolean = false,
)

data class BackgroundScanDelivery(
    val firstForRegistration: Boolean,
    val registrationLatencyMillis: Long?,
)

internal const val AUTO_BLE_LAST_SYNC_KEY = "last_sync_wall_time"

/**
 * Observes the durable last-success timestamp. Kept separate from [AutoBleStateStore] so the listener contract can be
 * unit-tested without an Android Context.
 */
internal fun observeLastSyncChanges(prefs: SharedPreferences): Flow<Long?> = callbackFlow {
    fun emitCurrent() {
        trySend(prefs.getLong(AUTO_BLE_LAST_SYNC_KEY, 0L).takeIf { it > 0L })
    }
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == AUTO_BLE_LAST_SYNC_KEY) emitCurrent()
    }
    // Register before the initial read so a worker write between the read and registration cannot be missed.
    prefs.registerOnSharedPreferenceChangeListener(listener)
    emitCurrent()
    awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
}.conflate()

/** Durable user preference and conservative status for the system PendingIntent scan. */
class AutoBleStateStore(context: Context) {
    private val ctx = context.applicationContext
    private val prefs = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun snapshot(): AutoBleSnapshot {
        val now = SystemClock.elapsedRealtime()
        val persistedRegistered = prefs.getBoolean(KEY_REGISTERED, false)
        val registered = persistedRegistered && AutoBleController.registrationConfirmedInThisProcess()
        val reconciliationPending = persistedRegistered && !registered
        val activeSince = prefs.getLong(KEY_ACTIVE_SINCE, 0L)
        val registrationCorrelation = prefs.getString(KEY_CORRELATION_ID, null)
        val deliveredCorrelation = prefs.getString(KEY_DELIVERY_CORRELATION_ID, null)
        return AutoBleSnapshot(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            registered = registered,
            message = if (reconciliationPending) ctx.ls(R.string.auto_msg_reconciling) else
                (prefs.getString(KEY_MESSAGE, null) ?: ctx.ls(R.string.auto_msg_disabled)),
            lastSyncMillis = prefs.getLong(KEY_LAST_SYNC, 0L).takeIf { it > 0L },
            lastError = prefs.getString(KEY_LAST_ERROR, null),
            activeDurationMillis = prefs.getLong(KEY_ACTIVE_TOTAL, 0L) + if (registered && activeSince > 0L) (now - activeSince).coerceAtLeast(0L) else 0L,
            backgroundReceiverCount = prefs.getInt(KEY_BG_RECEIVER_COUNT, 0),
            backgroundScanResultCount = prefs.getInt(KEY_BG_RESULT_COUNT, 0),
            backgroundWbs13MatchCount = prefs.getInt(KEY_BG_MATCH_COUNT, 0),
            lastBackgroundEvent = prefs.getString(KEY_BG_LAST_EVENT, null),
            reconciliationPending = reconciliationPending,
            registrationAcceptedAtMillis = prefs.getLong(KEY_REGISTRATION_ACCEPTED_AT, 0L).takeIf { it > 0L },
            lastScanDeliveryMillis = prefs.getLong(KEY_LAST_SCAN_DELIVERY, 0L).takeIf { it > 0L },
            deliveryConfirmedForCurrentRegistration = AutoBleDeliveryPolicy.isConfirmedForRegistration(
                registrationCorrelation,
                deliveredCorrelation,
            ),
        )
    }

    fun setEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_ENABLED, enabled).apply() }

    fun setRegistration(active: Boolean, message: String) {
        val wasActive = prefs.getBoolean(KEY_REGISTERED, false)
        val nowElapsed = SystemClock.elapsedRealtime()
        val total = prefs.getLong(KEY_ACTIVE_TOTAL, 0L) +
            if (wasActive && !active) (nowElapsed - prefs.getLong(KEY_ACTIVE_SINCE, nowElapsed)).coerceAtLeast(0L) else 0L
        prefs.edit()
            .putBoolean(KEY_REGISTERED, active)
            .putString(KEY_MESSAGE, message.take(240))
            .putLong(KEY_ACTIVE_TOTAL, total)
            .putLong(KEY_ACTIVE_SINCE, if (active && !wasActive) nowElapsed else if (active) prefs.getLong(KEY_ACTIVE_SINCE, nowElapsed) else 0L)
            .apply()
    }

    /**
     * The single definition of "last successful synchronization" shared by manual and automatic reads: the wall-clock
     * time when the BLE read and its local Room save completed. It intentionally does not wait for Health Connect.
     */
    fun recordSyncSuccess() {
        prefs.edit().putLong(KEY_LAST_SYNC, System.currentTimeMillis()).remove(KEY_LAST_ERROR).apply()
    }

    /** Emits the persisted last-success timestamp whenever it changes, including changes written by a worker. */
    fun lastSyncChanges(): Flow<Long?> = observeLastSyncChanges(prefs)

    fun mayStartAutoSync(nowMillis: Long = System.currentTimeMillis()): Boolean =
        AutoBleTriggerPolicy.canStart(
            nowMillis = nowMillis,
            lastAttemptMillis = prefs.getLong(KEY_LAST_ATTEMPT, 0L),
            lastSuccessMillis = prefs.getLong(KEY_LAST_SYNC, 0L),
        )

    fun recordAutoSyncAttempt(nowMillis: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_LAST_ATTEMPT, nowMillis).apply()
    }

    fun mayRecoverRegistration(nowMillis: Long = System.currentTimeMillis()): Boolean =
        nowMillis - prefs.getLong(KEY_LAST_REGISTRATION_RECOVERY, 0L) >= AutoBleTriggerPolicy.MIN_RETRY_INTERVAL_MS

    fun recordRegistrationRecovery(nowMillis: Long = System.currentTimeMillis()) {
        prefs.edit().putLong(KEY_LAST_REGISTRATION_RECOVERY, nowMillis).apply()
    }

    fun correlationId(): String? = prefs.getString(KEY_CORRELATION_ID, null)

    fun setCorrelationId(value: String) { prefs.edit().putString(KEY_CORRELATION_ID, value).apply() }

    fun recordRegistrationAccepted(correlationId: String, nowMillis: Long = System.currentTimeMillis()) {
        prefs.edit {
            putLong(KEY_REGISTRATION_ACCEPTED_AT, nowMillis)
            putString(KEY_REGISTRATION_ACCEPTED_CORRELATION_ID, correlationId)
        }
    }

    fun recordBackgroundEvent(event: String) {
        prefs.edit().putString(KEY_BG_LAST_EVENT, event.take(700)).apply()
    }

    fun recordBackgroundScanDelivery(
        resultCount: Int,
        deliveredCorrelationId: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): BackgroundScanDelivery = synchronized(BG_COUNTER_LOCK) {
        val registrationCorrelation = prefs.getString(KEY_CORRELATION_ID, null)
        val previousDeliveryCorrelation = prefs.getString(KEY_DELIVERY_CORRELATION_ID, null)
        val deliveryCorrelation = deliveredCorrelationId ?: registrationCorrelation
        val firstForRegistration =
            AutoBleDeliveryPolicy.isConfirmedForRegistration(registrationCorrelation, deliveryCorrelation) &&
                !AutoBleDeliveryPolicy.isConfirmedForRegistration(registrationCorrelation, previousDeliveryCorrelation)
        val acceptedCorrelation = prefs.getString(KEY_REGISTRATION_ACCEPTED_CORRELATION_ID, null)
        val acceptedAt = prefs.getLong(KEY_REGISTRATION_ACCEPTED_AT, 0L)
        val latency = if (
            acceptedAt > 0L &&
            AutoBleDeliveryPolicy.isConfirmedForRegistration(deliveryCorrelation, acceptedCorrelation)
        ) (nowMillis - acceptedAt).coerceAtLeast(0L) else null
        prefs.edit()
            .putInt(KEY_BG_RECEIVER_COUNT, prefs.getInt(KEY_BG_RECEIVER_COUNT, 0) + 1)
            .putInt(KEY_BG_RESULT_COUNT, prefs.getInt(KEY_BG_RESULT_COUNT, 0) + resultCount.coerceAtLeast(0))
            .putLong(KEY_LAST_SCAN_DELIVERY, nowMillis)
            .putString(KEY_DELIVERY_CORRELATION_ID, deliveryCorrelation)
            .apply()
        BackgroundScanDelivery(firstForRegistration, latency)
    }

    fun recordBackgroundWbs13Match() {
        synchronized(BG_COUNTER_LOCK) {
            prefs.edit().putInt(KEY_BG_MATCH_COUNT, prefs.getInt(KEY_BG_MATCH_COUNT, 0) + 1).apply()
        }
    }

    fun recordError(message: String) {
        val edit = prefs.edit()
        if (message.isBlank()) edit.remove(KEY_LAST_ERROR) else edit.putString(KEY_LAST_ERROR, message.take(240))
        edit.apply()
    }

    private companion object {
        const val PREFERENCES = "background_ble_state"
        const val KEY_ENABLED = "enabled"
        const val KEY_REGISTERED = "registered"
        const val KEY_MESSAGE = "message"
        const val KEY_ACTIVE_SINCE = "active_since_elapsed"
        const val KEY_ACTIVE_TOTAL = "active_total_elapsed"
        const val KEY_LAST_SYNC = AUTO_BLE_LAST_SYNC_KEY
        const val KEY_LAST_ERROR = "last_error"
        const val KEY_LAST_ATTEMPT = "last_attempt_wall_time"
        const val KEY_LAST_REGISTRATION_RECOVERY = "last_registration_recovery_wall_time"
        const val KEY_CORRELATION_ID = "scan_correlation_id"
        const val KEY_REGISTRATION_ACCEPTED_AT = "scan_registration_accepted_wall_time"
        const val KEY_REGISTRATION_ACCEPTED_CORRELATION_ID = "scan_registration_accepted_correlation_id"
        const val KEY_LAST_SCAN_DELIVERY = "scan_last_delivery_wall_time"
        const val KEY_DELIVERY_CORRELATION_ID = "scan_delivery_correlation_id"
        const val KEY_BG_RECEIVER_COUNT = "bg_receiver_count"
        const val KEY_BG_RESULT_COUNT = "bg_scan_result_count"
        const val KEY_BG_MATCH_COUNT = "bg_wbs13_match_count"
        const val KEY_BG_LAST_EVENT = "bg_last_event"
        val BG_COUNTER_LOCK = Any()
    }
}

internal object AutoBleTriggerPolicy {
    const val MIN_RETRY_INTERVAL_MS = 60_000L

    /**
     * A completed read covers every measurement the scale had stored up to that point. Android may still deliver an
     * already-batched scan result from the same physical scan a few seconds after the session closes; without this
     * guard that stale result would open a second GATT connection and fail authentication. A real new weigh-in is
     * accepted again after the finite guard window, so automatic monitoring is never disabled permanently.
     */
    const val POST_SUCCESS_GUARD_MS = 60_000L

    fun canStart(nowMillis: Long, lastAttemptMillis: Long, lastSuccessMillis: Long = 0L): Boolean {
        val retryElapsed = nowMillis - lastAttemptMillis
        val successElapsed = nowMillis - lastSuccessMillis
        return retryElapsed >= MIN_RETRY_INTERVAL_MS &&
            (lastSuccessMillis <= 0L || successElapsed >= POST_SUCCESS_GUARD_MS)
    }
}

internal object AutoBleRegistrationPolicy {
    fun shouldRegister(enabled: Boolean, alreadyAccepted: Boolean, confirmedInProcess: Boolean): Boolean =
        enabled && !(alreadyAccepted && confirmedInProcess)
}

/**
 * Accepting startScan() only proves that Android registered the PendingIntent. It does not prove that a scan result
 * will be delivered later. Delivery is therefore tied to the correlation id of the registration that produced it.
 */
internal object AutoBleDeliveryPolicy {
    fun isConfirmedForRegistration(registrationCorrelationId: String?, deliveredCorrelationId: String?): Boolean =
        !registrationCorrelationId.isNullOrBlank() && registrationCorrelationId == deliveredCorrelationId
}

internal object AutoBleRuntimeDiagnostics {
    fun describe(context: Context): String {
        val processInfo = ActivityManager.RunningAppProcessInfo()
        runCatching { ActivityManager.getMyMemoryState(processInfo) }
        val process = "pid=${android.os.Process.myPid()}; importance=${processInfo.importance}"
        val screen = runCatching {
            "screenInteractive=${context.getSystemService(PowerManager::class.java)?.isInteractive ?: "unknown"}"
        }.getOrDefault("screenInteractive=unknown")
        val bluetooth = "bluetoothEnabled=${AutoBleController.isBluetoothEnabled(context)}"
        val permissions = if (Build.VERSION.SDK_INT >= 31) {
            "scanPermission=${if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED) "granted" else "missing"}; " +
                "connectPermission=${if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) "granted" else "missing"}"
        } else {
            "locationPermission=${if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) "granted" else "missing"}"
        }
        val batteryOptimization = "batteryOptimizationIgnored=${AutoBleController.batteryOptimizationIgnored(context)}"
        return "$process; $screen; $bluetooth; $permissions; $batteryOptimization"
    }
}

/** Filtered, low-power system scan. No rotating address is saved and there is no unfiltered background fallback. */
object AutoBleController {
    private val reconciledInThisProcess = AtomicBoolean(false)
    private val bluetoothStateReceiverRegistered = AtomicBoolean(false)

    /**
     * BluetoothAdapter.ACTION_STATE_CHANGED cannot be declared in the manifest for API 26+. Register it for the
     * lifetime of this process instead. RECEIVER_EXPORTED is required because Bluetooth broadcasts come from a
     * highly privileged framework app, not from the system UID.
     */
    internal fun ensureBluetoothStateReceiver(context: Context) {
        val app = context.applicationContext
        if (!bluetoothStateReceiverRegistered.compareAndSet(false, true)) return
        try {
            ContextCompat.registerReceiver(
                app,
                AutoBleRestartReceiver(),
                IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
                ContextCompat.RECEIVER_EXPORTED,
            )
        } catch (_: RuntimeException) {
            bluetoothStateReceiverRegistered.set(false)
        }
    }

    fun enable(context: Context): AutoBleSnapshot {
        val app = context.applicationContext
        AutoBleStateStore(app).setEnabled(true)
        return register(app, reconcile = !reconciledInThisProcess.get())
    }

    fun refresh(context: Context): AutoBleSnapshot {
        val app = context.applicationContext
        val state = AutoBleStateStore(app)
        return if (!state.snapshot().enabled) disable(app)
        else if (AutoSyncSessionLock.hasAnyActiveSession()) state.snapshot()
        else register(app, reconcile = !reconciledInThisProcess.get())
    }

    /**
     * Stops the PendingIntent scan. On Android 12+ BLUETOOTH_SCAN is checked first (the permission can be revoked
     * while monitoring is registered); a SecurityException raised between the check and the call is swallowed
     * because stopping a scan that cannot run is a no-op for the caller.
     */
    private fun stopScanSafely(app: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED
        ) return false
        return try {
            val scanner = scanner(app) ?: return false
            scanner.stopScan(pendingIntent(app, AutoBleStateStore(app).correlationId()))
            true
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    fun disable(context: Context): AutoBleSnapshot {
        val app = context.applicationContext
        stopScanSafely(app)
        AutoBleStateStore(app).setEnabled(false)
        AutoBleStateStore(app).setRegistration(false, app.ls(R.string.auto_msg_disabled_by_user))
        reconciledInThisProcess.set(false)
        runCatching {
            WorkManager.getInstance(app).cancelUniqueWork(BackgroundBleSyncWorker.UNIQUE_WORK_NAME).result.addListener(
                { AutoSyncSessionLock.releaseSource() },
                Executor { command -> command.run() },
            )
        }
        runCatching { app.stopService(Intent(app, BackgroundScaleSyncService::class.java)) }
        AutoBleWatchdog.cancel(app)
        return AutoBleStateStore(app).snapshot()
    }

    internal fun disableScanOnly(context: Context) {
        val app = context.applicationContext
        stopScanSafely(app)
        AutoBleStateStore(app).setRegistration(false, app.ls(R.string.auto_msg_syncing))
    }

    internal fun register(context: Context, reconcile: Boolean = !reconciledInThisProcess.get()): AutoBleSnapshot {
        val app = context.applicationContext
        val state = AutoBleStateStore(app)
        if (!state.snapshot().enabled) return disable(app)
        AutoBleWatchdog.schedule(app)
        ensureBluetoothStateReceiver(app)
        val missing = requiredPermissions().filter { permission ->
            ContextCompat.checkSelfPermission(app, permission) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            state.setRegistration(false, app.ls(if (Build.VERSION.SDK_INT >= 31) R.string.auto_msg_no_permission_nearby else R.string.auto_msg_no_permission_location))
            reconciledInThisProcess.set(false)
            return state.snapshot()
        }
        val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            state.setRegistration(false, app.ls(R.string.ble_fail_no_ble))
            reconciledInThisProcess.set(false)
            return state.snapshot()
        }
        if (!runCatching { adapter.isEnabled }.getOrDefault(false)) {
            state.setRegistration(false, app.ls(R.string.auto_msg_bt_off))
            reconciledInThisProcess.set(false)
            return state.snapshot()
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            state.setRegistration(false, app.ls(R.string.auto_msg_no_scanner))
            reconciledInThisProcess.set(false)
            return state.snapshot()
        }
        if (!AutoBleRegistrationPolicy.shouldRegister(true, state.snapshot().registered, reconciledInThisProcess.get()) && !reconcile) {
            return state.snapshot()
        }

        // A fresh process cannot query Android's registered PendingIntent scans. Stop the stable token
        // once before reinstalling it; subsequent Activity ON_RESUME calls are no-ops.
        if (reconcile) stopScanSafely(app)
        val previousRegistration = state.snapshot()
        val correlationId = UUID.randomUUID().toString()
        state.setCorrelationId(correlationId)
        val environment = AutoBleRuntimeDiagnostics.describe(app)
        BackgroundBleTrace.log(
            app,
            correlationId,
            "BG_SCAN_REGISTER_REQUESTED",
            "origin=auto_ble; filtry=service_uuid_prefix:${Wbs13PendingIntentFilterPlan.filter.uuid}; mask=${Wbs13PendingIntentFilterPlan.filter.mask}; mode=BALANCED(background_low_power); callback=ALL_MATCHES; reportDelayMs=${BackgroundBleScanSettingsPlan.REPORT_DELAY_MS}; reconcile=$reconcile; " +
                "previousDeliveryConfirmed=${previousRegistration.deliveryConfirmedForCurrentRegistration}; " +
                "previousRegistrationAcceptedAtMillis=${previousRegistration.registrationAcceptedAtMillis ?: "none"}; " +
                "previousLastDeliveryMillis=${previousRegistration.lastScanDeliveryMillis ?: "none"}; $environment",
        )
        val code = runCatching {
            scanner.startScan(filters(), backgroundScanSettings(), pendingIntent(app, correlationId))
        }.getOrElse { error ->
            state.setRegistration(false, app.ls(R.string.auto_msg_register_failed, error.javaClass.simpleName))
            state.recordError(app.ls(R.string.auto_err_scan, error.javaClass.simpleName))
            reconciledInThisProcess.set(false)
            BackgroundBleTrace.log(app, correlationId, "BG_SCAN_REGISTERED", "accepted=false; exception=${error.javaClass.simpleName}")
            return state.snapshot()
        }
        if (code == 0 || code == ScanCallback.SCAN_FAILED_ALREADY_STARTED) {
            val label = if (code == ScanCallback.SCAN_FAILED_ALREADY_STARTED) {
                app.ls(R.string.auto_msg_already_registered)
            } else {
                app.ls(R.string.auto_msg_registered)
            }
            state.setRegistration(true, label)
            state.recordRegistrationAccepted(correlationId)
            state.recordError("")
            reconciledInThisProcess.set(true)
            BackgroundBleTrace.log(app, correlationId, "BG_SCAN_REGISTERED", "accepted=true; androidResult=$code; systemAccepted=true; $environment")
        } else {
            state.setRegistration(false, app.ls(R.string.auto_msg_rejected, code))
            state.recordError(app.ls(R.string.auto_err_register_code, code))
            reconciledInThisProcess.set(false)
            BackgroundBleTrace.log(app, correlationId, "BG_SCAN_REGISTERED", "accepted=false; androidResult=$code; registered=false; $environment")
        }
        return state.snapshot()
    }

    internal fun invalidateRegistration(context: Context, message: String) {
        AutoBleStateStore(context).setRegistration(false, message)
        reconciledInThisProcess.set(false)
    }

    internal fun registrationConfirmedInThisProcess(): Boolean = reconciledInThisProcess.get()

    internal fun confirmDeliveredRegistration() {
        reconciledInThisProcess.set(true)
    }

    internal fun requiredPermissions(): List<String> = if (Build.VERSION.SDK_INT >= 31) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else listOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun scanner(context: Context): BluetoothLeScanner? =
        context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner

    internal fun pendingIntent(context: Context, correlationId: String? = AutoBleStateStore(context).correlationId()) =
        PendingIntentScanConfiguration.create(context, correlationId)

    internal fun filters(): List<ScanFilter> {
        return Wbs13PendingIntentFilterPlan.filters.map { filter ->
            ScanFilter.Builder().setServiceUuid(
                ParcelUuid(UUID.fromString(filter.uuid)),
                ParcelUuid(UUID.fromString(filter.mask)),
            ).build()
        }
    }

    private fun backgroundScanSettings() = ScanSettings.Builder()
        // The official PendingIntent sample pairs BALANCED with a short report delay. Android
        // downgrades the scan in background and periodically delivers screen-off batches.
        .setScanMode(BackgroundBleScanSettingsPlan.SCAN_MODE)
        .setCallbackType(BackgroundBleScanSettingsPlan.CALLBACK_TYPE)
        .setReportDelay(BackgroundBleScanSettingsPlan.REPORT_DELAY_MS)
        .build()

    internal fun recognizedWbs13(result: ScanResult): Boolean {
        val record = result.scanRecord ?: return false
        val serviceUuids = record.serviceUuids.orEmpty().map { it.uuid.toString() }
        val serviceData = record.serviceData.orEmpty().mapKeys { it.key.uuid.toString() }
        val match = WppAdvertisementMatcher.classify(serviceUuids, serviceData)
        return match.hasSupportedWbs13GattService
    }

    internal fun isBluetoothEnabled(context: Context): Boolean = runCatching {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
    }.getOrDefault(false)

    internal fun batteryOptimizationIgnored(context: Context): Boolean = runCatching {
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
    }.getOrDefault(false)

    internal fun requiredPermissionGranted(context: Context): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    internal fun beginAutoSync(context: Context): SyncToken? = AutoSyncSessionLock.acquire()
    internal fun hasActiveSession(): Boolean = AutoSyncSessionLock.hasAnyActiveSession()
    /** Adopts the session announced by the receiver (sharing its token) or starts a new one; null when blocked. */
    internal fun resumeAutoSync(context: Context): SyncToken? = AutoSyncSessionLock.acquireOrRenew()

    /** Releases [token] only when it is still the current session; without a token falls back to source-level. */
    internal fun endAutoSync(context: Context, token: SyncToken? = null) {
        if (token != null) AutoSyncSessionLock.release(token) else AutoSyncSessionLock.releaseSource()
    }
}

/** Thin adapter kept for the receiver and tests; the lease itself lives in [SyncCoordinator]. */
internal object AutoSyncSessionLock {
    fun acquire(): SyncToken? = SyncCoordinator.tryAcquire(SyncSource.AUTOMATIC)
    /** Used by a worker that resumes work for which the receiver already took the lease. */
    fun acquireOrRenew(): SyncToken? = SyncCoordinator.acquireOrRenew(SyncSource.AUTOMATIC)
    fun release(token: SyncToken): Boolean = SyncCoordinator.release(token)
    fun releaseSource() { SyncCoordinator.releaseSource(SyncSource.AUTOMATIC) }
    fun isActive(): Boolean = SyncCoordinator.isAutomaticSessionActive()
    fun hasAnyActiveSession(): Boolean = SyncCoordinator.holder() != null
}

internal data class PendingIntentScanPayload(
    val callbackType: Int?,
    val hasErrorCode: Boolean,
    val errorCode: Int?,
    val hasResultsExtra: Boolean,
    val results: List<ScanResult>,
)

/** Reads the documented scanner extras using the typed Parcelable API on Tiramisu and later. */
internal object PendingIntentScanPayloadReader {
    fun read(intent: Intent, apiLevel: Int): PendingIntentScanPayload {
        val hasError = intent.hasExtra(BluetoothLeScanner.EXTRA_ERROR_CODE)
        val errorCode = if (hasError) intent.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE, 0) else null
        val callbackType = if (intent.hasExtra(BluetoothLeScanner.EXTRA_CALLBACK_TYPE)) {
            intent.getIntExtra(BluetoothLeScanner.EXTRA_CALLBACK_TYPE, 0)
        } else null
        val hasResultsExtra = intent.hasExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT)
        // Build.VERSION.SDK_INT is checked directly so that Android Lint recognises the API 33 guard; apiLevel only
        // lets callers force the legacy path.
        val results = if (apiLevel >= 33 && Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, ScanResult::class.java).orEmpty()
        } else {
            @Suppress("DEPRECATION")
            (intent.getParcelableArrayListExtra<ScanResult>(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT) ?: arrayListOf())
        }
        return PendingIntentScanPayload(callbackType, hasError, errorCode, hasResultsExtra, results)
    }
}

class Wbs13ScanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val state = AutoBleStateStore(context)
        val correlationId = intent.getStringExtra(PendingIntentScanConfiguration.EXTRA_CORRELATION_ID)
            ?: state.correlationId()
            ?: UUID.randomUUID().toString()
        val payload = runCatching { PendingIntentScanPayloadReader.read(intent, Build.VERSION.SDK_INT) }.getOrElse { error ->
            val delivery = state.recordBackgroundScanDelivery(0, correlationId)
            logScanDelivery(context, correlationId, delivery)
            BackgroundBleTrace.log(
                context,
                correlationId,
                "BG_SCAN_RECEIVER_INVOKED",
                "action=${intent.action ?: "(none)"}; payloadParseException=${error.javaClass.simpleName}; ${AutoBleRuntimeDiagnostics.describe(context)}",
            )
            BackgroundBleTrace.log(context, correlationId, "BG_SCAN_ERROR", "stage=payload_parse; exception=${error.javaClass.simpleName}")
            return
        }
        val delivery = state.recordBackgroundScanDelivery(payload.results.size, correlationId)
        logScanDelivery(context, correlationId, delivery)
        BackgroundBleTrace.log(
            context,
            correlationId,
            "BG_SCAN_RECEIVER_INVOKED",
            "action=${intent.action ?: "(none)"}; callbackType=${payload.callbackType ?: "(none)"}; " +
                "hasErrorCode=${payload.hasErrorCode}; errorCode=${payload.errorCode ?: "(none)"}; " + AutoBleRuntimeDiagnostics.describe(context),
        )
        BackgroundBleTrace.log(
            context,
            correlationId,
            "BG_SCAN_RESULT_RECEIVED",
            "hasResultsExtra=${payload.hasResultsExtra}; results=${payload.results.size}; callbackType=${payload.callbackType ?: "(none)"}; " +
                "errorCode=${payload.errorCode ?: "(none)"}",
        )

        val pendingResult = goAsync()
        Thread {
            try {
                val enabled = state.snapshot().enabled
                if (enabled) AutoBleController.confirmDeliveredRegistration()
                if (payload.errorCode != null && payload.errorCode != 0) {
                    BackgroundBleTrace.log(context, correlationId, "BG_SCAN_ERROR", "errorCode=${payload.errorCode}; autosyncEnabled=$enabled")
                    if (enabled) {
                        state.recordError(context.ls(R.string.auto_err_system_scan, payload.errorCode))
                        AutoBleController.invalidateRegistration(context, context.ls(R.string.auto_msg_scan_error, payload.errorCode))
                    }
                    if (enabled && state.mayRecoverRegistration()) {
                        state.recordRegistrationRecovery()
                        val recovered = AutoBleController.refresh(context)
                        BackgroundBleTrace.log(
                            context,
                            correlationId,
                            "BG_SCAN_REGISTERED",
                            "recoveryAttempt=true; accepted=${recovered.registered}; message=${recovered.message}",
                        )
                    } else if (enabled) {
                        BackgroundBleTrace.log(context, correlationId, "BG_SCAN_ERROR", "recoverySkipped=throttled")
                    }
                    return@Thread
                }
                val matches = payload.results.map { result ->
                    val recognized = AutoBleController.recognizedWbs13(result)
                    BackgroundBleTrace.log(context, correlationId, "BG_SCAN_RESULT", resultDiagnostic(result, recognized))
                    result to recognized
                }
                val recognizedCount = matches.count { it.second }
                repeat(recognizedCount) { state.recordBackgroundWbs13Match() }
                val match = matches.firstOrNull { it.second }?.first
                if (payload.results.isEmpty()) {
                    BackgroundBleTrace.log(
                        context,
                        correlationId,
                        "BG_SCAN_EMPTY",
                        "status=${if (payload.hasResultsExtra) "empty_results_list" else "results_extra_missing"}",
                    )
                }
                if (!enabled) {
                    BackgroundBleTrace.log(context, correlationId, "BG_SCAN_IGNORED", "reason=autosync_disabled")
                    return@Thread
                }
                if (!AutoBleController.requiredPermissionGranted(context)) {
                    AutoBleController.invalidateRegistration(context, context.ls(R.string.auto_msg_no_nearby))
                    BackgroundBleTrace.log(context, correlationId, "BG_SCAN_IGNORED", "reason=bluetooth_permission_missing")
                    return@Thread
                }
                if (payload.results.isEmpty()) return@Thread
                if (match == null) {
                    BackgroundBleTrace.log(
                        context,
                        correlationId,
                        "BG_SCAN_NO_WBS13_MATCH",
                        "results=${payload.results.size}; recognizedWbs13=0; registered=${state.snapshot().registered}",
                    )
                    return@Thread
                }
                BackgroundBleTrace.log(context, correlationId, "BG_WBS13_MATCHED", resultDiagnostic(match, recognized = true))
                if (!state.mayStartAutoSync()) {
                    BackgroundBleTrace.log(
                        context,
                        correlationId,
                        "BG_WBS13_MATCHED",
                        "dispatch=skipped; reason=retry_cooldown; minRetryIntervalMs=${AutoBleTriggerPolicy.MIN_RETRY_INTERVAL_MS}; " +
                            "postSuccessGuardMs=${AutoBleTriggerPolicy.POST_SUCCESS_GUARD_MS}",
                    )
                    return@Thread
                }
                // A scan batch may be delivered after the session that consumed the same physical scan has closed.
                // Stop future batches while that session is still active; its owner refreshes monitoring when done.
                if (AutoBleController.hasActiveSession()) {
                    pauseScanWhileBusy(context)
                    BackgroundBleTrace.log(
                        context,
                        correlationId,
                        "BG_WBS13_MATCHED",
                        "dispatch=skipped; reason=session_already_active; scanPaused=true",
                    )
                    return@Thread
                }
                if (AutoBleDispatchPolicy.useWorkManager(Build.VERSION.SDK_INT)) {
                    when (BackgroundBleSyncWork.hasUnfinishedWork(context)) {
                        true -> {
                            pauseScanWhileBusy(context)
                            BackgroundBleTrace.log(
                                context,
                                correlationId,
                                "BG_WBS13_MATCHED",
                                "dispatch=skipped; reason=work_already_pending; scanPaused=true",
                            )
                            return@Thread
                        }
                        null -> {
                            BackgroundBleTrace.log(
                                context,
                                correlationId,
                                "BG_WBS13_MATCHED",
                                "dispatch=skipped; reason=work_state_unavailable",
                            )
                            return@Thread
                        }
                        false -> Unit
                    }
                }
                if (AutoBleController.beginAutoSync(context) == null) {
                    pauseScanWhileBusy(context)
                    BackgroundBleTrace.log(
                        context,
                        correlationId,
                        "BG_WBS13_MATCHED",
                        "dispatch=skipped; reason=session_already_active; scanPaused=true",
                    )
                    return@Thread
                }
                state.recordAutoSyncAttempt()
                AutoBleController.disableScanOnly(context)
                try {
                    if (AutoBleDispatchPolicy.useWorkManager(Build.VERSION.SDK_INT)) {
                        val workRequestId = BackgroundBleSyncWork.enqueue(context, match.device, correlationId)
                        BackgroundBleTrace.log(
                            context,
                            correlationId,
                            "BG_WORK_ENQUEUED",
                            "accepted=${workRequestId != null}; workRequestId=${workRequestId ?: "(none)"}; " +
                                "transport=WorkManager; expedited=true; uniquePolicy=${BackgroundBleWorkPolicy.existingWorkPolicy().name}; device=live_scan_result",
                        )
                        if (workRequestId == null) error("WorkManager enqueue failed")
                    } else {
                        val serviceIntent = Intent(context, BackgroundScaleSyncService::class.java)
                            .setAction(BackgroundScaleSyncService.ACTION_SYNC)
                            .putExtra(BluetoothDevice.EXTRA_DEVICE, match.device)
                            .putExtra(BackgroundBleSyncWorker.KEY_CORRELATION_ID, correlationId)
                        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(serviceIntent) else context.startService(serviceIntent)
                        BackgroundBleTrace.log(context, correlationId, "BG_WORK_ENQUEUED", "accepted=true; transport=connectedDevice_service")
                    }
                } catch (e: Exception) {
                    BackgroundBleTrace.log(context, correlationId, "BG_WORK_ENQUEUED", "accepted=false; exception=${e.javaClass.simpleName}")
                    AutoBleController.endAutoSync(context)
                    state.recordError(context.ls(R.string.auto_err_bg_start, e.javaClass.simpleName))
                    AutoBleController.refresh(context)
                }
            } catch (e: Exception) {
                BackgroundBleTrace.log(context, correlationId, "BG_SCAN_RECEIVER_ERROR", "exception=${e.javaClass.simpleName}")
            } finally {
                pendingResult.finish()
            }
        }.start()
    }

    /**
     * A separate event from BG_SCAN_REGISTERED: only an actual PendingIntent callback proves that Android delivered
     * a result for the current registration. An accepted registration alone is not treated as delivery.
     */
    private fun logScanDelivery(context: Context, correlationId: String, delivery: BackgroundScanDelivery) {
        if (!delivery.firstForRegistration) return
        BackgroundBleTrace.log(
            context,
            correlationId,
            "BG_SCAN_DELIVERY_CONFIRMED",
            "firstForRegistration=true; registrationLatencyMs=${delivery.registrationLatencyMillis ?: "unknown"}",
        )
    }

    /**
     * Stops the system scan while another session or queued worker owns the radio. If that work finished between the
     * caller's check and stopScan(), the scan is restored immediately instead of staying disabled until app resume.
     */
    private fun pauseScanWhileBusy(context: Context) {
        AutoBleController.disableScanOnly(context)
        if (AutoBleController.hasActiveSession()) return
        if (AutoBleDispatchPolicy.useWorkManager(Build.VERSION.SDK_INT) &&
            BackgroundBleSyncWork.hasUnfinishedWork(context) == true
        ) return
        AutoBleController.refresh(context)
    }

    private fun resultDiagnostic(result: ScanResult, recognized: Boolean): String {
        val record = result.scanRecord
        // Diagnostic only: BluetoothDevice.name needs BLUETOOTH_CONNECT, which monitoring must not require.
        val name = record?.deviceName?.takeIf(String::isNotBlank)
            ?.filter { it.code >= 0x20 && it.code != 0x7f }
            ?.take(64)
            ?: "(none)"
        val services = record?.serviceUuids.orEmpty().map { it.uuid.toString().lowercase() }.sorted()
        val manufacturerIds = record?.manufacturerSpecificData?.let { data ->
            (0 until data.size()).map { "0x%04X".format(data.keyAt(it)) }.sorted()
        }.orEmpty()
        val serviceDataUuids = record?.serviceData.orEmpty().keys.map { it.uuid.toString().lowercase() }.sorted()
        val detectedAt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", java.util.Locale.ROOT)
            .format(java.util.Date())
        return "name=$name; rssi=${result.rssi}; services=${services.ifEmpty { listOf("(none)") }.joinToString(",")}; " +
            "manufacturerIds=${manufacturerIds.ifEmpty { listOf("(none)") }.joinToString(",")}; " +
            "serviceDataUuids=${serviceDataUuids.ifEmpty { listOf("(none)") }.joinToString(",")}; " +
            "detectedAt=$detectedAt; recognizedWbs13=$recognized"
    }
}

internal object AutoBleDispatchPolicy {
    fun useWorkManager(apiLevel: Int): Boolean = apiLevel >= Build.VERSION_CODES.S
}

class AutoBleRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = AutoBleStateStore(context)
        val before = store.snapshot()
        if (!before.enabled) return
        AutoBleController.ensureBluetoothStateReceiver(context)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // System scan registrations do not survive a reboot or package replacement.
                // Reset the monotonic timer baseline before confirming a fresh registration.
                AutoBleController.invalidateRegistration(context, context.ls(R.string.auto_msg_recheck))
                AutoBleController.refresh(context)
            }
            BluetoothAdapter.ACTION_STATE_CHANGED -> {
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                val previous = intent.getIntExtra(BluetoothAdapter.EXTRA_PREVIOUS_STATE, BluetoothAdapter.ERROR)
                val action = AutoBleBluetoothStatePolicy.actionFor(state)
                val after = when (action) {
                    AutoBleBluetoothAction.REREGISTER -> {
                        // The adapter was toggled, so any registration accepted before STATE_OFF is stale.
                        AutoBleController.invalidateRegistration(context, context.ls(R.string.auto_msg_recheck))
                        AutoBleController.refresh(context)
                    }
                    AutoBleBluetoothAction.INVALIDATE -> {
                        AutoBleController.invalidateRegistration(context, context.ls(R.string.auto_msg_bt_off))
                        AutoBleStateStore(context).snapshot()
                    }
                    AutoBleBluetoothAction.IGNORE -> return
                }
                BackgroundBleTrace.log(
                    context,
                    store.correlationId() ?: BT_STATE_CORRELATION_ID,
                    "BT_STATE_CHANGED",
                    "state=${AutoBleBluetoothStatePolicy.stateName(state)}; " +
                        "previous=${AutoBleBluetoothStatePolicy.stateName(previous)}; action=${action.name}; " +
                        "enabled=${before.enabled}; registeredBefore=${before.registered}; " +
                        "deliveryConfirmedBefore=${before.deliveryConfirmedForCurrentRegistration}; " +
                        "acceptedAtBefore=${before.registrationAcceptedAtMillis ?: "none"}; " +
                        "registeredAfter=${after.registered}; " +
                        "deliveryConfirmedAfter=${after.deliveryConfirmedForCurrentRegistration}; " +
                        "acceptedAtAfter=${after.registrationAcceptedAtMillis ?: "none"}; " +
                        "adapterEnabled=${AutoBleController.isBluetoothEnabled(context)}",
                )
            }
        }
    }

    private companion object {
        const val BT_STATE_CORRELATION_ID = "00000000-0000-0000-0000-000000000000"
    }
}
