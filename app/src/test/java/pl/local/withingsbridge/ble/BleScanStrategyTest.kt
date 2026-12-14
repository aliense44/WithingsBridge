package pl.local.withingsbridge.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.sync.SyncCoordinator

class BleScanStrategyTest {
    @Test
    fun knownScaleUsesMaskedWppUuidAndCanMatchRotatingUuidTail() {
        assertEquals(BleScanMode.WPP_UUID_FILTERED, BleScanStrategy.initialMode(knownWbs13 = true))
        assertTrue(WppServiceUuidFilter.matches("00000020-5749-5448-0010-010203040506"))
        assertTrue(WppServiceUuidFilter.matches("00000020-5749-5448-0010-000000000000"))
        assertFalse(WppServiceUuidFilter.matches("00000020-5749-5448-0012-010203040506"))
    }

    @Test
    fun firstUseScansBroadlyThenKnownScaleScansFilteredFirst() {
        assertEquals(BleScanMode.UNFILTERED, BleScanStrategy.initialMode(knownWbs13 = false))
        assertEquals(BleScanMode.WPP_UUID_FILTERED, BleScanStrategy.initialMode(knownWbs13 = true))
    }

    @Test
    fun filteredScanFallsBackOnceAfterTwelveSecondsWithinNinetySecondWindow() {
        assertFalse(BleScanStrategy.shouldFallback(BleScanMode.WPP_UUID_FILTERED, false, 11_999))
        assertTrue(BleScanStrategy.shouldFallback(BleScanMode.WPP_UUID_FILTERED, false, 12_000))
        assertFalse(BleScanStrategy.shouldFallback(BleScanMode.WPP_UUID_FILTERED, true, 30_000))
        assertFalse(BleScanStrategy.shouldFallback(BleScanMode.UNFILTERED, false, 30_000))
        assertEquals(90_000L, BleScanMetrics.SCAN_WINDOW_MS)
    }

    @Test
    fun identificationUsesServiceMetadataAndDoesNotNeedAnyMacAddress() {
        val advertisement = WppAdvertisementMatcher.classify(
            listOf("00000020-5749-5448-0010-010203040506"),
            emptyMap(),
        )

        assertEquals(AdvertisementKind.WBS13, advertisement.kind)
        assertTrue(advertisement.hasSupportedWbs13GattService)
    }

    @Test
    fun backgroundPendingIntentUsesOnlyNarrowSignaturesAndNoAddressFilter() {
        val filters = Wbs13PendingIntentFilterPlan.filters

        assertEquals(1, filters.size)
        assertEquals(WppServiceUuidFilter.SERVICE_UUID, filters.single().uuid)
        assertEquals(WppServiceUuidFilter.SERVICE_UUID_MASK, filters.single().mask)
        assertTrue(WppServiceUuidFilter.matches("00000020-5749-5448-0010-010203040506"))
        assertTrue(WppServiceUuidFilter.matches("00000020-5749-5448-0010-ffffffffffff"))
        assertFalse(WppServiceUuidFilter.matches("00000020-5749-5448-0012-010203040506"))
    }

    @Test
    fun backgroundPendingIntentIsMutableOnlyWhereSystemMustFillScanResults() {
        val android12Flags = PendingIntentScanConfiguration.flagsForApi(31)
        val legacyFlags = PendingIntentScanConfiguration.flagsForApi(30)

        assertTrue(android12Flags and android.app.PendingIntent.FLAG_MUTABLE != 0)
        assertTrue(android12Flags and android.app.PendingIntent.FLAG_UPDATE_CURRENT != 0)
        assertEquals(0, android12Flags and android.app.PendingIntent.FLAG_IMMUTABLE)
        assertTrue(legacyFlags and android.app.PendingIntent.FLAG_UPDATE_CURRENT != 0)
        assertEquals(0, legacyFlags and (android.app.PendingIntent.FLAG_MUTABLE or android.app.PendingIntent.FLAG_IMMUTABLE))
    }

    @Test
    fun activityRefreshDoesNotReRegisterAnAcceptedScanWithinTheSameProcess() {
        assertFalse(AutoBleRegistrationPolicy.shouldRegister(enabled = false, alreadyAccepted = false, confirmedInProcess = false))
        assertFalse(AutoBleRegistrationPolicy.shouldRegister(enabled = true, alreadyAccepted = true, confirmedInProcess = true))
        assertTrue(AutoBleRegistrationPolicy.shouldRegister(enabled = true, alreadyAccepted = true, confirmedInProcess = false))
        assertTrue(AutoBleRegistrationPolicy.shouldRegister(enabled = true, alreadyAccepted = false, confirmedInProcess = true))
    }

