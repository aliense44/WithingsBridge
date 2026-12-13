package pl.local.withingsbridge.ble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import pl.local.withingsbridge.MainActivity
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.BridgeDatabase
import pl.local.withingsbridge.data.Diagnostics
import pl.local.withingsbridge.data.MeasurementRepository
import pl.local.withingsbridge.health.AutomaticExportScheduler
import pl.local.withingsbridge.health.AutomaticExportSettingsStore
import pl.local.withingsbridge.security.LocalSecretStore
import pl.local.withingsbridge.sync.SyncCoordinator
import pl.local.withingsbridge.sync.SyncToken
import java.util.UUID

class BackgroundScaleSyncService : Service() {
    private var ble: ScaleBleClient? = null
    private var terminal = false
    private var sessionToken: SyncToken? = null
    private var correlationId: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_SYNC) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        startForegroundCompat()
        if (ble != null) return START_NOT_STICKY
        val attemptId = intent.getStringExtra(BackgroundBleSyncWorker.KEY_CORRELATION_ID)
            ?: AutoBleStateStore(this).correlationId()
            ?: UUID.randomUUID().toString()
        correlationId = attemptId
        // Adopt the receiver's session (shared token). A manual session owning the radio blocks this one.
        val token = AutoBleController.resumeAutoSync(this)
        if (token == null) {
            BackgroundBleTrace.log(this, attemptId, "BG_WORK_FINISHED", "status=skipped; reason=other_session_active")
            terminal = true
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        sessionToken = token
        BackgroundBleTrace.log(this, attemptId, "BG_WORK_STARTED", "transport=connectedDevice_service; api=${Build.VERSION.SDK_INT}; ${AutoBleRuntimeDiagnostics.describe(this)}")
        val device = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
        BackgroundBleTrace.log(this, attemptId, "BG_DEVICE_RESOLVED", "source=receiver_intent; deviceAvailable=${device != null}")
        if (device == null) {
            finish(false, "System nie przekazał urządzenia z wyniku skanowania BLE.")
            return START_NOT_STICKY
        }
        val state = AutoBleStateStore(this)
        state.setRegistration(false, "Trwa automatyczna synchronizacja WBS13.")
        val repository = MeasurementRepository(BridgeDatabase.get(this))
        // A new session after a finished one must be able to report its own result.
        terminal = false
        ble?.dispose()
        ble = ScaleBleClient(
            context = this,
            secretStore = LocalSecretStore(this),
            repository = repository,
            diagnostics = Diagnostics(this),
            onStatus = { message ->
                state.setRegistration(false, message)
                updateNotification(message)
            },
            onScanDiagnostics = {},
            onResult = { result ->
                state.recordSyncSuccess()
                Diagnostics(this).add("BLE background: synchronizacja zakończona; odebrane=${result.received}; nowe=${result.saved}; duplikaty=${result.duplicates}.")
                if (AutomaticExportSettingsStore(this).read().enabled) {
                    AutomaticExportScheduler.scheduleEnabledProfiles(this, attemptId)
                    BackgroundBleTrace.log(this, attemptId, "BG_AUTO_EXPORT_RESULT", "status=scheduled; records=${result.received}")
                } else {
                    BackgroundBleTrace.log(this, attemptId, "BG_AUTO_EXPORT_RESULT", "status=not_requested; reason=automatic_export_disabled")
                }
            },
            onFinished = { success, message -> finish(success, message) },
            onBackgroundEvent = { stage, details -> BackgroundBleTrace.log(this, attemptId, stage, details) },
            onPhase = { phase, failure -> SyncCoordinator.publish(token, phase, failure) },
        )
        try {
            ble?.startFromDetectedDevice(device)
        } catch (e: Exception) {
            finish(false, "Automatyczne połączenie BLE nie powiodło się (${e.javaClass.simpleName}).")
        }
        return START_NOT_STICKY
    }

    private fun finish(success: Boolean, message: String?) {
        if (terminal) return
        terminal = true
        val attemptId = correlationId ?: AutoBleStateStore(this).correlationId() ?: UUID.randomUUID().toString()
        val state = AutoBleStateStore(this)
        if (!success) {
            val error = message ?: "Automatyczna synchronizacja nie powiodła się."
            state.recordError(error)
            Diagnostics(this).add("BLE background: synchronizacja nieudana; przyczyna=$error")
        }
        val client = ble
        val token = sessionToken
        ble = null
        sessionToken = null
        // Lease release and monitoring refresh wait for the GATT cleanup. dispose() runs inline on the main thread
        // (where service callbacks arrive) and otherwise posts; the callback fires after cleanup in both cases.
        val afterCleanup = {
            AutoBleController.endAutoSync(this, token)
            BackgroundBleTrace.log(this, attemptId, "BG_WORK_FINISHED", "status=${if (success) "success" else "failed"}; errorPresent=${message != null}")
            if (state.snapshot().enabled) AutoBleController.refresh(this)
            if (success) state.setRegistration(state.snapshot().registered, state.snapshot().message)
        }
        if (client == null) afterCleanup() else client.dispose {
            client.reportBackgroundGattClosedIfNeeded()
            afterCleanup()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (!terminal) finish(false, "Usługa synchronizacji BLE została zatrzymana przez system.")
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        createNotificationChannel()
        val notification = buildNotification("Wykryto wagę. Rozpoczynam odczyt…")
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(message: String) {
        // Only the update is skipped without POST_NOTIFICATIONS; startForeground() never depends on it.
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        }
        val manager = getSystemService(NotificationManager::class.java) ?: return
        try {
            manager.notify(NOTIFICATION_ID, buildNotification(message))
        } catch (_: SecurityException) {
            // Permission revoked between the check and the call.
        }
    }

    private fun buildNotification(message: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bridge)
            .setContentTitle("Withings Bridge")
            .setContentText(message.take(120))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Synchronizacja wagi", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Widoczna tylko podczas połączenia i odczytu pomiarów z wagi."
                },
            )
        }
    }

    companion object {
        const val ACTION_SYNC = "pl.local.withingsbridge.action.SYNC_WBS13"
        private const val CHANNEL_ID = "wbs13_sync"
        private const val NOTIFICATION_ID = 4211
    }
}
