package pl.local.withingsbridge.ble

import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.CoroutineWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import pl.local.withingsbridge.R
import pl.local.withingsbridge.ls
import pl.local.withingsbridge.data.BridgeDatabase
import pl.local.withingsbridge.data.Diagnostics
import pl.local.withingsbridge.data.MeasurementRepository
import pl.local.withingsbridge.health.AutomaticExportScheduler
import pl.local.withingsbridge.health.AutomaticExportSettingsStore
import pl.local.withingsbridge.security.LocalSecretStore
import pl.local.withingsbridge.sync.SyncCoordinator
import pl.local.withingsbridge.sync.SyncToken
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/** Keeps the current scan-result BluetoothDevice only in memory; no rotating address is persisted. */
internal object BackgroundBleDeviceRegistry {
    private val devices = ConcurrentHashMap<String, BluetoothDevice>()

    fun put(device: BluetoothDevice): String {
        val id = UUID.randomUUID().toString()
        devices[id] = device
        if (devices.size > MAX_ENTRIES) devices.keys.take(devices.size - MAX_ENTRIES).forEach(devices::remove)
        return id
    }

    fun take(id: String): BluetoothDevice? = devices.remove(id)

    private const val MAX_ENTRIES = 4
}

internal object BackgroundBleSyncWork {
    private const val WORK_STATE_TIMEOUT_SECONDS = 5L

    /**
     * Returns true when the unique chain already has running, enqueued or retrying work, false when it is idle, and
     * null when WorkManager cannot answer safely. The receiver checks this before taking the session lease so a KEEP
     * request that WorkManager would ignore cannot leave a permanently held lease behind.
     */
    fun hasUnfinishedWork(
        context: Context,
        uniqueWorkName: String = BackgroundBleWorkPolicy.UNIQUE_WORK_NAME,
    ): Boolean? = runCatching {
        WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWork(uniqueWorkName)
            .get(WORK_STATE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .orEmpty()
            .any { !it.state.isFinished }
    }.getOrNull()

    fun enqueue(
        context: Context,
        device: BluetoothDevice,
        correlationId: String,
        uniqueWorkName: String = BackgroundBleWorkPolicy.UNIQUE_WORK_NAME,
    ): String? {
        val app = context.applicationContext
        val requestId = BackgroundBleDeviceRegistry.put(device)
        return try {
            val workInput = BackgroundBleWorkPolicy.input(requestId, correlationId)
            val request = OneTimeWorkRequestBuilder<BackgroundBleSyncWorker>()
                .setInputData(
                    Data.Builder()
                        .putString(BackgroundBleSyncWorker.KEY_REQUEST_ID, workInput.requestId)
                        .putString(BackgroundBleSyncWorker.KEY_CORRELATION_ID, workInput.correlationId)
                        .build(),
                )
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setInitialDelay(0, TimeUnit.MILLISECONDS)
                .addTag(BackgroundBleSyncWorker.TAG)
                .build()
            WorkManager.getInstance(app).enqueueUniqueWork(
                uniqueWorkName,
                BackgroundBleWorkPolicy.existingWorkPolicy(),
                request,
            )
            request.id.toString()
        } catch (_: Exception) {
            BackgroundBleDeviceRegistry.take(requestId)
            null
        }
    }
}

/** Android 12+ BLE PendingIntent receivers hand off to a short, expedited job instead of launching an FGS. */
class BackgroundBleSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    private var ble: ScaleBleClient? = null

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val state = AutoBleStateStore(applicationContext)
        val correlationId = inputData.getString(KEY_CORRELATION_ID) ?: state.correlationId() ?: UUID.randomUUID().toString()
        BackgroundBleTrace.log(
            applicationContext,
            correlationId,
            "BG_WORK_STARTED",
            "workId=$id; attempt=$runAttemptCount; expedited=best_effort; ${AutoBleRuntimeDiagnostics.describe(applicationContext)}",
        )
        val requestId = inputData.getString(KEY_REQUEST_ID)
        val device = requestId?.let(BackgroundBleDeviceRegistry::take)
        BackgroundBleTrace.log(
            applicationContext,
            correlationId,
            "BG_DEVICE_RESOLVED",
            "source=${if (device == null) "fallback_scan" else "live_scan_result"}; deviceAvailable=${device != null}; registryIdPresent=${requestId != null}",
        )
        if (!state.snapshot().enabled) {
            AutoBleController.endAutoSync(applicationContext)
            BackgroundBleTrace.log(applicationContext, correlationId, "BG_WORK_FINISHED", "status=skipped; reason=autosync_disabled")
            return@withContext Result.success()
        }

