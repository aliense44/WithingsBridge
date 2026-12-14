package pl.local.withingsbridge.ble

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanResult
import android.content.Intent
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class BackgroundBleDeliveryInstrumentedTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test
    fun scannerIntentReaderReceivesTypedResultListOnCurrentAndroid() {
        val device = testBluetoothDevice() ?: return
        val result = ScanResult(device, null, -53, 1234L)
        val intent = Intent(PendingIntentScanConfiguration.RECEIVER_ACTION)
            .putParcelableArrayListExtra(BluetoothScannerExtras.RESULTS, arrayListOf(result))
            .putExtra(BluetoothScannerExtras.CALLBACK_TYPE, 1)

        val payload = PendingIntentScanPayloadReader.read(intent, Build.VERSION.SDK_INT)

        assertEquals(1, payload.results.size)
        assertEquals(-53, payload.results.single().rssi)
        assertEquals(1, payload.callbackType)
        assertFalse(payload.hasErrorCode)
        assertTrue(payload.hasResultsExtra)
    }

    @Test
    fun scannerIntentReaderHandlesAnExplicitEmptyResultsList() {
        val intent = Intent(PendingIntentScanConfiguration.RECEIVER_ACTION)
            .putParcelableArrayListExtra(BluetoothScannerExtras.RESULTS, arrayListOf<ScanResult>())

        val payload = PendingIntentScanPayloadReader.read(intent, Build.VERSION.SDK_INT)

        assertTrue(payload.results.isEmpty())
        assertFalse(payload.hasErrorCode)
        assertTrue(payload.hasResultsExtra)
    }

    @Test
    fun scannerIntentReaderPreservesAndroidScanErrorCode() {
        val intent = Intent(PendingIntentScanConfiguration.RECEIVER_ACTION)
            .putExtra(BluetoothScannerExtras.ERROR, 6)

        val payload = PendingIntentScanPayloadReader.read(intent, Build.VERSION.SDK_INT)

        assertTrue(payload.hasErrorCode)
        assertEquals(6, payload.errorCode)
        assertTrue(payload.results.isEmpty())
        assertFalse(payload.hasResultsExtra)
    }

    @Test
    fun pendingIntentIsExplicitMutableAndUsesStableIdentity() {
        val first = PendingIntentScanConfiguration.create(context, UUID.randomUUID().toString(), TEST_REQUEST_CODE)
        val updated = PendingIntentScanConfiguration.create(context, UUID.randomUUID().toString(), TEST_REQUEST_CODE)

        assertEquals(context.packageName, first.creatorPackage)
        assertEquals(first, updated)
        if (Build.VERSION.SDK_INT >= 31) assertFalse(first.isImmutable)
        assertNotNull(context.packageManager.getReceiverInfo(
            android.content.ComponentName(context, Wbs13ScanReceiver::class.java),
            0,
        ))
        first.cancel()
    }

    @Test
    fun androidFilterUsesOnlyTheMaskedWbs13WppServicePrefix() {
        val filters = AutoBleController.filters()

        assertEquals(1, filters.size)
        assertEquals(UUID.fromString(Wbs13PendingIntentFilterPlan.filter.uuid), filters.single().serviceUuid?.uuid)
        assertEquals(UUID.fromString(Wbs13PendingIntentFilterPlan.filter.mask), filters.single().serviceUuidMask?.uuid)
        assertTrue(WppServiceUuidFilter.matches("00000020-5749-5448-0010-ffffffffffff"))
    }

    @Test
    fun acceptedRegistrationIsDistinctFromDeliveredScanResult() {
        val state = AutoBleStateStore(context)
        val correlationId = UUID.randomUUID().toString()
        val acceptedAt = 1_000_000L
        state.setCorrelationId(correlationId)
        state.recordRegistrationAccepted(correlationId, acceptedAt)

        assertFalse(state.snapshot().deliveryConfirmedForCurrentRegistration)
        assertEquals(acceptedAt, state.snapshot().registrationAcceptedAtMillis ?: 0L)

        val first = state.recordBackgroundScanDelivery(0, correlationId, acceptedAt + 2_500L)
        assertTrue(first.firstForRegistration)
        assertEquals(2_500L, first.registrationLatencyMillis ?: 0L)
        assertTrue(state.snapshot().deliveryConfirmedForCurrentRegistration)
        assertEquals(acceptedAt + 2_500L, state.snapshot().lastScanDeliveryMillis ?: 0L)

        val second = state.recordBackgroundScanDelivery(0, correlationId, acceptedAt + 3_000L)
        assertFalse(second.firstForRegistration)
    }

    @Test
    fun manifestReceiverAcceptsAnEmptyDeliveryAndRecordsItInDiagnostics() {
        val state = AutoBleStateStore(context)
        val previouslyEnabled = state.snapshot().enabled
        val previousCorrelation = state.correlationId()
        state.setEnabled(false)
        val before = state.snapshot().backgroundReceiverCount
        val correlationId = UUID.randomUUID().toString()
        state.setCorrelationId(correlationId)
        val intent = Intent(context, Wbs13ScanReceiver::class.java)
            .setAction(PendingIntentScanConfiguration.RECEIVER_ACTION)
            .putExtra(PendingIntentScanConfiguration.EXTRA_CORRELATION_ID, correlationId)
            .putParcelableArrayListExtra(BluetoothScannerExtras.RESULTS, arrayListOf<ScanResult>())

        try {
            context.sendBroadcast(intent)

            val deadline = System.currentTimeMillis() + 5_000
            while (state.snapshot().backgroundReceiverCount <= before && System.currentTimeMillis() < deadline) Thread.sleep(25)
            assertEquals(before + 1, state.snapshot().backgroundReceiverCount)
            assertTrue(state.snapshot().lastScanDeliveryMillis != null)
            assertTrue(state.snapshot().deliveryConfirmedForCurrentRegistration)
            var diagnostics = pl.local.withingsbridge.data.Diagnostics(context).copyableText()
            while (!diagnostics.contains("BG_SCAN_EMPTY attempt=$correlationId") && System.currentTimeMillis() < deadline) {
                Thread.sleep(25)
                diagnostics = pl.local.withingsbridge.data.Diagnostics(context).copyableText()
            }
            assertTrue(diagnostics.contains("BG_SCAN_DELIVERY_CONFIRMED attempt=$correlationId"))
            assertTrue(diagnostics.contains("BG_SCAN_RECEIVER_INVOKED attempt=$correlationId"))
            assertTrue(diagnostics.contains("BG_SCAN_RESULT_RECEIVED attempt=$correlationId"))
            assertTrue(diagnostics.contains("hasResultsExtra=true; results=0"))
            assertTrue(diagnostics.contains("BG_SCAN_EMPTY attempt=$correlationId"))
        } finally {
            state.setEnabled(previouslyEnabled)
            if (previousCorrelation != null) state.setCorrelationId(previousCorrelation)
        }
    }

    @Test
    fun currentScanDeviceIsEnqueuedToWorkManagerWithCorrelationAndUniqueChain() {
        val device = testBluetoothDevice() ?: return
        val state = AutoBleStateStore(context)
        val previousEnabled = state.snapshot().enabled
        val workManager = WorkManager.getInstance(context)
        val testWorkName = "withings-background-ble-sync-instrumented-${UUID.randomUUID()}"
        state.setEnabled(false) // The real Worker exits before opening Bluetooth during this wiring test.

        try {
            val correlationId = UUID.randomUUID().toString()
            val requestId = BackgroundBleSyncWork.enqueue(context, device, correlationId, testWorkName)
            assertNotNull(requestId)
            val workInfo = workManager.getWorkInfoById(UUID.fromString(requestId)).get(10, TimeUnit.SECONDS)

            assertNotNull(workInfo)
            assertTrue(workInfo!!.id.toString().isNotBlank())
            assertTrue(workInfo.state.isFinished || workInfo.state == androidx.work.WorkInfo.State.ENQUEUED || workInfo.state == androidx.work.WorkInfo.State.RUNNING)
        } finally {
            state.setEnabled(previousEnabled)
            workManager.cancelUniqueWork(testWorkName).result.get(10, TimeUnit.SECONDS)
        }
    }

    private fun testBluetoothDevice(): BluetoothDevice? {
        if (Build.VERSION.SDK_INT >= 31) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.BLUETOOTH_CONNECT)
        }
        val adapter = context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter
        assumeNotNull(adapter)
        return adapter?.getRemoteDevice(listOf("02", "00", "00", "00", "00", "00").joinToString(":"))
    }

    private object BluetoothScannerExtras {
        const val RESULTS = "android.bluetooth.le.extra.LIST_SCAN_RESULT"
        const val CALLBACK_TYPE = "android.bluetooth.le.extra.CALLBACK_TYPE"
        const val ERROR = "android.bluetooth.le.extra.ERROR_CODE"
    }

    private companion object {
        const val TEST_REQUEST_CODE = 938201
    }
}
