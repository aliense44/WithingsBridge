package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileHeightTimelineTest {
    private val history = listOf(
        ProfileHeightChange("anna", 1_000, 165),
        ProfileHeightChange("anna", 5_000, 170),
    )

    @Test
    fun usesTheLastChangeAtOrBeforeTheMeasurement() {
        assertEquals(165, ProfileHeightTimeline.heightAt(history, 180, 1_000))
        assertEquals(165, ProfileHeightTimeline.heightAt(history, 180, 4_999))
        assertEquals(170, ProfileHeightTimeline.heightAt(history, 180, 5_000))
        assertEquals(170, ProfileHeightTimeline.heightAt(history, 180, 9_000))
    }

    @Test
    fun clearingTheHeightStopsItApplyingToLaterMeasurements() {
        val cleared = history + ProfileHeightChange("anna", 7_000, null)
        assertEquals(170, ProfileHeightTimeline.heightAt(cleared, 180, 6_999))
        assertNull(ProfileHeightTimeline.heightAt(cleared, 180, 7_000))
        assertNull(ProfileHeightTimeline.heightAt(cleared, 180, 9_000))
    }

    @Test
    fun measurementOlderThanEveryChangeUsesTheEarliestKnownHeight() {
        assertEquals(165, ProfileHeightTimeline.heightAt(history, 180, 500))
    }

    @Test
    fun fallsBackToTheCurrentProfileHeightWithoutHistory() {
        assertEquals(180, ProfileHeightTimeline.heightAt(emptyList(), 180, 1_000))
        assertNull(ProfileHeightTimeline.heightAt(emptyList(), null, 1_000))
    }

    @Test
    fun resolverSelectsTheProfileIgnoringCase() {
        val resolver = ProfileHeightTimeline.resolver(history, "ANNA", 180)
        assertEquals(165, resolver(1_000))
        assertEquals(170, resolver(5_000))
    }

    @Test
    fun resolverWithoutAProfileReturnsNoHeightRatherThanBorrowingAnotherProfile() {
        val resolver = ProfileHeightTimeline.resolver(history, null, 180)
        assertNull(resolver(5_000))
    }
}