        // The BroadcastReceiver normally owns the in-process lock. After process recreation, acquire it here.
        // The token identifies this session; it is the receiver's token when the receiver already holds the lease.
        val sessionToken = AutoBleController.resumeAutoSync(applicationContext)
            // A manual session owns the radio; retry later instead of opening a second GATT connection.
            ?: return@withContext Result.retry()
        state.setRegistration(false, applicationContext.ls(R.string.auto_msg_sync_running))
        var completionStatus = "status=started"
        try {
            if (!AutoBleController.requiredPermissionGranted(applicationContext)) {
                state.recordError(applicationContext.ls(R.string.auto_err_nearby_missing_sync))
                completionStatus = "status=skipped; reason=bluetooth_permission_missing"
                return@withContext Result.success()
            }
            if (!AutoBleController.isBluetoothEnabled(applicationContext)) {
                state.recordError(applicationContext.ls(R.string.auto_msg_bt_off))
                completionStatus = "status=skipped; reason=bluetooth_disabled"
                return@withContext Result.success()
            }
            // The receiver stops the system scan before the first attempt. A WorkManager retry starts without the
            // receiver, so claim the radio explicitly and never keep a PendingIntent scan beside the worker scan.
            AutoBleController.disableScanOnly(applicationContext)

            val completed = withTimeoutOrNull(TimeUnit.MINUTES.toMillis(MAX_RUNTIME_MINUTES)) {
                runScaleSync(device, correlationId, sessionToken)
            }
            if (completed == null) {
                state.recordError(applicationContext.ls(R.string.auto_err_bg_timeout))
                Diagnostics(applicationContext).add("BLE background: the WorkManager job timed out.")
                completionStatus = "status=timeout; limitMinutes=$MAX_RUNTIME_MINUTES"
                if (runAttemptCount < MAX_AUTO_RETRIES) Result.retry() else Result.success()
            } else if (completed) {
                completionStatus = "status=success"
                Result.success()
            } else {
                completionStatus = "status=failed; retry=${runAttemptCount < MAX_AUTO_RETRIES}"
                if (runAttemptCount < MAX_AUTO_RETRIES) Result.retry() else Result.success()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            completionStatus = "status=cancelled"
            throw e
        } catch (e: Exception) {
            state.recordError(applicationContext.ls(R.string.auto_err_bg_failed_ex, e.javaClass.simpleName))
            Diagnostics(applicationContext).add("BLE background: the WorkManager job failed; exception=${e.javaClass.simpleName}.")
            completionStatus = "status=failed; exception=${e.javaClass.simpleName}; retry=${runAttemptCount < MAX_AUTO_RETRIES}"
            if (runAttemptCount < MAX_AUTO_RETRIES) Result.retry() else Result.success()
        } finally {
            // NonCancellable: this block must finish even when the worker coroutine was cancelled.
            withContext(NonCancellable) {
                // GATT cleanup runs on the main thread. Wait (bounded) until it is done before releasing the lease
                // and re-registering monitoring, so no new session or scan can start while the old GATT is open.
                val client = ble
                ble = null
                val closed = client?.disposeAndAwait(GATT_CLEANUP_TIMEOUT_MILLIS) ?: true
                if (!closed) {
                    // Main thread did not acknowledge in time. The lease is still released so that it is never held
                    // forever, but the situation is recorded.
                    BackgroundBleTrace.log(applicationContext, correlationId, "BG_GATT_CLOSED", "status=dispose_not_acknowledged; timeoutMs=$GATT_CLEANUP_TIMEOUT_MILLIS")
                }
                AutoBleController.endAutoSync(applicationContext, sessionToken)
                BackgroundBleTrace.log(applicationContext, correlationId, "BG_WORK_FINISHED", completionStatus)
                if (state.snapshot().enabled) AutoBleController.refresh(applicationContext)
            }
        }
    }

