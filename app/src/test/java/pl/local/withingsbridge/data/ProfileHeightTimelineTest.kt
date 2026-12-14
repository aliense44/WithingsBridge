package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileHeightTimelineTest {
    private val history = listOf(
        ProfileHeightChange("anna", 1_000, 165),
        ProfileHeightChange("anna", 5_000, 170),
    )

    @Test
    fun eventAtReturnsTheGenuineEventNotJustItsValue() {
        val first175 = ProfileHeightChange("anna", 1_000, 175, "first-175")
        val taller176 = ProfileHeightChange("anna", 2_000, 176, "middle-176")
        val restored175 = ProfileHeightChange("anna", 3_000, 175, "restored-175")
        val history = listOf(first175, taller176, restored175)

        assertEquals(first175, ProfileHeightTimeline.eventAt(history, 1_500))
        assertEquals(taller176, ProfileHeightTimeline.eventAt(history, 2_500))
        // Restoring 175 is a new historical event, not a reuse of first175.
        assertEquals(restored175, ProfileHeightTimeline.eventAt(history, 3_500))
        assertTrue(ProfileHeightTimeline.eventAt(history, 3_500)!!.eventId != first175.eventId)
    }

    @Test
    fun eventAtKeepsTheEventIdentityWhenTheProfileIsRenamed() {
        val event = ProfileHeightChange("anna", 1_000, 175, "stable-event")
        assertEquals("stable-event", ProfileHeightTimeline.eventAt(listOf(event.copy(profileName = "anna-renamed")), 2_000)!!.eventId)
    }

    @Test
    fun eventAtDoesNotInventAnEffectiveDateWithoutHistory() {
        assertNull(ProfileHeightTimeline.eventAt(emptyList(), 1_000))
        // A cleared height is a real event, but it carries no exportable height.
        val cleared = listOf(ProfileHeightChange("anna", 1_000, null, "cleared"))
        assertNull(ProfileHeightTimeline.eventAt(cleared, 2_000)!!.heightCm)
    }

    @Test
    fun eventAtUsesTheEarliestRealEventForAnOlderMeasurement() {
        val history = listOf(
            ProfileHeightChange("anna", 1_000, 175, "first"),
            ProfileHeightChange("anna", 2_000, 176, "second"),
        )
        val earliest = ProfileHeightTimeline.eventAt(history, 500)!!
        assertEquals("first", earliest.eventId)
        assertEquals(1_000L, earliest.effectiveFromMillis)
    }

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
