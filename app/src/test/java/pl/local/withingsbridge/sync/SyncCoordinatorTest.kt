package pl.local.withingsbridge.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncCoordinatorTest {
    private var now = 1_000L
    private val core = SyncCoordinatorCore(SyncLease(clock = { now }, leaseMillis = 100L), clock = { now })

    @Test
    fun ownerPublishesItsPhase() {
        val token = core.tryAcquire(SyncSource.MANUAL)!!
        assertTrue(core.publish(token, SyncPhase.SCANNING))
        assertEquals(SyncPhase.SCANNING, core.state.value.phase)
        assertEquals(SyncSource.MANUAL, core.state.value.source)
    }

    @Test
    fun staleCallbackAfterReleaseCannotOverwriteNewerState() {
        val old = core.tryAcquire(SyncSource.AUTOMATIC)!!
        core.publish(old, SyncPhase.READING)
        core.release(old)
        val newer = core.tryAcquire(SyncSource.AUTOMATIC)!!
        core.publish(newer, SyncPhase.CONNECTING)

        assertFalse(core.publish(old, SyncPhase.FAILED, SyncFailure.TIMEOUT))

        assertEquals(SyncPhase.CONNECTING, core.state.value.phase)
        assertEquals(SyncFailure.NONE, core.state.value.failure)
    }

    @Test
    fun staleCallbackAfterExpiryIsRejected() {
        val old = core.tryAcquire(SyncSource.AUTOMATIC)!!
        core.publish(old, SyncPhase.READING)
        now += 100L
        val manual = core.tryAcquire(SyncSource.MANUAL)!!
        core.publish(manual, SyncPhase.SCANNING)

        assertFalse(core.publish(old, SyncPhase.DONE))
        assertEquals(SyncPhase.SCANNING, core.state.value.phase)
        assertEquals(SyncSource.MANUAL, core.state.value.source)
    }

    @Test
    fun publishWithoutLeaseIsRejected() {
        val token = core.tryAcquire(SyncSource.MANUAL)!!
        core.release(token)
        assertFalse(core.publish(token, SyncPhase.SCANNING))
        assertEquals(SyncPhase.IDLE, core.state.value.phase)
    }

    @Test
    fun releasingWithStaleTokenKeepsNewerLease() {
        val old = core.tryAcquire(SyncSource.AUTOMATIC)!!
        now += 100L
        val newer = core.tryAcquire(SyncSource.AUTOMATIC)!!
        assertFalse(core.release(old))
        assertTrue(core.isAutomaticSessionActive())
        assertTrue(core.release(newer))
        assertFalse(core.isAutomaticSessionActive())
    }

    @Test
    fun releaseClearsBusyStateLeftByTheSameSession() {
        val token = core.tryAcquire(SyncSource.MANUAL)!!
        core.publish(token, SyncPhase.READING)
        core.release(token)
        assertFalse(core.state.value.isBusy)
    }

    @Test
    fun releaseKeepsTerminalFailureForTheUser() {
        val token = core.tryAcquire(SyncSource.MANUAL)!!
        core.publish(token, SyncPhase.FAILED, SyncFailure.TIMEOUT)
        core.release(token)
        assertEquals(SyncPhase.FAILED, core.state.value.phase)
        assertEquals(SyncFailure.TIMEOUT, core.state.value.failure)
    }

    @Test
    fun failureWithoutSessionCannotOverwriteRunningSession() {
        val token = core.tryAcquire(SyncSource.AUTOMATIC)!!
        core.publish(token, SyncPhase.READING)
        assertFalse(core.publishWithoutSession(SyncSource.MANUAL, SyncPhase.FAILED, SyncFailure.GENERIC))
        assertEquals(SyncPhase.READING, core.state.value.phase)
        core.release(token)
        assertTrue(core.publishWithoutSession(SyncSource.MANUAL, SyncPhase.FAILED, SyncFailure.GENERIC))
        assertEquals(SyncFailure.GENERIC, core.state.value.failure)
    }

    @Test
    fun manualRefusalCannotReplaceRunningAutomaticSessionState() {
        val auto = core.tryAcquire(SyncSource.AUTOMATIC)!!
        core.publish(auto, SyncPhase.READING)
        val before = core.state.value

        assertNull(core.tryAcquire(SyncSource.MANUAL))
        assertFalse(core.publishRefused(SyncSource.MANUAL))

        assertEquals(before, core.state.value)
        assertEquals(SyncSource.AUTOMATIC, core.state.value.source)
        assertEquals(SyncPhase.READING, core.state.value.phase)
        assertTrue(core.publish(auto, SyncPhase.SAVING))
    }

    @Test
    fun refusalIsRecordedOnlyWhenNoSessionOwnsTheLease() {
        assertTrue(core.publishRefused(SyncSource.MANUAL))
        assertEquals(SyncFailure.OTHER_SESSION_ACTIVE, core.state.value.failure)
    }
}