    private suspend fun runScaleSync(device: BluetoothDevice?, correlationId: String, sessionToken: SyncToken): Boolean = suspendCancellableCoroutine { continuation ->
        val state = AutoBleStateStore(applicationContext)
        val diagnostics = Diagnostics(applicationContext)
        val terminal = AtomicBoolean(false)
        val cancellationRequested = AtomicBoolean(false)
        val client = ScaleBleClient(
            context = applicationContext,
            secretStore = LocalSecretStore(applicationContext),
            repository = MeasurementRepository(BridgeDatabase.get(applicationContext)),
            diagnostics = diagnostics,
            onStatus = { message -> state.setRegistration(false, message) },
            onScanDiagnostics = {},
            onResult = { result ->
                state.recordSyncSuccess()
                diagnostics.add("BLE background: read finished; received=${result.received}; new=${result.saved}; duplicates=${result.duplicates}.")
                if (AutomaticExportSettingsStore(applicationContext).read().enabled) {
                    AutomaticExportScheduler.scheduleEnabledProfiles(applicationContext, correlationId)
                    BackgroundBleTrace.log(applicationContext, correlationId, "BG_AUTO_EXPORT_RESULT", "status=scheduled; records=${result.received}")
                } else {
                    BackgroundBleTrace.log(applicationContext, correlationId, "BG_AUTO_EXPORT_RESULT", "status=not_requested; reason=automatic_export_disabled")
                }
            },
            onFinished = { success, message ->
                if (!success && !cancellationRequested.get()) {
                    val error = message ?: applicationContext.ls(R.string.auto_err_ble_sync_failed)
                    state.recordError(error)
                    diagnostics.add("BLE background: synchronization failed; reason=$error")
                }
                if (terminal.compareAndSet(false, true) && continuation.isActive) continuation.resume(success)
            },
            onBackgroundEvent = { stage, details ->
                BackgroundBleTrace.log(applicationContext, correlationId, stage, details)
            },
            onPhase = { phase, failure -> SyncCoordinator.publish(sessionToken, phase, failure) },
        )
        ble = client
        continuation.invokeOnCancellation {
            cancellationRequested.set(true)
            client.dispose()
        }
        try {
            if (device != null) {
                diagnostics.add("BLE background: using the BluetoothDevice from the current ScanResult; the address is not persisted.")
                client.startFromDetectedDevice(device)
            } else {
                diagnostics.add("BLE background: no live device for this worker attempt; starting a filtered BLE scan.")
                client.startScan()
            }
        } catch (e: Exception) {
            state.recordError(applicationContext.ls(R.string.auto_err_connect_start, e.javaClass.simpleName))
            if (terminal.compareAndSet(false, true) && continuation.isActive) continuation.resume(false)
        }
    }

    companion object {
        const val KEY_REQUEST_ID = "scan_request_id"
        const val KEY_CORRELATION_ID = "scan_correlation_id"
        const val TAG = "withings-background-ble-sync"
        const val UNIQUE_WORK_NAME = BackgroundBleWorkPolicy.UNIQUE_WORK_NAME
        const val MAX_AUTO_RETRIES = 2
        private const val GATT_CLEANUP_TIMEOUT_MILLIS = 3_000L
        private const val MAX_RUNTIME_MINUTES = 9L
    }
}
