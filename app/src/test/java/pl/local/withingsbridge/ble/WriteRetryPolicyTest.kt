package pl.local.withingsbridge.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WriteRetryPolicyTest {
    @Test
    fun busyAndLegacyFailureAreRetriedUpToTheLimit() {
        assertTrue(WriteRetryPolicy.shouldRetry(201, 0))
        assertTrue(WriteRetryPolicy.shouldRetry(257, WriteRetryPolicy.MAX_ATTEMPTS - 1))
        assertFalse(WriteRetryPolicy.shouldRetry(201, WriteRetryPolicy.MAX_ATTEMPTS))
    }

    @Test
    fun otherStatusesFailImmediately() {
        assertFalse(WriteRetryPolicy.shouldRetry(2, 0))
        assertFalse(WriteRetryPolicy.shouldRetry(0, 0))
    }

    @Test
    fun backoffGrowsLinearly() {
        assertEquals(40L, WriteRetryPolicy.delayMillis(0))
        assertEquals(80L, WriteRetryPolicy.delayMillis(1))
    }
}