    @Test
    fun workUsesKeepSoARunningReadOrScheduledRetryIsNeverReplaced() {
        assertEquals("withings-background-ble-sync", BackgroundBleWorkPolicy.UNIQUE_WORK_NAME)
        assertEquals(androidx.work.ExistingWorkPolicy.KEEP, BackgroundBleWorkPolicy.existingWorkPolicy())
        assertEquals(BackgroundBleWorkInput("request", "correlation"), BackgroundBleWorkPolicy.input("request", "correlation"))
    }

    @Test
    fun backgroundScanUsesBalancedAllMatchesWithShortScreenOffBatching() {
        assertEquals(android.bluetooth.le.ScanSettings.SCAN_MODE_BALANCED, BackgroundBleScanSettingsPlan.SCAN_MODE)
        assertEquals(android.bluetooth.le.ScanSettings.CALLBACK_TYPE_ALL_MATCHES, BackgroundBleScanSettingsPlan.CALLBACK_TYPE)
        assertEquals(3_000L, BackgroundBleScanSettingsPlan.REPORT_DELAY_MS)
    }

    @Test
    fun backgroundAutoSyncHasBoundedRetryInterval() {
        assertFalse(AutoBleTriggerPolicy.canStart(159_999L, 100_000L))
        assertTrue(AutoBleTriggerPolicy.canStart(160_000L, 100_000L))
        assertTrue(AutoBleTriggerPolicy.canStart(220_000L, 100_000L))
    }

    @Test
    fun delayedScanAfterASuccessfulReadIsIgnoredButANewWeighInIsAcceptedAfterTheGuard() {
        val lastAttempt = 100_000L
        val lastSuccess = 160_000L
        // The real-device sequence delivered the next scan batch three seconds after a successful read.
        assertFalse(AutoBleTriggerPolicy.canStart(163_000L, lastAttempt, lastSuccess))
        assertFalse(AutoBleTriggerPolicy.canStart(219_999L, lastAttempt, lastSuccess))
        assertTrue(AutoBleTriggerPolicy.canStart(220_000L, lastAttempt, lastSuccess))
        assertEquals(60_000L, AutoBleTriggerPolicy.POST_SUCCESS_GUARD_MS)
    }

    @Test
    fun aManualSessionBlocksAutomaticDispatchBeforeAnyWorkerCanEnqueue() {
        SyncCoordinator.resetForTests()
        val manual = SyncCoordinator.tryAcquire(pl.local.withingsbridge.sync.SyncSource.MANUAL)
        assertNotNull(manual)
        assertTrue(AutoBleController.hasActiveSession())
        // The receiver's beginAutoSync() would return null here, so no WorkManager request is created.
        assertNull(AutoSyncSessionLock.acquire())
        assertTrue(SyncCoordinator.release(manual!!))
        assertFalse(AutoBleController.hasActiveSession())
    }

    @Test
    fun monitoringCanBeRegisteredAgainAfterASessionPausedTheScan() {
        assertTrue(AutoBleRegistrationPolicy.shouldRegister(enabled = true, alreadyAccepted = false, confirmedInProcess = false))
    }

    @Test
    fun backgroundScanHandsOffToWorkManagerOnAndroid12AndLater() {
        assertFalse(AutoBleDispatchPolicy.useWorkManager(30))
        assertTrue(AutoBleDispatchPolicy.useWorkManager(31))
        assertTrue(AutoBleDispatchPolicy.useWorkManager(37))
    }

    @Test
    fun automaticGattSessionLockPreventsParallelConnections() {
        AutoSyncSessionLock.releaseSource()
        val first = AutoSyncSessionLock.acquire()
        assertNotNull(first)
        assertNull(AutoSyncSessionLock.acquire())
        assertTrue(AutoSyncSessionLock.release(first!!))
        val second = AutoSyncSessionLock.acquire()
        assertNotNull(second)
        // A late release with the old token must not free the newer session.
        assertFalse(AutoSyncSessionLock.release(first))
        assertTrue(AutoSyncSessionLock.isActive())
        AutoSyncSessionLock.release(second!!)
    }

