package pl.local.withingsbridge.ble

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Low-frequency repair path for the case where the process was killed while Bluetooth was toggled off. A runtime
 * Bluetooth receiver cannot exist after process death, and ACTION_STATE_CHANGED is not delivered to manifest
 * receivers on modern Android. The worker starts the process, installs the runtime receiver and restores the system
 * scan registration when needed. It never opens GATT and never interrupts an active manual or automatic session.
 */
class AutoBleWatchdogWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val state = AutoBleStateStore(applicationContext)
        if (!state.snapshot().enabled) return Result.success()
        AutoBleController.ensureBluetoothStateReceiver(applicationContext)
        val bluetoothEnabled = AutoBleController.isBluetoothEnabled(applicationContext)
        val sessionActive = AutoBleController.hasActiveSession()
        if (!AutoBleWatchdogPolicy.shouldRefreshRegistration(state.snapshot().enabled, bluetoothEnabled, sessionActive)) {
            return Result.success()
        }
        val before = state.snapshot()
        val after = AutoBleController.refresh(applicationContext)
        BackgroundBleTrace.log(
            applicationContext,
            state.correlationId() ?: WATCHDOG_CORRELATION_ID,
            "BT_WATCHDOG_RECONCILE",
            "bluetoothEnabled=$bluetoothEnabled; sessionActive=$sessionActive; " +
                "registeredBefore=${before.registered}; deliveryConfirmedBefore=${before.deliveryConfirmedForCurrentRegistration}; " +
                "registeredAfter=${after.registered}; deliveryConfirmedAfter=${after.deliveryConfirmedForCurrentRegistration}; " +
                "acceptedAtBefore=${before.registrationAcceptedAtMillis ?: "none"}; " +
                "acceptedAtAfter=${after.registrationAcceptedAtMillis ?: "none"}",
        )
        return Result.success()
    }

    private companion object {
        const val WATCHDOG_CORRELATION_ID = "00000000-0000-0000-0000-000000000001"
    }
}

internal object AutoBleWatchdog {
    private const val UNIQUE_WORK_NAME = "withings-ble-watchdog"

    fun schedule(context: Context) {
        val app = context.applicationContext
        runCatching {
            val request = PeriodicWorkRequestBuilder<AutoBleWatchdogWorker>(
                AutoBleWatchdogPolicy.INTERVAL_MINUTES,
                TimeUnit.MINUTES,
            ).build()
            WorkManager.getInstance(app).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        runCatching { WorkManager.getInstance(app).cancelUniqueWork(UNIQUE_WORK_NAME) }
    }
}
