package pl.local.withingsbridge.ble

import org.junit.Assert.assertEquals
import org.junit.Test

class WppStoredListCompletenessTest {
    @Test
    fun equalExpectedAndActualCountsMatch() {
        val result = WppStoredListCompleteness.classify(expectedCount = 8, actualCount = 8, objectCount = 51)

        assertEquals(WppStoredListCompletenessResult.MATCH, result.result)
        assertEquals(8, result.expectedCount)
        assertEquals(8, result.actualCount)
        assertEquals(51, result.objectCount)
        assertEquals("match", result.result.label)
    }

    @Test
    fun differentExpectedAndActualCountsAreMismatchOnly() {
        val result = WppStoredListCompleteness.classify(expectedCount = 9, actualCount = 8, objectCount = 49)

        assertEquals(WppStoredListCompletenessResult.MISMATCH, result.result)
        assertEquals(9, result.expectedCount)
        assertEquals(8, result.actualCount)
        assertEquals(49, result.objectCount)
        assertEquals("mismatch", result.result.label)
    }

    @Test
    fun missingOrNegativeExpectedCountIsUnknown() {
        val missing = WppStoredListCompleteness.classify(expectedCount = null, actualCount = 8, objectCount = 50)
        val negative = WppStoredListCompleteness.classify(expectedCount = -1, actualCount = 8, objectCount = 50)

        assertEquals(WppStoredListCompletenessResult.UNKNOWN, missing.result)
        assertEquals(WppStoredListCompletenessResult.UNKNOWN, negative.result)
        assertEquals(null, missing.expectedCount)
        assertEquals(-1, negative.expectedCount)
        assertEquals("unknown", missing.result.label)
        assertEquals("unknown", negative.result.label)
    }
}