    @Test
    fun gattConnectWaitsBrieflyAfterStoppingTheScan() {
        assertEquals(500L, GattConnectPolicy.SETTLE_DELAY_MS)
        assertTrue(GattConnectPolicy.SETTLE_DELAY_MS in 250L..2_000L)
    }

    @Test
    fun acceptedScanRegistrationIsNotTreatedAsScanResultDelivery() {
        assertFalse(AutoBleDeliveryPolicy.isConfirmedForRegistration(null, null))
        assertFalse(AutoBleDeliveryPolicy.isConfirmedForRegistration("registration-a", null))
        assertFalse(AutoBleDeliveryPolicy.isConfirmedForRegistration("registration-b", "registration-a"))
        assertTrue(AutoBleDeliveryPolicy.isConfirmedForRegistration("registration-a", "registration-a"))
    }

    @Test
    fun gatt133ClosesOldSessionBeforeFirstBoundedRediscoveryRetry() {
        val events = mutableListOf<String>()
        val action = GattRecoveryPolicy.handleConnectionFailure(
            status = 133,
            retriesUsed = 0,
            closeExistingGatt = { events += "close" },
            rescan = { events += "rescan" },
            fail = { events += "fail" },
        )
        assertEquals(GattFailureAction.RETRY_AFTER_RESCAN, action)
        assertEquals(listOf("close", "rescan"), events)
    }

    @Test
    fun repeatedGatt133UsesBoundedBackoffThenStops() {
        val firstRetry = mutableListOf<String>()
        assertEquals(
            GattFailureAction.RETRY_AFTER_RESCAN,
            GattRecoveryPolicy.handleConnectionFailure(
                status = 133,
                retriesUsed = 0,
                closeExistingGatt = { firstRetry += "close" },
                rescan = { firstRetry += "rescan" },
                fail = { firstRetry += "fail" },
            ),
        )
        assertEquals(listOf("close", "rescan"), firstRetry)

        val secondRetry = mutableListOf<String>()
        assertEquals(
            GattFailureAction.RETRY_AFTER_RESCAN,
            GattRecoveryPolicy.handleConnectionFailure(
                status = 133,
                retriesUsed = 1,
                closeExistingGatt = { secondRetry += "close" },
                rescan = { secondRetry += "rescan" },
                fail = { secondRetry += "fail" },
            ),
        )
        assertEquals(listOf("close", "rescan"), secondRetry)

        val exhausted = mutableListOf<String>()
        assertEquals(
            GattFailureAction.FAIL,
            GattRecoveryPolicy.handleConnectionFailure(
                status = 133,
                retriesUsed = 2,
                closeExistingGatt = { exhausted += "close" },
                rescan = { exhausted += "rescan" },
                fail = { exhausted += "fail" },
            ),
        )
        assertEquals(listOf("close", "fail"), exhausted)
        assertEquals(2, GattRecoveryPolicy.MAX_RETRIES)
        assertEquals(1_200L, GattRecoveryPolicy.retryDelayMillis(0))
        assertEquals(3_000L, GattRecoveryPolicy.retryDelayMillis(1))
        assertEquals(3_000L, GattRecoveryPolicy.retryDelayMillis(99))
    }

    @Test
    fun staleGattCallbackCannotActOnANewerActiveSession() {
        val oldGatt = Any()
        val newGatt = Any()

        assertFalse(GattCallbackPolicy.isCurrent(oldGatt, callbackSession = 7, activeGatt = newGatt, activeSession = 8))
        assertFalse(GattCallbackPolicy.isCurrent(oldGatt, callbackSession = 7, activeGatt = oldGatt, activeSession = 8))
        assertFalse(GattCallbackPolicy.isCurrent(newGatt, callbackSession = 8, activeGatt = newGatt, activeSession = 7))
        assertFalse(GattCallbackPolicy.isCurrent(null, callbackSession = 8, activeGatt = null, activeSession = 8))
        assertTrue(GattCallbackPolicy.isCurrent(newGatt, callbackSession = 8, activeGatt = newGatt, activeSession = 8))
    }

