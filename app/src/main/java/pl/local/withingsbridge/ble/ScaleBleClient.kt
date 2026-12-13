package pl.local.withingsbridge.ble

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.ParcelUuid
import android.util.SparseArray
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.local.withingsbridge.data.Diagnostics
import pl.local.withingsbridge.data.MeasurementRepository
import pl.local.withingsbridge.data.SaveSummary
import pl.local.withingsbridge.security.LocalSecretStore
import pl.local.withingsbridge.security.KlStoreFailure
import pl.local.withingsbridge.security.KlStoreStage
import pl.local.withingsbridge.sync.SyncFailure
import pl.local.withingsbridge.sync.SyncPhase
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

data class SyncResult(val saved: Int, val duplicates: Int, val received: Int)

/** BLE is driven only while the app is visible. A match connects once, reads the full store, then closes GATT. */
internal class ScaleBleClient(
    context: Context,
    private val secretStore: LocalSecretStore,
    private val repository: MeasurementRepository,
    private val diagnostics: Diagnostics,
    private val onStatus: (String) -> Unit,
    private val onScanDiagnostics: (BleScanSnapshot) -> Unit,
    private val onResult: (SyncResult) -> Unit,
    private val onFinished: (Boolean, String?) -> Unit = { _, _ -> },
    private val onBackgroundEvent: ((String, String) -> Unit)? = null,
    private val onPhase: (SyncPhase, SyncFailure) -> Unit = { _, _ -> },
) {
    private val appContext = context.applicationContext
    private val bluetoothManager = appContext.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter
    private val main = Handler(Looper.getMainLooper())
    private val knownScaleStore = KnownScaleStore(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var scanCallback: ScanCallback? = null
    private val scanDevices = linkedMapOf<String, BleScanDeviceReport>()
    private val scanMetrics = BleScanMetrics()
    private var scanEnvironment = ""
    private var scanLastResult = "Skanowanie jeszcze nie zostało uruchomione."
    private var scanError: String? = null
    private var scanMode = BleScanMode.UNFILTERED
    private var fallbackUsed = false
    private var scanStartedElapsedMillis = 0L
    private var gatt: BluetoothGatt? = null
    private var nextGattSession = 0L
    private var activeGattSession: Long? = null
    private var gattRetryCount = 0
    private var characteristic: BluetoothGattCharacteristic? = null
    private var state: State = State.IDLE
        set(value) {
            field = value
            publishPhase(value)
        }
    private var lastFailure = SyncFailure.NONE
    private var disposed = false
    private var saveJob: Job? = null
    private var resultDelivered = false
    private var writeAttempts = 0
    private var gattStage = "IDLE"

    private fun publishPhase(value: State) {
        val phase = when (value) {
            State.IDLE -> return
            State.SCANNING -> SyncPhase.SCANNING
            State.CONNECTING, State.SUBSCRIBING -> SyncPhase.CONNECTING
            State.WAIT_PROBE, State.WAIT_AUTH -> SyncPhase.AUTHENTICATING
            State.WAIT_TIME, State.WAIT_CONNECT_REASON, State.WAIT_STORED_STATUS, State.WAIT_STORED_LIST -> SyncPhase.READING
            State.SAVING -> SyncPhase.SAVING
            State.WAIT_SYNC_ACK -> SyncPhase.FINALIZING
            State.COMPLETE -> SyncPhase.DONE
            State.FAILED -> SyncPhase.FAILED
        }
        onPhase(phase, if (phase == SyncPhase.FAILED) lastFailure else SyncFailure.NONE)
    }

    /** Public entry points may be called from worker/service threads; all client state is confined to the main thread. */
    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() === Looper.getMainLooper()) block() else main.post(block)
    }

    /** Reports a failure that happens before any state transition (permissions, adapter state). */
    private fun rejectStart(message: String, reason: SyncFailure) {
        lastFailure = reason
        state = State.FAILED
        onStatus(message)
        reportFinished(false, message)
    }

    private fun backgroundEvent(stage: String, details: String) {
        onBackgroundEvent?.invoke(stage, details)
    }

    private var tx = ByteArray(0)
    private var txOffset = 0
    private var isBondReceiverRegistered = false
    private var waitingForBond = false
    private var finishReported = false
    private var retryScanRunnable: Runnable? = null
    private val frameDecoder = WppFrameDecoder()
    private val storedPayloads = mutableListOf<ByteArray>()
    private val replyTimeout = Runnable {
        diagnostics.add("BLE: timeout; etap=$gattStage")
        backgroundEvent("BG_GATT_TIMEOUT", "stage=$gattStage")
        fail("Upłynął limit czasu Android BLE na etapie: $gattStage.", SyncFailure.TIMEOUT)
    }
    private val saveTimeout = Runnable {
        if (state != State.SAVING) return@Runnable
        diagnostics.add("BLE: watchdog zapisu lokalnego; przerwano po ${SAVE_TIMEOUT_MS / 1000} s.")
        saveJob?.cancel()
        fail("Zapis pomiarów trwał zbyt długo. Dane na wadze pozostają bez zmian.", SyncFailure.SAVE_FAILED)
    }
    private val bondTimeout = Runnable {
        if (!waitingForBond) return@Runnable
        waitingForBond = false
        diagnostics.add("BLE: limit czasu parowania.")
        fail("Upłynął limit czasu parowania. Potwierdź kod na telefonie i uruchom synchronizację ponownie.", SyncFailure.PAIRING_FAILED)
    }
    private val scanTimeout = Runnable {
        stopScanning(
            message = "Nie wykryto wagi. Połóż ją w pobliżu i uruchom skanowanie ponownie.",
            result = "Osiągnięto limit 90 s bez wykrycia rozpoznanego WBS13.",
        )
        lastFailure = SyncFailure.SCALE_NOT_FOUND
        state = State.FAILED
        reportFinished(false, "Nie wykryto wagi w limicie czasu skanowania.")
    }
    private val filteredScanTimeout = Runnable {
        if (BleScanStrategy.shouldFallback(
                scanMode,
                fallbackUsed,
                SystemClock.elapsedRealtime() - scanStartedElapsedMillis,
            ) && state == State.SCANNING
        ) {
            startUnfilteredFallback("po 12 s nie znaleziono WBS13 po UUID")
        }
    }

    private enum class State {
        IDLE, SCANNING, CONNECTING, SUBSCRIBING, WAIT_PROBE, WAIT_AUTH,
        WAIT_TIME, WAIT_CONNECT_REASON, WAIT_STORED_STATUS, WAIT_STORED_LIST,
        SAVING, WAIT_SYNC_ACK, COMPLETE, FAILED,
    }

    private val bondReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != BluetoothDevice.ACTION_BOND_STATE_CHANGED) return
            val device = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
            if (device?.address != gatt?.device?.address) return
            when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)) {
                BluetoothDevice.BOND_BONDED -> if (waitingForBond) {
                    waitingForBond = false
                    main.removeCallbacks(bondTimeout)
                    val session = activeGattSession ?: return
                    diagnostics.add("Bluetooth: parowanie zakończone.")
                    onStatus("Parowanie zakończone. Wznawiam odczyt.")
                    main.postDelayed({ rediscoverAfterBond(session) }, 500)
                }
                BluetoothDevice.BOND_NONE -> if (waitingForBond) {
                    waitingForBond = false
                    main.removeCallbacks(bondTimeout)
                    fail("Nie udało się sparować. Potwierdź kod wyświetlony na wadze w systemowym oknie Androida.", SyncFailure.PAIRING_FAILED)
                }
            }
        }
    }

    fun startScan() = runOnMain { if (!disposed) startScanOnMain() }

    private fun startScanOnMain() {
        if (state !in setOf(State.IDLE, State.COMPLETE, State.FAILED)) {
            onStatus("Synchronizacja już trwa. Poczekaj na jej zakończenie albo zatrzymaj ją przed ponowną próbą.")
            return
        }
        // This build is configured for the confirmed WBS13 target; persist model/service data, never its rotating address.
        knownScaleStore.rememberWbs13()
        gattRetryCount = 0
        finishReported = false
        resultDelivered = false
        lastFailure = SyncFailure.NONE
        startScanInternal()
    }

    /** Starts a one-shot background session with the live device supplied by the system scan result. */
    fun startFromDetectedDevice(device: BluetoothDevice) = runOnMain { if (!disposed) startFromDetectedDeviceOnMain(device) }

    private fun startFromDetectedDeviceOnMain(device: BluetoothDevice) {
        if (state !in setOf(State.IDLE, State.COMPLETE, State.FAILED)) {
            onStatus("Synchronizacja już trwa; pominięto powtórną reklamę w tej sesji.")
            return
        }
        finishReported = false
        resultDelivered = false
        lastFailure = SyncFailure.NONE
        gattRetryCount = 0
        retryScanRunnable?.let(main::removeCallbacks)
        retryScanRunnable = null
        stopScanning(null)
        closeGatt()
        knownScaleStore.rememberWbs13()
        scanDevices.clear()
        scanMetrics.reset()
        scanError = null
        fallbackUsed = false
        scanMode = BleScanMode.WPP_UUID_FILTERED
        scanEnvironment = scanEnvironmentDescription(adapter)
        scanLastResult = "WBS13 wykryto przez skanowanie systemowe; połączono z aktualnego wyniku BLE."
        lastSaveSummary = null
        storedPayloads.clear()
        frameDecoder.reset()
        diagnostics.add("BLE background: rozpoczęto sesję z bieżącego wyniku WBS13; adres rotujący nie został zapisany.")
        // Cheap presence check only: decrypting here would touch the Keystore on the main thread. The key is
        // validated off-main when the scale sends its challenge, and failures are classified there.
        if (!secretStore.hasStoredKl()) return fail("Automatyczna synchronizacja: zapisz KL w ustawieniach.", SyncFailure.KL_MISSING)
        if (!hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) return fail("Brak uprawnienia „Urządzenia w pobliżu” do połączenia z wagą.", SyncFailure.PERMISSION)
        connect(device)
    }

    private fun startScanInternal() {
        retryScanRunnable?.let(main::removeCallbacks)
        retryScanRunnable = null
        stopScanning(null, "Poprzednie skanowanie przerwano przez ponowne uruchomienie.")
        closeGatt()
        val bluetoothAdapter = adapter
        scanDevices.clear()
        scanMetrics.reset()
        scanError = null
        fallbackUsed = false
        scanMode = BleScanStrategy.initialMode(knownScaleStore.isWbs13Configured)
        scanEnvironment = scanEnvironmentDescription(bluetoothAdapter)
        diagnostics.add("BLE: stan skanera: $scanEnvironment")
        scanLastResult = "Przygotowywanie skanowania."
        publishScanSnapshot()

        val scanPermissionGranted = if (Build.VERSION.SDK_INT >= 31) {
            hasPermission(Manifest.permission.BLUETOOTH_SCAN)
        } else {
            runtimePermission(Manifest.permission.ACCESS_FINE_LOCATION) == "granted"
        }
        if (!scanPermissionGranted || !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) {
            val message = if (Build.VERSION.SDK_INT >= 31) {
                "Nadaj aplikacji uprawnienie „Urządzenia w pobliżu”, aby skanować i łączyć się z wagą."
            } else {
                "Nadaj aplikacji uprawnienie lokalizacji, wymagane przez Androida do skanowania BLE."
            }
            scanLastResult = "Skanowania nie uruchomiono: brak wymaganego uprawnienia."
            publishScanSnapshot()
            diagnostics.add("BLE: $scanLastResult")
            rejectStart(message, SyncFailure.PERMISSION)
            return
        }
        if (bluetoothAdapter == null) {
            scanLastResult = "Skanowania nie uruchomiono: brak adaptera Bluetooth."
            publishScanSnapshot()
            diagnostics.add("BLE: ten telefon nie udostępnia adaptera Bluetooth.")
            rejectStart("Ten telefon nie udostępnia Bluetooth LE.", SyncFailure.BLUETOOTH_OFF)
            return
        }
        if (!bluetoothAdapter.isEnabled) {
            scanLastResult = "Skanowania nie uruchomiono: Bluetooth jest wyłączony."
            publishScanSnapshot()
            diagnostics.add("BLE: Bluetooth jest wyłączony.")
            rejectStart("Włącz Bluetooth w ustawieniach telefonu i uruchom skanowanie ponownie.", SyncFailure.BLUETOOTH_OFF)
            return
        }
        val scanner = bluetoothAdapter.bluetoothLeScanner
        if (scanner == null) {
            scanLastResult = "Skanowania nie uruchomiono: skaner BLE jest niedostępny."
            publishScanSnapshot()
            diagnostics.add("BLE: skaner Bluetooth LE jest niedostępny.")
            rejectStart("Skanowanie Bluetooth LE jest niedostępne. Sprawdź ustawienia Bluetooth telefonu.", SyncFailure.BLUETOOTH_OFF)
            return
        }
        state = State.SCANNING
        scanMetrics.begin(System.currentTimeMillis(), SystemClock.elapsedRealtime())
        scanStartedElapsedMillis = SystemClock.elapsedRealtime()
        scanLastResult = "Przygotowano skanowanie ${scanMode.label()}; okno 90 s."
        publishScanSnapshot()
        onStatus("Szukam wagi Withings Body Smart…")
        lastSaveSummary = null
        storedPayloads.clear()
        frameDecoder.reset()
        diagnostics.add(
            "BLE: rozpoczęto skanowanie; tryb=${scanMode.label()}; start=${formatScanTime(scanMetrics.snapshot().scanStartedAtMillis)}; " +
                "limit=${BleScanMetrics.SCAN_WINDOW_MS} ms; środowisko=$scanEnvironment; " +
                "zapisana_konfiguracja_WBS13=${knownScaleStore.isWbs13Configured}",
        )
        main.postDelayed(scanTimeout, BleScanMetrics.SCAN_WINDOW_MS)
        startScanner(scanner, scanMode)
    }

    private fun startScanner(scanner: android.bluetooth.le.BluetoothLeScanner, mode: BleScanMode) {
        if (state != State.SCANNING) return
        scanMode = mode
        scanLastResult = when (mode) {
            BleScanMode.WPP_UUID_FILTERED -> "Skanowanie WPP po zamaskowanym UUID usługi; limit 90 s."
            BleScanMode.UNFILTERED -> "Skanowanie zapasowe bez filtra UUID ani nazwy; limit 90 s."
        }
        publishScanSnapshot()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                main.post {
                    if (scanCallback !== this || state != State.SCANNING) return@post
                    scanMetrics.recordSingleResultCallback()
                    handleScanResult(result)
                }
            }
            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                main.post {
                    if (scanCallback !== this || state != State.SCANNING) return@post
                    scanMetrics.recordBatchResultsCallback(results.size)
                    publishScanSnapshot()
                    results.forEach(::handleScanResult)
                }
            }
            override fun onScanFailed(errorCode: Int) {
                main.post {
                    if (scanCallback !== this || state != State.SCANNING) return@post
                    scanMetrics.recordScanFailedCallback()
                    val reason = scanErrorDescription(errorCode)
                    if (mode == BleScanMode.WPP_UUID_FILTERED && !fallbackUsed) {
                        diagnostics.add("BLE: filtrowane skanowanie zakończone błędem $reason; uruchamiam skanowanie zapasowe.")
                        startUnfilteredFallback("błąd filtrowanego skanowania $reason")
                    } else {
                        scanError = reason
                        stopScanning(
                            message = "Nie można rozpocząć skanowania Bluetooth. Sprawdź, czy Bluetooth jest włączony.",
                            result = "Skanowanie zakończone błędem Android BLE: $scanError",
                        )
                        fail("Nie można rozpocząć skanowania Bluetooth. Sprawdź, czy Bluetooth jest włączony.", SyncFailure.BLUETOOTH_OFF)
                    }
                }
            }
        }
        scanCallback = callback
        try {
            scanner.startScan(
                if (mode == BleScanMode.WPP_UUID_FILTERED) listOf(wppScanFilter()) else null,
                ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                    .setReportDelay(0)
                    .build(),
                callback,
            )
            if (mode == BleScanMode.WPP_UUID_FILTERED) {
                main.removeCallbacks(filteredScanTimeout)
                main.postDelayed(filteredScanTimeout, BleScanStrategy.FILTERED_SCAN_WINDOW_MS)
            }
            diagnostics.add("BLE: rozpoczęto skanowanie ${mode.label()}.")
        } catch (_: SecurityException) {
            scanError = "SecurityException"
            stopScanning(
                message = "Brak uprawnienia do skanowania Bluetooth.",
                result = "Android odrzucił startScan: SecurityException.",
            )
            fail("Brak uprawnienia do skanowania Bluetooth.", SyncFailure.PERMISSION)
        } catch (_: IllegalArgumentException) {
            if (mode == BleScanMode.WPP_UUID_FILTERED && !fallbackUsed) {
                diagnostics.add("BLE: Android odrzucił filtr UUID; uruchamiam skanowanie zapasowe.")
                startUnfilteredFallback("filtr UUID nieobsługiwany przez skaner")
            } else {
                scanError = "IllegalArgumentException"
                stopScanning(null, "Android odrzucił konfigurację skanera BLE.")
                fail("Android odrzucił konfigurację skanera Bluetooth.")
            }
        } catch (e: IllegalStateException) {
            if (mode == BleScanMode.WPP_UUID_FILTERED && !fallbackUsed) {
                diagnostics.add("BLE: Android nie uruchomił filtrowanego skanowania; uruchamiam skanowanie zapasowe.")
                startUnfilteredFallback("Android nie uruchomił filtrowanego skanowania")
            } else {
                scanError = "IllegalStateException"
                stopScanning(null, "Android nie uruchomił skanowania BLE: IllegalStateException.")
                fail("Bluetooth jest chwilowo zajęty. Spróbuj ponownie za chwilę.")
            }
        }
    }

    private fun startUnfilteredFallback(reason: String) {
        if (state != State.SCANNING || fallbackUsed) return
        fallbackUsed = true
        main.removeCallbacks(filteredScanTimeout)
        stopActiveScanCallback()
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null) {
            scanError = "BluetoothLeScanner niedostępny po filtrze"
            stopScanning("Skanowanie Bluetooth LE jest niedostępne.", "Skanowanie zapasowe nie mogło wystartować.")
            return
        }
        diagnostics.add("BLE: skan filtrowany nie wykrył WBS13; tryb zapasowy bez filtra ($reason).")
        onStatus("Nie znaleziono wagi po UUID. Szukam dalej bez filtra…")
        startScanner(scanner, BleScanMode.UNFILTERED)
    }

    private fun wppScanFilter(): ScanFilter = ScanFilter.Builder()
        .setServiceUuid(
            ParcelUuid(UUID.fromString(WppServiceUuidFilter.SERVICE_UUID)),
            ParcelUuid(UUID.fromString(WppServiceUuidFilter.SERVICE_UUID_MASK)),
        )
        .build()

    private fun stopActiveScanCallback() {
        val callback = scanCallback
        scanCallback = null
        if (callback != null) {
            try { adapter?.bluetoothLeScanner?.stopScan(callback) } catch (_: SecurityException) { }
        }
    }

    fun stop() = runOnMain { stopOnMain() }

    private fun stopOnMain() {
        main.removeCallbacks(saveTimeout)
        saveJob?.cancel()
        saveJob = null
        val wasActive = state !in setOf(State.IDLE, State.COMPLETE, State.FAILED)
        val wasScanning = state == State.SCANNING
        retryScanRunnable?.let(main::removeCallbacks)
        retryScanRunnable = null
        stopScanning(null, if (wasScanning) "Skanowanie zatrzymano ręcznie." else null)
        closeGatt()
        state = State.IDLE
        if (wasActive) reportFinished(false, "Synchronizację zatrzymano.")
    }

    /** Serialized with every other entry point on the main thread; later calls become no-ops. */
    fun dispose(onDisposed: () -> Unit = {}) = runOnMain {
        try {
            if (disposed) return@runOnMain
            stopOnMain()
            disposed = true
            scope.cancel()
        } finally {
            // Always acknowledged, also for repeated calls, and only after GATT cleanup has run on the main thread.
            onDisposed()
        }
    }

    /**
     * [dispose] that suspends until the main-thread cleanup (scan stop, GATT disconnect and close) has completed.
     * Returns false when it was not acknowledged within [timeoutMillis] (for example a blocked main thread), so the
     * caller can decide to continue instead of holding a lease forever. Safe to call from any thread.
     */
    suspend fun disposeAndAwait(timeoutMillis: Long): Boolean {
        val done = CompletableDeferred<Unit>()
        dispose {
            reportBackgroundGattClosedIfNeeded()
            done.complete(Unit)
        }
        return withTimeoutOrNull(timeoutMillis) { done.await(); true } ?: false
    }

    private fun handleScanResult(result: ScanResult) {
        if (state != State.SCANNING) return
        val device = result.device
        val record = result.scanRecord
        val serviceUuids = record?.serviceUuids.orEmpty().map { it.uuid.toString().lowercase(Locale.ROOT) }
        val serviceData = record?.serviceData.orEmpty().mapKeys { it.key.uuid.toString().lowercase(Locale.ROOT) }
        val manufacturerIds = record?.manufacturerSpecificData.orEmptyIds()
        val identity = WppAdvertisementMatcher.classify(serviceUuids, serviceData)
        val address = try { device.address } catch (_: SecurityException) { "adres-niedostępny-${result.timestampNanos}" }
        scanMetrics.recordDevice(address, identity.kind)
        if (identity.kind == AdvertisementKind.OTHER) {
            publishScanSnapshot()
            return
        }
        val name = (record?.deviceName?.takeIf(String::isNotBlank) ?: try { device.name } catch (_: SecurityException) { null })
            ?.let(::safeAdvertisementText)
        val observation = BleScanDeviceReport(
            name = name,
            address = address,
            addressType = deviceAddressType(device),
            rssi = result.rssi,
            serviceUuids = serviceUuids,
            manufacturerIds = manufacturerIds,
            serviceDataUuids = serviceData.keys.sorted(),
            detectedAt = SCAN_TIME_FORMAT.format(Instant.now()),
            kind = identity.kind,
        )
        val previous = scanDevices[address]
        val merged = if (previous == null) observation else previous.copy(
            name = observation.name ?: previous.name,
            addressType = observation.addressType.takeUnless { it.startsWith("niedostępny") } ?: previous.addressType,
            rssi = observation.rssi,
            serviceUuids = (previous.serviceUuids + observation.serviceUuids).distinct().sorted(),
            manufacturerIds = (previous.manufacturerIds + observation.manufacturerIds).distinct().sorted(),
            serviceDataUuids = (previous.serviceDataUuids + observation.serviceDataUuids).distinct().sorted(),
            kind = strongerKind(previous.kind, observation.kind),
        )
        scanDevices[address] = merged
        if (previous == null || previous.name != merged.name || previous.serviceUuids != merged.serviceUuids ||
            previous.manufacturerIds != merged.manufacturerIds || previous.serviceDataUuids != merged.serviceDataUuids || previous.kind != merged.kind
        ) {
            diagnostics.add(merged.toDiagnosticLine())
        }
        publishScanSnapshot()

        if (!identity.hasSupportedWbs13GattService) return
        knownScaleStore.rememberWbs13()
        stopScanning(null, "WBS13/WPP wykryto; rozpoczęto połączenie GATT z bieżącej reklamy.")
        diagnostics.add("BLE: rozpoznano WBS13 na podstawie UUID usługi WPP; nawiązuję GATT.")
        onStatus("Wykryto wagę. Nawiązuję połączenie…")
        connect(device)
    }

    private fun connect(device: BluetoothDevice) {
        if (!hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) {
            rejectStart("Zezwól aplikacji na łączenie z urządzeniami Bluetooth.", SyncFailure.PERMISSION)
            return
        }
        state = State.CONNECTING
        gattStage = "GATT_CONNECT_START"
        registerBondReceiver()
        val session = ++nextGattSession
        activeGattSession = session
        backgroundEvent("BG_GATT_CONNECT_STARTED", "session=$session; transport=LE")
        try {
            gatt = if (Build.VERSION.SDK_INT >= 23) {
                device.connectGatt(appContext, false, createGattCallback(session), BluetoothDevice.TRANSPORT_LE)
            } else {
                @Suppress("DEPRECATION")
                device.connectGatt(appContext, false, createGattCallback(session))
            }
            if (gatt == null) return fail("Android nie uruchomił połączenia GATT.", SyncFailure.DISCONNECTED)
            armTimeout()
            diagnostics.add("BLE: rozpoczęto połączenie GATT.")
        } catch (_: SecurityException) {
            fail("Android nie zezwolił na połączenie Bluetooth.", SyncFailure.PERMISSION)
        }
    }

    private fun createGattCallback(session: Long) = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                val statusName = GattRecoveryPolicy.connectionStatusName(status)
                main.post {
                    if (!isCurrentGatt(g, session)) {
                        closeDetachedGatt(g)
                        return@post
                    }
                    diagnostics.add("BLE: callback połączenia GATT nieudany; status=$status ($statusName); newState=$newState; etap=$gattStage.")
                    backgroundEvent("BG_GATT_CONNECTION_FAILED", "status=$status; classification=$statusName; newState=$newState; stage=$gattStage")
                    GattRecoveryPolicy.handleConnectionFailure(
                        status = status,
                        retriesUsed = gattRetryCount,
                        closeExistingGatt = { closeGatt(g, session) },
                        rescan = {
                            gattRetryCount++
                            state = State.IDLE
                            diagnostics.add("BLE: przejściowy błąd GATT $status ($statusName); zamknięto sesję i ponawiam skanowanie jeden raz.")
                            onStatus("Połączenie Bluetooth przerwano. Ponownie wykrywam wagę przed próbą połączenia…")
                            val retry = Runnable {
                                retryScanRunnable = null
                                if (state == State.IDLE) startScanInternal()
                            }
                            retryScanRunnable = retry
                            main.postDelayed(retry, GATT_RETRY_DELAY_MS)
                        },
                        fail = {
                            fail(if (GattRecoveryPolicy.isTransient(status)) {
                                "Połączenie Bluetooth nie powiodło się po ograniczonym ponowieniu ($status: $statusName). Uruchom synchronizację ponownie."
                            } else {
                                "Nie udało się połączyć z wagą (GATT $status)."
                            }, if (GattRecoveryPolicy.isTransient(status)) SyncFailure.TIMEOUT else SyncFailure.DISCONNECTED)
                        },
                    )
                }
                return
            }
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                main.post {
                    if (!isCurrentGatt(g, session) || state != State.CONNECTING) return@post
                    cancelTimeout()
                    gattStage = "GATT_CONNECTED"
                    backgroundEvent("BG_GATT_CONNECTED", "session=$session; status=GATT_SUCCESS")
                    onStatus("Połączono. Przygotowuję kanał odczytu…")
                    val requested = try {
                        if (Build.VERSION.SDK_INT >= 21) {
                            gattStage = "MTU_REQUEST"
                            g.requestMtu(185)
                        } else false
                    } catch (_: SecurityException) { false }
                    if (requested) armTimeout() else discoverServices(g, session)
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                main.post {
                    if (!isCurrentGatt(g, session)) return@post
                    diagnostics.add("BLE: callback rozłączenia GATT; status=$status (${GattRecoveryPolicy.connectionStatusName(status)}); etap=$gattStage.")
                    backgroundEvent("BG_GATT_DISCONNECTED", "status=$status; stage=$gattStage")
                    if (state == State.SAVING) {
                        // The local save keeps running; it reports the result when it finishes.
                        diagnostics.add("BLE: rozłączono podczas zapisu lokalnego; zapis jest kontynuowany.")
                        closeGatt()
                    } else if (state !in setOf(State.COMPLETE, State.FAILED, State.IDLE)) {
                        fail("Połączenie z wagą zostało przerwane.", SyncFailure.DISCONNECTED)
                    }
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            main.post {
                if (!isCurrentGatt(g, session)) return@post
                diagnostics.add("BLE: callback MTU; status=$status; MTU=$mtu.")
                discoverServices(g, session)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            main.post {
                if (!isCurrentGatt(g, session)) return@post
                diagnostics.add("BLE: callback odkrywania usług; status=$status (${GattRecoveryPolicy.connectionStatusName(status)}).")
                if (status != BluetoothGatt.GATT_SUCCESS) return@post fail("Nie udało się odczytać usług wagi (GATT $status).", SyncFailure.DISCONNECTED)
                val targetService = g.services.firstOrNull { Wpp.isScaleServiceUuid(it.uuid.toString()) }
                val target = targetService?.characteristics?.firstOrNull {
                    it.uuid.toString().startsWith("00000024-5749-5448-0010-", ignoreCase = true)
                }
                if (target == null) return@post fail("Waga nie udostępniła kanału WPP.", SyncFailure.PROTOCOL)
                characteristic = target
                enableNotifications(g, target, session)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            main.post {
                if (!isCurrentGatt(g, session)) return@post
                gattStage = "CCCD_WRITE_CALLBACK"
                diagnostics.add("BLE: CCCD write callback; status=$status (${GattRecoveryPolicy.descriptorStatusName(status)}).")
                backgroundEvent("BG_GATT_CCCD_CALLBACK", "status=$status; classification=${GattRecoveryPolicy.descriptorStatusName(status)}")
                if (status == BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION || status == BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION) {
                    requestBond(g, session)
                } else if (status != BluetoothGatt.GATT_SUCCESS) {
                    fail("Waga odrzuciła zapis CCCD (GATT $status: ${GattRecoveryPolicy.descriptorStatusName(status)}).")
                } else {
                    gattStage = "WPP_PROBE"
                    diagnostics.add("BLE: CCCD zapisany; powiadomienia zdalne aktywne.")
                    state = State.WAIT_PROBE
                    onStatus("Połączono z wagą. Sprawdzam dostępne pomiary…")
                    send(Wpp.probeFrame())
                }
            }
        }

        @Deprecated("Legacy callback for Android versions below 13")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val value = c.value?.copyOf() ?: return
            main.post {
                if (!isCurrentGatt(g, session)) return@post
                handleNotification(value)
            }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val safeValue = value.copyOf()
            main.post {
                if (!isCurrentGatt(g, session)) return@post
                handleNotification(safeValue)
            }
        }
    }

    private fun isCurrentGatt(g: BluetoothGatt, session: Long): Boolean =
        gatt === g && activeGattSession == session

    private fun discoverServices(g: BluetoothGatt, session: Long) {
        if (!isCurrentGatt(g, session)) return
        gattStage = "SERVICE_DISCOVERY_START"
        try {
            if (!g.discoverServices()) {
                diagnostics.add("BLE: Android odrzucił rozpoczęcie discoverServices().")
                fail("Android nie rozpoczął wyszukiwania usług wagi.")
            } else {
                diagnostics.add("BLE: rozpoczęto discoverServices().")
                gattStage = "SERVICE_DISCOVERY_CALLBACK"
                armTimeout()
            }
        } catch (_: SecurityException) {
            fail("Brak uprawnienia do odczytu usług Bluetooth.")
        }
    }

    private fun enableNotifications(g: BluetoothGatt, c: BluetoothGattCharacteristic, session: Long) {
        if (!isCurrentGatt(g, session)) return
        val notify = c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0
        if (!notify) {
            diagnostics.add("BLE: wybrana charakterystyka WPP nie ma PROPERTY_NOTIFY.")
            return fail("Kanał WPP wagi nie obsługuje powiadomień.")
        }
        try {
            gattStage = "LOCAL_NOTIFICATION_REGISTRATION"
            val localNotificationsEnabled = g.setCharacteristicNotification(c, true)
            diagnostics.add("BLE: setCharacteristicNotification(enabled=true)=${if (localNotificationsEnabled) "true" else "false"}.")
            backgroundEvent("BG_GATT_LOCAL_NOTIFICATIONS", "accepted=$localNotificationsEnabled")
            if (!localNotificationsEnabled) return fail("Android nie włączył lokalnych powiadomień Bluetooth.")
            val descriptor = c.getDescriptor(CCCD_UUID)
            if (descriptor == null) {
                diagnostics.add("BLE: brak CCCD (0x2902) na kanale WPP.")
                return fail("Waga nie udostępniła deskryptora CCCD (0x2902).")
            }
            state = State.SUBSCRIBING
            gattStage = "CCCD_WRITE_START"
            if (Build.VERSION.SDK_INT >= 33) {
                val platformStatus = g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                val accepted = platformStatus == BluetoothStatusCodes.SUCCESS
                diagnostics.add("BLE: CCCD write start API 33+; Android status=$platformStatus; accepted=$accepted.")
                backgroundEvent("BG_GATT_CCCD_START", "api=33+; platformStatus=$platformStatus; accepted=$accepted")
                if (!accepted) return fail("Android odrzucił rozpoczęcie zapisu CCCD (kod $platformStatus).")
                gattStage = "CCCD_WRITE_CALLBACK"
                armTimeout()
            } else {
                @Suppress("DEPRECATION")
                descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                val accepted = g.writeDescriptor(descriptor)
                diagnostics.add("BLE: CCCD write start legacy; accepted=$accepted.")
                backgroundEvent("BG_GATT_CCCD_START", "api=legacy; accepted=$accepted")
                if (!accepted) return fail("Android odrzucił rozpoczęcie zapisu CCCD.")
                gattStage = "CCCD_WRITE_CALLBACK"
                armTimeout()
            }
        } catch (_: SecurityException) {
            fail("Brak uprawnienia do konfiguracji kanału Bluetooth.")
        }
    }

    private fun retryNotificationSetup(session: Long) {
        if (activeGattSession != session) return
        val current = gatt ?: return
        val c = characteristic ?: return fail("Nie można wznowić kanału Bluetooth.")
        enableNotifications(current, c, session)
    }

    private fun requestBond(current: BluetoothGatt, session: Long) {
        if (!isCurrentGatt(current, session)) return
        val device = current.device
        if (device == null) return fail("Nie można rozpocząć parowania z wagą.")
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return fail("Brak uprawnienia do parowania Bluetooth.")
        // The permission can be revoked between the check above and this read.
        val bondState = try {
            device.bondState
        } catch (_: SecurityException) {
            return fail("Brak uprawnienia do parowania Bluetooth.", SyncFailure.PERMISSION)
        }
        if (bondState == BluetoothDevice.BOND_BONDED) return fail("Waga odrzuciła zabezpieczony kanał Bluetooth.", SyncFailure.PAIRING_FAILED)
        if (waitingForBond) return
        waitingForBond = true
        cancelTimeout()
        main.removeCallbacks(bondTimeout)
        main.postDelayed(bondTimeout, BOND_TIMEOUT_MS)
        onPhase(SyncPhase.PAIRING, SyncFailure.NONE)
        onStatus("Potwierdź kod parowania wyświetlony na wadze w systemowym oknie Androida.")
        diagnostics.add("BLE: urządzenie wymaga parowania; przekazano je systemowemu oknu Androida.")
        try {
            if (device.bondState == BluetoothDevice.BOND_BONDING) {
                diagnostics.add("BLE: parowanie już trwa; czekam na wynik.")
                return
            }
            if (!device.createBond()) fail("Nie można rozpocząć parowania z wagą.", SyncFailure.PAIRING_FAILED)
        } catch (_: SecurityException) {
            fail("Android nie zezwolił na parowanie z wagą.", SyncFailure.PERMISSION)
        }
    }

    /** After bonding the attribute table can change; rediscover services before re-enabling notifications. */
    private fun rediscoverAfterBond(session: Long) {
        if (activeGattSession != session) return
        val current = gatt ?: return
        val previous = characteristic
        gattStage = "SERVICE_REDISCOVERY"
        try {
            characteristic = null
            if (current.discoverServices()) {
                diagnostics.add("BLE: ponowne odkrywanie usług po sparowaniu.")
                armTimeout()
            } else {
                characteristic = previous
                retryNotificationSetup(session)
            }
        } catch (_: SecurityException) {
            fail("Brak uprawnienia do odczytu usług Bluetooth.", SyncFailure.PERMISSION)
        }
    }

    private fun registerBondReceiver() {
        if (isBondReceiverRegistered) return
        val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        ContextCompat.registerReceiver(appContext, bondReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        isBondReceiverRegistered = true
    }

    private fun unregisterBondReceiver() {
        if (!isBondReceiverRegistered) return
        runCatching { appContext.unregisterReceiver(bondReceiver) }
        isBondReceiverRegistered = false
    }

    private fun handleNotification(bytes: ByteArray) {
        try {
            frameDecoder.feed(bytes).forEach(::handleFrame)
        } catch (_: IllegalArgumentException) {
            fail("Otrzymano nieprawidłową odpowiedź z wagi.", SyncFailure.PROTOCOL)
        }
    }

    private fun handleFrame(frame: WppFrame) {
        cancelTimeout()
        val command = Wpp.baseCommand(frame.command)
        val objects = runCatching { Wpp.parseTlvs(frame.payload) }.getOrElse {
            return fail("Otrzymano uszkodzony pakiet z wagi.", SyncFailure.PROTOCOL)
        }
        if (command == Wpp.CMD_ERROR) return handleProtocolError(objects)
        when (state) {
            State.WAIT_PROBE -> {
                if (command != Wpp.CMD_PROBE_CHALLENGE) return fail("Waga nie rozpoczęła uwierzytelniania WPP.", SyncFailure.PROTOCOL)
                val challengeTlv = objects.firstOrNull { it.type == Wpp.T_PROBE_CHALLENGE }
                    ?: return fail("Odpowiedź wagi nie zawierała challenge.", SyncFailure.PROTOCOL)
                val parsed = parseChallenge(challengeTlv.value) ?: return fail("Nie można odczytać challenge wagi.", SyncFailure.PROTOCOL)
                state = State.WAIT_AUTH
                onStatus("Uwierzytelniam połączenie…")
                val authSession = activeGattSession
                armTimeout()
                scope.launch {
                    val kl = readKlOffMain() ?: return@launch
                    // The link may have gone away while the Keystore was working.
                    if (activeGattSession != authSession || state != State.WAIT_AUTH) {
                        kl.fill('\u0000')
                        return@launch
                    }
                    val response = try { Wpp.answerChallenge(parsed.first, parsed.second, kl) } finally { kl.fill('\u0000') }
                    diagnostics.add("BLE: wysłano odpowiedź challenge; klucz nie trafia do dziennika.")
                    send(response)
                    armTimeout()
                }
                return
            }
            State.WAIT_AUTH -> {
                if (command != Wpp.CMD_PROBE) return fail("Waga nie potwierdziła uwierzytelnienia.", SyncFailure.AUTH_REJECTED)
                state = State.WAIT_TIME
                diagnostics.add("BLE: uwierzytelnienie zakończone powodzeniem.")
                backgroundEvent("BG_WPP_AUTH_SUCCESS", "status=authenticated")
                onStatus("Uwierzytelniono. Odczytuję zapisane pomiary…")
                send(Wpp.timeSetFrame(System.currentTimeMillis() / 1000L))
            }
            State.WAIT_TIME -> {
                state = State.WAIT_CONNECT_REASON
                send(Wpp.connectReasonFrame())
            }
            State.WAIT_CONNECT_REASON -> {
                val reason = objects.firstOrNull { it.type == Wpp.T_CONNECT_REASON }?.value
                val label = reason?.takeIf { it.size >= 2 }?.let { Wpp.readU16(it, 0) }
                diagnostics.add("BLE: typ połączenia wagi: ${when (label) { 1 -> "przycisk"; 2 -> "ważenie"; else -> "niepodany" }}.")
                state = State.WAIT_STORED_STATUS
                send(Wpp.storedActionFrame(0))
            }
            State.WAIT_STORED_STATUS -> {
                val status = objects.firstOrNull { it.type == Wpp.T_STORED_STATUS }?.value
                val count = status?.takeIf { it.size >= 7 }?.let { Wpp.readU16(it, 0).toShort().toInt() }
                if (count != null) diagnostics.add("BLE: waga zgłasza $count zapisanych pomiarów.")
                storedPayloads.clear()
                state = State.WAIT_STORED_LIST
                send(Wpp.storedActionFrame(1))
            }
            State.WAIT_STORED_LIST -> {
                storedPayloads += frame.payload.copyOf()
                if (objects.any { it.type == Wpp.T_NULL }) {
                    val parsed = runCatching { WppMeasurementParser.parsePayloads(storedPayloads) }
                        .getOrElse { return fail("Nie można bezpiecznie odczytać listy pomiarów.") }
                    if (!parsed.endedWithNull) return fail("Lista pomiarów nie została poprawnie zakończona.")
                    backgroundEvent("BG_MEASUREMENTS_READ", "records=${parsed.records.size}; terminator=valid")
                    state = State.SAVING
                    onStatus("Znaleziono ${parsed.records.size} zapisanych pomiarów. Zapisuję lokalnie…")
                    startLocalSave(parsed.records)
                }
            }
            State.WAIT_SYNC_ACK -> {
                // WPP replies are matched by the active request state; the reply frame command is not stable.
                state = State.COMPLETE
                diagnostics.add("BLE: waga potwierdziła koniec sesji odczytu.")
                onStatus("Odczyt zakończony. Możesz sprawdzić historię i status eksportu.")
                deliverSavedResult()
                closeGatt()
                reportFinished(true, null)
            }
            else -> Unit
        }
        if (state !in setOf(State.SAVING, State.COMPLETE, State.FAILED, State.IDLE)) armTimeout()
    }

    private var lastSaveSummary: SaveSummary? = null

    /**
     * Saves the measurements read from the scale. The result is delivered exactly once as soon as the local save has
     * succeeded, independent of whether the scale later acknowledges the session.
     */
    private fun startLocalSave(records: List<pl.local.withingsbridge.ble.WppMeasurement>) {
        val saveSession = activeGattSession
        main.removeCallbacks(saveTimeout)
        main.postDelayed(saveTimeout, SAVE_TIMEOUT_MS)
        saveJob?.cancel()
        saveJob = scope.launch {
            try {
                val saved = repository.save(records)
                main.removeCallbacks(saveTimeout)
                lastSaveSummary = saved
                backgroundEvent(
                    "BG_ROOM_SAVE_COMPLETE",
                    "received=${saved.received}; inserted=${saved.inserted}; duplicates=${saved.duplicates}",
                )
                backgroundEvent(
                    "BG_PROFILE_MATCHED",
                    "matched=${saved.recordsMatchedToProfile}; unmappedSourceIds=${saved.recordsWithUnmappedSourceId}; " +
                        "guest=${saved.guestRecords}; missingUserId=${saved.recordsWithoutUserId}",
                )
                diagnostics.add("BLE: zapis lokalny — nowe: ${saved.inserted}, duplikaty: ${saved.duplicates}.")
                diagnostics.add(
                    "WPP profile IDs: rekordy_z_waznym_ID=${saved.recordsWithAnyValidUserId}; " +
                        "rozne_ID_z_wagi=${saved.distinctScaleUserIds}; rekordy_z_jednym_ID=${saved.recordsWithSourceUserId}; " +
                        "dopasowane_do_profilu=${saved.recordsMatchedToProfile}; goscie=${saved.guestRecords}; " +
                        "brak_ID=${saved.recordsWithoutUserId}; niejednoznaczne=${saved.ambiguousUserRecords}; " +
                        "bez_mapowania=${saved.recordsWithUnmappedSourceId}; " +
                        "duplikaty_bez_zmiany_przypisania=${saved.existingRecordsKeptAssignment}.",
                )
                deliverSavedResult()
                if (state != State.SAVING) return@launch
                if (saveSession != null && activeGattSession == saveSession) {
                    state = State.WAIT_SYNC_ACK
                    // Required read-session acknowledgement. The destructive action is never sent.
                    send(Wpp.syncOkFrame())
                } else {
                    // The link dropped while saving; the data is safe locally, so the sync counts as successful.
                    state = State.COMPLETE
                    onStatus("Odczyt zakończony. Możesz sprawdzić historię i status eksportu.")
                    reportFinished(true, null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                main.removeCallbacks(saveTimeout)
                if (state == State.SAVING) {
                    fail("Nie udało się zapisać pomiarów lokalnie. Dane na wadze pozostają bez zmian.", SyncFailure.SAVE_FAILED)
                }
            }
        }
    }

    private fun deliverSavedResult() {
        if (resultDelivered) return
        val summary = repositorySummaryFromDiagnostics() ?: return
        resultDelivered = true
        onResult(summary)
    }

    /** Reads the KL on a background dispatcher (Android Keystore decryption must not run on the UI thread). */
    private suspend fun readKlOffMain(): CharArray? {
        return try {
            withContext(Dispatchers.Default) { secretStore.read() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: KlStoreFailure) {
            diagnostics.add("KL: etap=${e.stage.name}; wyjątek=${e.exceptionType ?: e.javaClass.simpleName}")
            val reason = when (e.stage) {
                KlStoreStage.NOT_SAVED -> SyncFailure.KL_MISSING
                else -> SyncFailure.KL_UNREADABLE
            }
            fail("Nie można odczytać KL: ${when (e.stage) {
                KlStoreStage.NOT_SAVED -> "klucz nie został zapisany."
                KlStoreStage.KEYSTORE_KEY_MISSING -> "brakuje klucza Android Keystore."
                KlStoreStage.KEYSTORE_KEY_UNAVAILABLE -> "klucz Android Keystore jest niedostępny lub unieważniony."
                KlStoreStage.INVALID_FORMAT -> "zapisany klucz ma nieprawidłowy format."
                else -> "odszyfrowanie nie powiodło się (${e.exceptionType ?: e.javaClass.simpleName})."
            }} Wprowadź KL ponownie tylko wtedy, gdy jest brakujący lub uszkodzony.", reason)
            null
        } catch (e: Exception) {
            diagnostics.add("KL: etap=READ_FAILED; wyjątek=${e.javaClass.simpleName}")
            fail("Odczyt KL nie powiódł się (${e.javaClass.simpleName}).", SyncFailure.KL_UNREADABLE)
            null
        }
    }
    private var backgroundGattCloseLogged = false

    fun reportBackgroundGattClosedIfNeeded() = runOnMain {
        if (!backgroundGattCloseLogged) {
            backgroundGattCloseLogged = true
            backgroundEvent("BG_GATT_CLOSED", "status=no_open_gatt")
        }
    }

    private fun repositorySummaryFromDiagnostics(): SyncResult? = lastSaveSummary?.let {
        SyncResult(it.inserted, it.duplicates, it.received)
    }

    private fun handleProtocolError(objects: List<Tlv>) {
        val error = objects.firstOrNull { it.type == Wpp.T_COMMAND_ERROR }?.value
        val code = error?.takeIf { it.size >= 6 }?.let { (Wpp.readU32(it, 2).toInt()) }
        val failure = when (code) {
            -6 -> SyncFailure.KL_MISMATCH
            -5 -> SyncFailure.AUTH_REJECTED
            else -> SyncFailure.PROTOCOL
        }
        val reason = when (code) {
            -6 -> "Klucz KL nie pasuje do wagi. Sprawdź go w ustawieniach."
            -5 -> "Waga odrzuciła uwierzytelnienie. Sprawdź konfigurację klucza i parowanie Bluetooth."
            else -> "Waga odrzuciła żądanie odczytu. Spróbuj ponownie po kolejnym ważeniu."
        }
        diagnostics.add("BLE: waga odrzuciła żądanie protokołu (kod ${code ?: "nieznany"}).")
        fail(reason, failure)
    }

    private fun parseChallenge(value: ByteArray): Pair<String, ByteArray>? = runCatching {
        require(value.isNotEmpty())
        var index = 0
        val macLength = value[index++].toInt() and 0xff
        require(macLength > 0 && index + macLength < value.size)
        val mac = String(value.copyOfRange(index, index + macLength), StandardCharsets.US_ASCII).lowercase()
        index += macLength
        val challengeLength = value[index++].toInt() and 0xff
        require(challengeLength > 0 && index + challengeLength <= value.size)
        mac to value.copyOfRange(index, index + challengeLength)
    }.getOrNull()

    private fun send(bytes: ByteArray) {
        val c = characteristic ?: return fail("Brak kanału komunikacji z wagą.", SyncFailure.DISCONNECTED)
        val current = gatt ?: return fail("Połączenie z wagą jest zamknięte.", SyncFailure.DISCONNECTED)
        tx = bytes
        txOffset = 0
        writeAttempts = 0
        gattStage = "WPP_REPLY_WAIT"
        writeNextFragment(current, c)
        armTimeout()
    }

    private fun writeNextFragment(current: BluetoothGatt, c: BluetoothGattCharacteristic) {
        if (gatt !== current) return
        if (txOffset >= tx.size) return
        val end = minOf(txOffset + WRITE_FRAGMENT_SIZE, tx.size)
        val fragment = tx.copyOfRange(txOffset, end)
        try {
            val result = if (Build.VERSION.SDK_INT >= 33) {
                current.writeCharacteristic(c, fragment, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
            } else {
                @Suppress("DEPRECATION")
                c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                @Suppress("DEPRECATION")
                c.value = fragment
                @Suppress("DEPRECATION")
                if (current.writeCharacteristic(c)) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE
            }
            if (result != BluetoothGatt.GATT_SUCCESS) {
                if (WriteRetryPolicy.shouldRetry(result, writeAttempts)) {
                    val delay = WriteRetryPolicy.delayMillis(writeAttempts)
                    writeAttempts++
                    diagnostics.add("BLE: zapis odrzucony (status=$result); ponowienie $writeAttempts/${WriteRetryPolicy.MAX_ATTEMPTS}.")
                    main.postDelayed({ if (gatt === current) writeNextFragment(current, c) }, delay)
                    return
                }
                return fail("Nie udało się wysłać żądania do wagi.", SyncFailure.PROTOCOL)
            }
            writeAttempts = 0
            txOffset = end
            if (txOffset < tx.size) main.postDelayed({
                if (gatt === current) writeNextFragment(current, c)
            }, WRITE_GAP_MS)
        } catch (_: SecurityException) {
            fail("Brak uprawnienia do zapisu Bluetooth.", SyncFailure.PERMISSION)
        }
    }

    private fun armTimeout() {
        main.removeCallbacks(replyTimeout)
        main.postDelayed(replyTimeout, REPLY_TIMEOUT_MS)
    }

    private fun cancelTimeout() = main.removeCallbacks(replyTimeout)

    private fun stopScanning(message: String?, result: String? = null) {
        main.removeCallbacks(scanTimeout)
        main.removeCallbacks(filteredScanTimeout)
        main.removeCallbacks(filteredScanTimeout)
        val wasScanning = state == State.SCANNING
        stopActiveScanCallback()
        if (wasScanning) state = State.IDLE
        if (wasScanning) {
            scanMetrics.finish(System.currentTimeMillis(), SystemClock.elapsedRealtime())
            scanLastResult = result ?: message ?: "Skanowanie zatrzymano."
            diagnostics.add(scanEndDiagnostic())
            publishScanSnapshot()
            if (message != null) onStatus(message)
        }
    }

    private fun publishScanSnapshot() {
        val devices = scanDevices.values.toList()
        onScanDiagnostics(
            scanMetrics.snapshot().copy(
                scanning = state == State.SCANNING,
                lastScanResult = scanLastResult,
                androidError = scanError,
                environment = scanEnvironment,
                devices = devices,
                scanFilterMode = scanMode.label(),
                fallbackUsed = fallbackUsed,
                knownWbs13Configured = knownScaleStore.isWbs13Configured,
            ),
        )
    }

    private fun scanCountsSummary(): String {
        val metrics = scanMetrics.snapshot()
        return "callbacks=${metrics.callbackCount} (pojedyncze=${metrics.singleResultCallbackCount}, " +
            "batch=${metrics.batchCallbackCount}, wyników_batch=${metrics.batchResultCount}, " +
            "błędy=${metrics.scanFailedCallbackCount}), wyniki=${metrics.scanResultCount}, " +
            "urządzenia=${metrics.allDetectedDevices}, WPP/Withings=${metrics.recognizedWithingsDevices}, " +
            "WBS13=${metrics.recognizedWbs13Devices}"
    }

    private fun scanEndDiagnostic(): String {
        val metrics = scanMetrics.snapshot()
        return "BLE: koniec skanowania; start=${formatScanTime(metrics.scanStartedAtMillis)}; " +
            "koniec=${formatScanTime(metrics.scanEndedAtMillis)}; czas=${metrics.scanDurationMillis ?: 0} ms; " +
            "tryb=${scanMode.label()}; fallback=$fallbackUsed; ${scanCountsSummary()}; wynik=$scanLastResult"
    }

    private fun formatScanTime(epochMillis: Long?): String = epochMillis?.let {
        SCAN_TIME_FORMAT.format(Instant.ofEpochMilli(it))
    } ?: "brak"

    private fun scanEnvironmentDescription(bluetoothAdapter: BluetoothAdapter?): String {
        val bluetoothState = try {
            when {
                bluetoothAdapter == null -> "brak adaptera"
                bluetoothAdapter.isEnabled -> "włączony"
                else -> "wyłączony"
            }
        } catch (_: SecurityException) {
            "brak dostępu do stanu (BLUETOOTH_CONNECT)"
        }
        val permissionState = if (Build.VERSION.SDK_INT >= 31) {
            "BLUETOOTH_SCAN=${runtimePermission(Manifest.permission.BLUETOOTH_SCAN)}, " +
                "BLUETOOTH_CONNECT=${runtimePermission(Manifest.permission.BLUETOOTH_CONNECT)}, neverForLocation=ustawione"
        } else {
            val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val locationEnabled = try { locationManager?.isLocationEnabled?.toString() ?: "niedostępne" }
                catch (_: Exception) { "niedostępne" }
            "ACCESS_FINE_LOCATION=${runtimePermission(Manifest.permission.ACCESS_FINE_LOCATION)}, " +
                "usługi_lokalizacji=$locationEnabled"
        }
        return "Android API ${Build.VERSION.SDK_INT}; Bluetooth=$bluetoothState; $permissionState"
    }

    private fun runtimePermission(permission: String): String =
        if (ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED) "granted" else "denied"

    private fun deviceAddressType(device: BluetoothDevice): String {
        if (Build.VERSION.SDK_INT < 35) return "niedostępny w Android API ${Build.VERSION.SDK_INT}"
        return try {
            when (device.addressType) {
                BluetoothDevice.ADDRESS_TYPE_PUBLIC -> "public"
                BluetoothDevice.ADDRESS_TYPE_RANDOM -> "random"
                BluetoothDevice.ADDRESS_TYPE_ANONYMOUS -> "anonymous"
                else -> "unknown"
            }
        } catch (_: SecurityException) {
            "niedostępny (brak BLUETOOTH_CONNECT)"
        }
    }

    private fun scanErrorDescription(code: Int): String {
        val meaning = when (code) {
            ScanCallback.SCAN_FAILED_ALREADY_STARTED -> "ALREADY_STARTED"
            ScanCallback.SCAN_FAILED_APPLICATION_REGISTRATION_FAILED -> "APPLICATION_REGISTRATION_FAILED"
            ScanCallback.SCAN_FAILED_INTERNAL_ERROR -> "INTERNAL_ERROR"
            ScanCallback.SCAN_FAILED_FEATURE_UNSUPPORTED -> "FEATURE_UNSUPPORTED"
            ScanCallback.SCAN_FAILED_OUT_OF_HARDWARE_RESOURCES -> "OUT_OF_HARDWARE_RESOURCES"
            ScanCallback.SCAN_FAILED_SCANNING_TOO_FREQUENTLY -> "SCANNING_TOO_FREQUENTLY"
            else -> "UNKNOWN"
        }
        return "$code ($meaning)"
    }

    private fun fail(message: String, reason: SyncFailure = SyncFailure.GENERIC) {
        if (state == State.FAILED || state == State.COMPLETE) return
        if (state == State.WAIT_SYNC_ACK && lastSaveSummary != null) {
            // Everything was saved locally; only the final acknowledgement is missing. That is not a failed sync.
            diagnostics.add("BLE: brak potwierdzenia końca sesji ($message), ale pomiary zapisano lokalnie.")
            cancelTimeout()
            deliverSavedResult()
            state = State.COMPLETE
            onStatus("Odczyt zakończony. Możesz sprawdzić historię i status eksportu.")
            closeGatt()
            reportFinished(true, null)
            return
        }
        cancelTimeout()
        main.removeCallbacks(saveTimeout)
        saveJob?.cancel()
        saveJob = null
        lastFailure = reason
        main.removeCallbacks(scanTimeout)
        main.removeCallbacks(filteredScanTimeout)
        retryScanRunnable?.let(main::removeCallbacks)
        retryScanRunnable = null
        state = State.FAILED
        diagnostics.add("BLE: $message")
        onStatus(message)
        closeGatt()
        reportFinished(false, message)
    }

    private fun reportFinished(success: Boolean, message: String?) {
        if (finishReported) return
        finishReported = true
        onFinished(success, message)
    }

    private fun closeGatt() {
        closeGatt(null, null)
    }

    private fun closeGatt(expected: BluetoothGatt?, expectedSession: Long?) {
        cancelTimeout()
        if (expectedSession != null && (activeGattSession != expectedSession || gatt !== expected)) {
            expected?.let(::closeDetachedGatt)
            return
        }
        val current = gatt
        val closedSession = activeGattSession
        gatt = null
        activeGattSession = null
        nextGattSession++
        characteristic = null
        waitingForBond = false
        main.removeCallbacks(bondTimeout)
        unregisterBondReceiver()
        current?.let(::closeDetachedGatt)
        if (current != null) {
            backgroundGattCloseLogged = true
            backgroundEvent("BG_GATT_CLOSED", "session=${closedSession ?: "unknown"}; closed=true")
        }
    }

    private fun closeDetachedGatt(current: BluetoothGatt) {
        try { current.disconnect() } catch (_: SecurityException) { }
        try { current.close() } catch (_: SecurityException) { }
    }

    private fun hasPermission(permission: String): Boolean =
        Build.VERSION.SDK_INT < 31 || ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    private companion object {
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        val SCAN_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault())
        const val SCAN_WINDOW_MS = BleScanMetrics.SCAN_WINDOW_MS
        const val GATT_RETRY_DELAY_MS = 1_200L
        const val REPLY_TIMEOUT_MS = 15_000L
        const val WRITE_FRAGMENT_SIZE = 20
        const val WRITE_GAP_MS = 20L
        const val SAVE_TIMEOUT_MS = 30_000L
        const val BOND_TIMEOUT_MS = 90_000L
    }
}

private fun SparseArray<ByteArray>?.orEmptyIds(): List<String> {
    if (this == null) return emptyList()
    return (0 until size()).map { String.format(Locale.ROOT, "0x%04X", keyAt(it)) }.sorted()
}

private fun safeAdvertisementText(value: String): String = value
    .filter { it.code >= 0x20 && it.code != 0x7f }
    .replace(Regex("[\\r\\n]+"), " ")
    .take(64)

private fun strongerKind(first: AdvertisementKind, second: AdvertisementKind): AdvertisementKind =
    if (second.ordinal > first.ordinal) second else first

private fun BleScanDeviceReport.toDiagnosticLine(): String = buildString {
    append("BLE device: ")
    append("name=").append(name?.let { "\"$it\"" } ?: "(brak)")
    append("; address=").append(pl.local.withingsbridge.data.DiagnosticsRedactor.redactAddress(address))
    append("; addressType=").append(addressType)
    append("; RSSI=").append(rssi).append(" dBm")
    append("; services=").append(serviceUuids.ifEmpty { listOf("(brak)") }.joinToString(","))
    append("; manufacturerIds=").append(manufacturerIds.ifEmpty { listOf("(brak)") }.joinToString(","))
    append("; serviceDataUuids=").append(serviceDataUuids.ifEmpty { listOf("(brak)") }.joinToString(","))
    append("; detectedAt=").append(detectedAt)
    append("; match=").append(kind.name)
}
