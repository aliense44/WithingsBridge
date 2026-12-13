package pl.local.withingsbridge.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BleScanMetricsTest {
    @Test
    fun countsEverySingleAndBatchCallbackButDeduplicatesDevicesByObservedAddress() {
        val metrics = BleScanMetrics()
        metrics.begin(wallTimeMillis = 1_000L, elapsedRealtimeMillis = 50L)

        metrics.recordSingleResultCallback()
        metrics.recordDevice("addr-a", AdvertisementKind.OTHER)
        metrics.recordSingleResultCallback()
        metrics.recordDevice("addr-a", AdvertisementKind.WPP)
        metrics.recordBatchResultsCallback(resultCount = 3)
        metrics.recordDevice("addr-b", AdvertisementKind.WBS13)
        metrics.recordDevice("addr-c", AdvertisementKind.OTHER)

        val snapshot = metrics.snapshot()
        assertEquals(3, snapshot.callbackCount)
        assertEquals(2, snapshot.singleResultCallbackCount)
        assertEquals(1, snapshot.batchCallbackCount)
        assertEquals(3, snapshot.batchResultCount)
        assertEquals(5, snapshot.scanResultCount)
        assertEquals(3, snapshot.allDetectedDevices)
        assertEquals(2, snapshot.recognizedWithingsDevices)
        assertEquals(1, snapshot.recognizedWbs13Devices)
        assertNull(snapshot.scanDurationMillis)
    }

    @Test
    fun recordsWallTimesAndUsesMonotonicElapsedDuration() {
        val metrics = BleScanMetrics()
        metrics.begin(wallTimeMillis = 1_700_000_000_000L, elapsedRealtimeMillis = 10_000L)
        metrics.finish(wallTimeMillis = 1_700_000_091_000L, elapsedRealtimeMillis = 100_000L)

        val snapshot = metrics.snapshot()
        assertEquals(1_700_000_000_000L, snapshot.scanStartedAtMillis)
        assertEquals(1_700_000_091_000L, snapshot.scanEndedAtMillis)
        assertEquals(BleScanMetrics.SCAN_WINDOW_MS, snapshot.scanDurationMillis)
        assertEquals(90_000L, BleScanMetrics.SCAN_WINDOW_MS)
    }

    @Test
    fun recordsScanFailureCallbacksAndKeepsDurationNonNegative() {
        val metrics = BleScanMetrics()
        metrics.begin(wallTimeMillis = 5_000L, elapsedRealtimeMillis = 500L)
        metrics.recordScanFailedCallback()
        metrics.finish(wallTimeMillis = 4_000L, elapsedRealtimeMillis = 400L)

        val snapshot = metrics.snapshot()
        assertEquals(1, snapshot.callbackCount)
        assertEquals(1, snapshot.scanFailedCallbackCount)
        assertEquals(0L, snapshot.scanDurationMillis)
    }
}
