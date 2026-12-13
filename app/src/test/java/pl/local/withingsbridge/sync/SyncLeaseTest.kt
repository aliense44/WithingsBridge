package pl.local.withingsbridge.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncLeaseTest {
    private var now = 1_000L
    private val lease = SyncLease(clock = { now }, leaseMillis = 100L)

    @Test
    fun secondSourceCannotAcquireWhileHeld() {
        assertTrue(lease.tryAcquire(SyncSource.MANUAL))
        assertFalse(lease.tryAcquire(SyncSource.AUTOMATIC))
        assertFalse(lease.tryAcquire(SyncSource.MANUAL))
        assertEquals(SyncSource.MANUAL, lease.holder())
    }

    @Test
    fun releaseByNonOwnerIsIgnored() {
        lease.tryAcquire(SyncSource.AUTOMATIC)
        lease.release(SyncSource.MANUAL)
        assertEquals(SyncSource.AUTOMATIC, lease.holder())
        lease.release(SyncSource.AUTOMATIC)
        assertNull(lease.holder())
    }

    @Test
    fun leaseExpires() {
        lease.tryAcquire(SyncSource.AUTOMATIC)
        now += 100L
        assertNull(lease.holder())
        assertTrue(lease.tryAcquire(SyncSource.MANUAL))
    }

    @Test
    fun acquireOrRenewIsReentrantForSameSourceOnly() {
        lease.tryAcquire(SyncSource.AUTOMATIC)
        now += 60L
        assertTrue(lease.acquireOrRenew(SyncSource.AUTOMATIC))
        now += 60L
        assertEquals(SyncSource.AUTOMATIC, lease.holder())
        assertFalse(lease.acquireOrRenew(SyncSource.MANUAL))
    }
}
