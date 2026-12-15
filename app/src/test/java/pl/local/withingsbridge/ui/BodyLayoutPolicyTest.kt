package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyLayoutPolicyTest {
    @Test
    fun sideColumnsRequireAtLeastFourCards() {
        assertFalse(BodyLayoutPolicy.useSideColumns(cardCount = 3, availableWidthDp = 420f, largeText = false))
        assertTrue(BodyLayoutPolicy.useSideColumns(cardCount = 4, availableWidthDp = 420f, largeText = false))
    }

    @Test
    fun sideColumnsRequireGenuinelySufficientWidth() {
        assertFalse(BodyLayoutPolicy.useSideColumns(cardCount = 4, availableWidthDp = 299f, largeText = false))
        assertTrue(BodyLayoutPolicy.useSideColumns(cardCount = 4, availableWidthDp = 300f, largeText = false))
    }

    @Test
    fun largeTextAlwaysUsesTheReadableFallback() {
        assertFalse(BodyLayoutPolicy.useSideColumns(cardCount = 6, availableWidthDp = 500f, largeText = true))
    }

    @Test
    fun fallbackGridAvoidsTwoNarrowColumns() {
        assertEquals(1, BodyLayoutPolicy.fallbackGridColumns(availableWidthDp = 279f, largeText = false))
        assertEquals(2, BodyLayoutPolicy.fallbackGridColumns(availableWidthDp = 280f, largeText = false))
        assertEquals(1, BodyLayoutPolicy.fallbackGridColumns(availableWidthDp = 500f, largeText = true))
    }
}
