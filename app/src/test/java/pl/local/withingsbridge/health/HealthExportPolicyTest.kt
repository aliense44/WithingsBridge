package pl.local.withingsbridge.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.data.MeasurementEntity

class HealthExportPolicyTest {
    @Test
    fun missingPermissionForOneTypeDoesNotBlockOtherGrantedTypes() {
        val entries = (1..7).map { PermissionBoundRecord("write$it", it) }
        val granted = entries.map { it.permission }.filterNot { it == "write4" }.toSet()

        val result = HealthExportPolicy.select(entries, granted)

        assertEquals(listOf(1, 2, 3, 5, 6, 7), result.permitted)
        assertEquals(setOf("write4"), result.missingPermissions)
        assertEquals(7, result.supportedRecordCount)
    }

    @Test
    fun noGrantsKeepsAllSupportedTypesWaitingIndependently() {
        val records = listOf(
            PermissionBoundRecord("weight", "weight-record"),
            PermissionBoundRecord("heart", "heart-record"),
        )

        val result = HealthExportPolicy.select(records, emptySet())

        assertEquals(emptyList<String>(), result.permitted)
        assertEquals(setOf("weight", "heart"), result.missingPermissions)
        assertEquals(2, result.supportedRecordCount)
    }

    @Test
    fun unsupportedMeasurementProducesNoHealthConnectRecords() {
        val result = HealthExportPolicy.select(emptyList<PermissionBoundRecord<String>>(), setOf("weight"))

        assertEquals(emptyList<String>(), result.permitted)
        assertEquals(emptySet<String>(), result.missingPermissions)
        assertEquals(0, result.supportedRecordCount)
    }

    @Test
    fun onlyAssignedNonGuestMeasurementsWithExplicitConsentAreEligible() {
        assertFalse(HealthExportPolicy.isEligible(measurement(profile = null, approved = true)))
        assertFalse(HealthExportPolicy.isEligible(measurement(profile = "User 1", approved = false)))
        assertFalse(HealthExportPolicy.isEligible(measurement(profile = "User 1", approved = true, guest = true)))
        assertTrue(HealthExportPolicy.isEligible(measurement(profile = "User 1", approved = true)))
    }

    @Test
    fun alreadyExportedRowsRequireTheExplicitHistoricalBackfillAction() {
        val exported = measurement(profile = "User 1", approved = true).copy(
            exportStatus = "WYEKSPORTOWANO",
            exportMappingVersion = 1,
        )
        assertFalse(HealthExportPolicy.isEligible(exported))
        // The explicit backfill sets the status back to pending; the same row then becomes eligible.
        assertTrue(HealthExportPolicy.isEligible(exported.copy(exportStatus = "OCZEKUJE")))
    }

    @Test
    fun healthConnectStatusChangesOnlyAfterCompleteConfirmation() {
        assertEquals(
            "OCZEKUJE",
            HealthExportPolicy.disposition(6, 7, setOf("write4")).status,
        )
        val complete = HealthExportPolicy.disposition(7, 7, emptySet())
        assertEquals("WYEKSPORTOWANO", complete.status)
        assertTrue(complete.complete)
        assertEquals("NIEOBSŁUGIWANY", HealthExportPolicy.disposition(0, 0, emptySet()).status)
    }

    @Test
    fun failedWriteCanBeRetriedWithoutMarkingItExported() {
        val failure = HealthExportPolicy.writeFailureDisposition()
        assertEquals("BŁĄD", failure.status)
        assertFalse(failure.complete)
    }

    private fun measurement(
        profile: String? = null,
        approved: Boolean = false,
        guest: Boolean = false,
    ) = MeasurementEntity(
        id = "id",
        measurementUid = 1,
        measuredAtMillis = 1_700_000_000_000L,
        timestampEstimated = false,
        validUserIdCount = 1,
        scaleUserIds = "1",
        sourceUserId = 1,
        profileAssignmentSource = profile?.let { "WPP_MAP" },
        attribution = if (guest) 1 else 0,
        guest = guest,
        manualProfile = profile,
        exportApproved = approved,
        weightKg = 70.0,
        fatMassKg = null,
        bodyFatPercent = null,
        bodyFatPercentDerived = false,
        leanMassKg = null,
        leanMassDerived = false,
        muscleMassKg = null,
        boneMassKg = null,
        waterMassKg = null,
        visceralFatIndex = null,
        vascularAgeYears = null,
        basalMetabolicKcalPerDay = null,
        metabolicAgeYears = null,
        heartRateBpm = null,
        algorithm = null,
        rawValues = "",
        exportStatus = "OCZEKUJE",
        exportError = null,
    )
}