    @Test
    fun bluetoothStateOnInvalidatesTheOldRegistrationAndRequiresReregistration() {
        assertEquals(AutoBleBluetoothAction.REREGISTER, AutoBleBluetoothStatePolicy.actionFor(android.bluetooth.BluetoothAdapter.STATE_ON))
        assertEquals(AutoBleBluetoothAction.INVALIDATE, AutoBleBluetoothStatePolicy.actionFor(android.bluetooth.BluetoothAdapter.STATE_OFF))
        assertEquals(AutoBleBluetoothAction.INVALIDATE, AutoBleBluetoothStatePolicy.actionFor(android.bluetooth.BluetoothAdapter.STATE_TURNING_OFF))
        assertEquals(AutoBleBluetoothAction.IGNORE, AutoBleBluetoothStatePolicy.actionFor(android.bluetooth.BluetoothAdapter.STATE_TURNING_ON))
        assertEquals("STATE_ON", AutoBleBluetoothStatePolicy.stateName(android.bluetooth.BluetoothAdapter.STATE_ON))
        // After a manual session paused the scan, the persisted acceptance is false and registration must run again.
        assertTrue(AutoBleRegistrationPolicy.shouldRegister(enabled = true, alreadyAccepted = false, confirmedInProcess = true))
    }

    @Test
    fun watchdogRepairsOnlyWhenMonitoringIsEnabledAndNoSessionOwnsTheRadio() {
        assertTrue(AutoBleWatchdogPolicy.shouldRefreshRegistration(enabled = true, bluetoothEnabled = true, sessionActive = false))
        assertFalse(AutoBleWatchdogPolicy.shouldRefreshRegistration(enabled = false, bluetoothEnabled = true, sessionActive = false))
        assertFalse(AutoBleWatchdogPolicy.shouldRefreshRegistration(enabled = true, bluetoothEnabled = false, sessionActive = false))
        assertFalse(AutoBleWatchdogPolicy.shouldRefreshRegistration(enabled = true, bluetoothEnabled = true, sessionActive = true))
        assertEquals(15L, AutoBleWatchdogPolicy.INTERVAL_MINUTES)
    }

    @Test
    fun gattConnectionTimeout147GetsBoundedFreshScanRetry() {
        val events = mutableListOf<String>()
        val action = GattRecoveryPolicy.handleConnectionFailure(
            status = GattRecoveryPolicy.GATT_CONNECTION_TIMEOUT,
            retriesUsed = 0,
            closeExistingGatt = { events += "close" },
            rescan = { events += "rescan" },
            fail = { events += "fail" },
        )
        assertEquals(GattFailureAction.RETRY_AFTER_RESCAN, action)
        assertEquals(listOf("close", "rescan"), events)
        assertEquals("GATT_CONNECTION_TIMEOUT", GattRecoveryPolicy.connectionStatusName(147))
    }

    @Test
    fun gattTimeoutRetryRemainsBoundedAndCccdStatusIsDiagnosable() {
        val events = mutableListOf<String>()
        val action = GattRecoveryPolicy.handleConnectionFailure(
            status = GattRecoveryPolicy.GATT_CONNECTION_TIMEOUT,
            retriesUsed = 2,
            closeExistingGatt = { events += "close" },
            rescan = { events += "rescan" },
            fail = { events += "fail" },
        )
        assertEquals(GattFailureAction.FAIL, action)
        assertEquals(listOf("close", "fail"), events)
        assertEquals("GATT_INSUFFICIENT_AUTHENTICATION", GattRecoveryPolicy.descriptorStatusName(5))
        assertEquals("GATT_INSUFFICIENT_ENCRYPTION", GattRecoveryPolicy.descriptorStatusName(15))
    }

    @Test
    fun transientStatusesAreClassifiedAndUnknownOnesFailFast() {
        listOf(133, 147, 8, 34, 62).forEach { assertTrue(GattRecoveryPolicy.isTransient(it)) }
        listOf(0, 5, 15, 19, 22).forEach { assertFalse(GattRecoveryPolicy.isTransient(it)) }
        assertEquals("LMP_RESPONSE_TIMEOUT", GattRecoveryPolicy.connectionStatusName(34))
        val events = mutableListOf<String>()
        val action = GattRecoveryPolicy.handleConnectionFailure(
            status = 19, retriesUsed = 0,
            closeExistingGatt = { events += "close" }, rescan = { events += "rescan" }, fail = { events += "fail" },
        )
        assertEquals(GattFailureAction.FAIL, action)
    }
}
