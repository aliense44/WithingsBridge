package pl.local.withingsbridge.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncLeaseTest {
    private var now = 1_000L
    private val lease = SyncLease(clock = { now }, leaseMillis = 100L)

    @Test
    fun secondSourceCannotAcquireWhileHeld() {
        val token = lease.tryAcquire(SyncSource.MANUAL)
        assertNotNull(token)
        assertNull(lease.tryAcquire(SyncSource.AUTOMATIC))
        assertNull(lease.tryAcquire(SyncSource.MANUAL))
        assertEquals(SyncSource.MANUAL, lease.holder())
    }

    @Test
    fun releaseWithForeignTokenIsIgnored() {
        val auto = lease.tryAcquire(SyncSource.AUTOMATIC)!!
        assertFalse(lease.release(SyncToken(SyncSource.MANUAL, auto.id)))
        assertFalse(lease.release(SyncToken(SyncSource.AUTOMATIC, auto.id + 1)))
        assertEquals(SyncSource.AUTOMATIC, lease.holder())
        assertTrue(lease.release(auto))
        assertNull(lease.holder())
    }

    @Test
    fun leaseExpires() {
        val old = lease.tryAcquire(SyncSource.AUTOMATIC)!!
        now += 100L
        assertNull(lease.holder())
        assertFalse(lease.isCurrent(old))
        assertNotNull(lease.tryAcquire(SyncSource.MANUAL))
    }

    @Test
    fun everySessionGetsAUniqueToken() {
        val first = lease.tryAcquire(SyncSource.AUTOMATIC)!!
        lease.release(first)
        val second = lease.tryAcquire(SyncSource.AUTOMATIC)!!
        assertEquals(first.source, second.source)
        assertNotEquals(first, second)
    }

    @Test
    fun lateReleaseFromOlderSessionDoesNotReleaseNewerSessionOfSameSource() {
        val older = lease.tryAcquire(SyncSource.AUTOMATIC)!!
        now += 100L // the older session's lease expired without a release
        val newer = lease.tryAcquire(SyncSource.AUTOMATIC)!!

        assertFalse(lease.release(older))

        assertTrue(lease.isCurrent(newer))
        assertEquals(newer, lease.currentToken())
        assertTrue(lease.release(newer))
    }

    @Test
    fun acquireOrRenewSharesTheExistingTokenAndRenewsExpiry() {
        val receiverToken = lease.tryAcquire(SyncSource.AUTOMATIC)!!
        now += 60L
        val workerToken = lease.acquireOrRenew(SyncSource.AUTOMATIC)
        assertEquals(receiverToken, workerToken)
        now += 60L
        assertEquals(SyncSource.AUTOMATIC, lease.holder())
        assertNull(lease.acquireOrRenew(SyncSource.MANUAL))
    }

    @Test
    fun acquireOrRenewIssuesNewTokenWhenFree() {
        val token = lease.acquireOrRenew(SyncSource.AUTOMATIC)
        assertNotNull(token)
        assertTrue(lease.isCurrent(token!!))
    }

    @Test
    fun sourceLevelReleaseOnlyAffectsThatSource() {
        val manual = lease.tryAcquire(SyncSource.MANUAL)!!
        lease.releaseSource(SyncSource.AUTOMATIC)
        assertTrue(lease.isCurrent(manual))
        lease.releaseSource(SyncSource.MANUAL)
        assertNull(lease.holder())
    }
}
