package pl.local.withingsbridge.ble

import pl.local.withingsbridge.devices.ScaleAdapterRegistry
import pl.local.withingsbridge.devices.ScaleAdvertisementParser

internal enum class AdvertisementKind {
    OTHER,
    WPP,
    WBS13,
}

internal data class AdvertisementMatch(
    val kind: AdvertisementKind,
    /** A WBS13 UUID identifies the supported GATT service and is sufficient to connect. */
    val hasSupportedWbs13GattService: Boolean,
)

internal data class BleScanDeviceReport(
    val name: String?,
    val address: String,
    val addressType: String,
    val rssi: Int,
    val serviceUuids: List<String>,
    val manufacturerIds: List<String>,
    val serviceDataUuids: List<String>,
    val detectedAt: String,
    val kind: AdvertisementKind,
)

internal data class BleScanSnapshot(
    val scanning: Boolean = false,
    val allDetectedDevices: Int = 0,
    val recognizedWithingsDevices: Int = 0,
    val recognizedWbs13Devices: Int = 0,
    val callbackCount: Int = 0,
    val singleResultCallbackCount: Int = 0,
    val batchCallbackCount: Int = 0,
    val batchResultCount: Int = 0,
    val scanFailedCallbackCount: Int = 0,
    val scanResultCount: Int = 0,
    val scanStartedAtMillis: Long? = null,
    val scanEndedAtMillis: Long? = null,
    val scanDurationMillis: Long? = null,
    val lastScanResult: String = "Skanowanie jeszcze nie zostało uruchomione.",
    val androidError: String? = null,
    val environment: String = "",
    val scanFilterMode: String = "bez filtra",
    val fallbackUsed: Boolean = false,
    val knownWbs13Configured: Boolean = false,
    val devices: List<BleScanDeviceReport> = emptyList(),
)

/** Tracks processed ScanCallback events and elapsed BLE scan time without Android dependencies. */
internal class BleScanMetrics {
    private var startedAtMillis: Long? = null
    private var endedAtMillis: Long? = null
    private var startedElapsedMillis: Long? = null
    private var endedElapsedMillis: Long? = null
    private var callbackCount = 0
    private var singleResultCallbackCount = 0
    private var batchCallbackCount = 0
    private var batchResultCount = 0
    private var scanFailedCallbackCount = 0
    private var scanResultCount = 0
    private val devicesByAddress = linkedMapOf<String, AdvertisementKind>()

    @Synchronized
    fun begin(wallTimeMillis: Long, elapsedRealtimeMillis: Long) {
        resetLocked()
        startedAtMillis = wallTimeMillis
        startedElapsedMillis = elapsedRealtimeMillis
    }

    @Synchronized
    fun reset() {
        resetLocked()
    }

    private fun resetLocked() {
        startedAtMillis = null
        endedAtMillis = null
        startedElapsedMillis = null
        endedElapsedMillis = null
        callbackCount = 0
        singleResultCallbackCount = 0
        batchCallbackCount = 0
        batchResultCount = 0
        scanFailedCallbackCount = 0
        scanResultCount = 0
        devicesByAddress.clear()
    }

    @Synchronized
    fun recordSingleResultCallback() {
        callbackCount++
        singleResultCallbackCount++
        scanResultCount++
    }

    @Synchronized
    fun recordBatchResultsCallback(resultCount: Int) {
        callbackCount++
        batchCallbackCount++
        val safeCount = resultCount.coerceAtLeast(0)
        batchResultCount += safeCount
        scanResultCount += safeCount
    }

    @Synchronized
    fun recordScanFailedCallback() {
        callbackCount++
        scanFailedCallbackCount++
    }

    @Synchronized
    fun recordDevice(address: String, kind: AdvertisementKind) {
        val previous = devicesByAddress[address]
        if (previous == null || kind.ordinal > previous.ordinal) devicesByAddress[address] = kind
    }

    @Synchronized
    fun finish(wallTimeMillis: Long, elapsedRealtimeMillis: Long) {
        if (startedAtMillis == null || endedAtMillis != null) return
        endedAtMillis = wallTimeMillis
        endedElapsedMillis = elapsedRealtimeMillis
    }

    @Synchronized
    fun snapshot(): BleScanSnapshot {
        val elapsed = if (startedElapsedMillis != null && endedElapsedMillis != null) {
            (endedElapsedMillis!! - startedElapsedMillis!!).coerceAtLeast(0)
        } else {
            null
        }
        return BleScanSnapshot(
            allDetectedDevices = devicesByAddress.size,
            recognizedWithingsDevices = devicesByAddress.values.count { it != AdvertisementKind.OTHER },
            recognizedWbs13Devices = devicesByAddress.values.count { it == AdvertisementKind.WBS13 },
            callbackCount = callbackCount,
            singleResultCallbackCount = singleResultCallbackCount,
            batchCallbackCount = batchCallbackCount,
            batchResultCount = batchResultCount,
            scanFailedCallbackCount = scanFailedCallbackCount,
            scanResultCount = scanResultCount,
            scanStartedAtMillis = startedAtMillis,
            scanEndedAtMillis = endedAtMillis,
            scanDurationMillis = elapsed,
        )
    }

    companion object {
        const val SCAN_WINDOW_MS = 90_000L
    }
}

/** Recognizes advertisement signatures without requiring a name or a stable BLE address. */
internal object WppAdvertisementMatcher {
    const val FD77_UUID = ScaleAdvertisementParser.FD77_UUID

    fun classify(serviceUuids: Collection<String>, serviceData: Map<String, ByteArray>): AdvertisementMatch {
        val parsedUuids = ScaleAdvertisementParser.withingsUuidIdentities(serviceUuids)
        val adapter = ScaleAdapterRegistry.identify(serviceUuids, serviceData)
        val isWbs13 = adapter != null
        val hasWbs13Service = adapter?.hasSupportedGattService(serviceUuids) == true
        val isWpp = parsedUuids.isNotEmpty() || ScaleAdvertisementParser.hasFd77ServiceData(serviceData)

        return AdvertisementMatch(
            kind = when {
                isWbs13 -> AdvertisementKind.WBS13
                isWpp -> AdvertisementKind.WPP
                else -> AdvertisementKind.OTHER
            },
            hasSupportedWbs13GattService = hasWbs13Service,
        )
    }
}
