package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue

class WppProfileAssignmentTest {
    @Test
    fun mapsSingleKnownSourceIdToLocalProfileWithoutGrantingExportConsent() {
        val result = WppProfileAssignment.applyToNewRecord(record(userCount = 1, userIds = listOf(305L)), "User 1")

        assertEquals(305L, result.sourceUserId)
        assertEquals("User 1", result.manualProfile)
        assertEquals("WPP_MAP", result.profileAssignmentSource)
        assertEquals("BRAK_ZGODY", result.exportStatus)
        assertFalse(result.exportApproved)
    }

    @Test
    fun profileConsentIsAppliedOnlyToNewMappedRows() {
        val result = WppProfileAssignment.applyToNewRecord(
            record(userCount = 1, userIds = listOf(305L)),
            "User 2",
            profileExportConsent = true,
        )

        assertEquals("User 2", result.manualProfile)
        assertTrue(result.exportApproved)
        assertEquals("OCZEKUJE", result.exportStatus)
    }

    @Test
    fun unknownIdRemainsUnassignedEvenWhenWeightIsPresent() {
        val result = WppProfileAssignment.applyToNewRecord(record(userCount = 1, userIds = listOf(999L)), null)

        assertEquals(72.5, result.weightKg!!, 0.00001)
        assertNull(result.manualProfile)
        assertEquals("NIEPRZYPISANY", result.exportStatus)
        assertEquals("unmapped_user_id", WppProfileAssignment.unmatchedReason(result, null))
    }

    @Test
    fun guestsAreNeverAutomaticallyMapped() {
        val guest = record(userCount = 0, userIds = emptyList(), attribution = 1)
        val result = WppProfileAssignment.applyToNewRecord(guest, "User 1")

        assertTrue(result.guest)
        assertNull(result.sourceUserId)
        assertNull(result.manualProfile)
        assertEquals("ambiguous_attribution", WppProfileAssignment.unmatchedReason(result, "User 1"))
    }

    @Test
    fun missingOrAmbiguousIdsStayUnassigned() {
        val missing = record(userCount = 0, userIds = emptyList())
        val ambiguous = record(userCount = 2, userIds = listOf(305L, 306L, 999L))

        assertNull(WppProfileAssignment.applyToNewRecord(missing, "User 1").manualProfile)
        assertEquals("no_unique_user_id", WppProfileAssignment.unmatchedReason(missing, "User 1"))
        assertNull(WppProfileAssignment.applyToNewRecord(ambiguous, "User 1").manualProfile)
        assertEquals("ambiguous_user_ids", WppProfileAssignment.unmatchedReason(ambiguous, "User 1"))
    }

    @Test
    fun resynchronizationRefreshesWppFieldsButPreservesExistingAssignmentAndExportApproval() {
        val existing = WppProfileAssignment.applyToNewRecord(record(userCount = 1, userIds = listOf(305L)), "User 1")
            .copy(exportApproved = true, exportStatus = "WYEKSPORTOWANO", exportError = null)
        val repeated = record(uid = 99L, userCount = 1, userIds = listOf(305L))
        val merged = WppProfileAssignment.refreshProtocolMetadata(existing, repeated)

        assertEquals("User 1", merged.manualProfile)
        assertEquals("WPP_MAP", merged.profileAssignmentSource)
        assertTrue(merged.exportApproved)
        assertEquals("WYEKSPORTOWANO", merged.exportStatus)
        assertEquals(99L, merged.measurementUid)
    }

    @Test
    fun duplicateIdentityIgnoresUnstableScaleAndUserIds() {
        val first = record(uid = 1L, userCount = 1, userIds = listOf(305L))
        val repeated = record(uid = 88L, userCount = 1, userIds = listOf(999L))

        assertEquals(first.id, repeated.id)
    }

    private fun record(
        uid: Long = 1L,
        userCount: Int,
        userIds: List<Long>,
        attribution: Int = 0,
    ): MeasurementEntity = MeasurementMapper.toEntity(
        WppMeasurement(
            uid = uid,
            validUserIdCount = userCount,
            userIds = userIds,
            attribution = attribution,
            algorithm = 3,
            timestampSeconds = 1_700_000_123L,
            values = listOf(WppValue(type = 1, rawValue = 72_500, exponent = -3)),
        ),
    )
}
