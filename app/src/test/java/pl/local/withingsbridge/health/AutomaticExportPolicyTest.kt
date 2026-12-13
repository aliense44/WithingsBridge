package pl.local.withingsbridge.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementMapper

class AutomaticExportPolicyTest {
    @Test
    fun everyWeighInExportsAllDistinctWeighInsWithoutSkippingRoomRows() {
        val rows = listOf(weight(0), weight(4), weight(8))
        val before = rows.map { it.exportStatus }

        val plan = AutomaticExportPolicy.plan(rows, RepeatedWeighInPolicy.EVERY_WEIGH_IN, 10 * MINUTE)

        assertEquals(3, plan.groupsToExport.size)
        assertTrue(plan.recordsSkippedByPolicy.isEmpty())
        assertEquals(before, rows.map { it.exportStatus })
    }

    @Test
    fun latestPolicyKeepsEverySourceRowOfTheNewestExactWeighIn() {
        val first = weight(0)
        val second = weight(4)
        val lastWeight = weight(8)
        val lastHeartRate = heartRate(8)

        val plan = AutomaticExportPolicy.plan(
            listOf(first, second, lastWeight, lastHeartRate),
            RepeatedWeighInPolicy.LATEST_IN_WINDOW,
            10 * MINUTE,
        )

        assertEquals(1, plan.groupsToExport.size)
        assertEquals(setOf(lastWeight.id, lastHeartRate.id), plan.groupsToExport.single().map { it.id }.toSet())
        assertEquals(setOf(first.id, second.id), plan.recordsSkippedByPolicy.map { it.id }.toSet())
        assertEquals("OCZEKUJE", first.exportStatus)
        assertEquals("OCZEKUJE", second.exportStatus)
    }

    @Test
    fun aGapLongerThanWindowStartsANewSeries() {
        val plan = AutomaticExportPolicy.plan(
            listOf(weight(0), weight(12), weight(13)),
            RepeatedWeighInPolicy.LATEST_IN_WINDOW,
            10 * MINUTE,
        )

        assertEquals(2, plan.groupsToExport.size)
        assertEquals(listOf(weight(0).id), plan.groupsToExport.first().map { it.id })
        assertEquals(listOf(weight(13).id), plan.groupsToExport.last().map { it.id })
        assertEquals(listOf(weight(12).id), plan.recordsSkippedByPolicy.map { it.id })
    }

    @Test
    fun policyNeverSelectsGuestsAmbiguousOrUnmappedRows() {
        val guest = weight(0).copy(guest = true, attribution = 1)
        val ambiguous = weight(1).copy(validUserIdCount = 2)
        val unmapped = weight(2).copy(manualProfile = null, profileAssignmentSource = null)
        val estimated = weight(3).copy(timestampEstimated = true)

        val plan = AutomaticExportPolicy.plan(
            listOf(guest, ambiguous, unmapped, estimated),
            RepeatedWeighInPolicy.EVERY_WEIGH_IN,
            10 * MINUTE,
        )

        assertTrue(plan.groupsToExport.isEmpty())
        assertTrue(plan.recordsSkippedByPolicy.isEmpty())
    }

    @Test
    fun sourceIdAndProfileRemainPartOfTheWeighInIdentity() {
        val rows = listOf(
            weight(0, userId = 7, profile = "User 1"),
            weight(4, userId = 8, profile = "User 1"),
            weight(8, userId = 7, profile = "User 2"),
        )

        val plan = AutomaticExportPolicy.plan(rows, RepeatedWeighInPolicy.LATEST_IN_WINDOW, 10 * MINUTE)

        assertEquals(3, plan.groupsToExport.size)
        assertTrue(plan.recordsSkippedByPolicy.isEmpty())
    }

    @Test
    fun duplicateWeightRowsAtSameInstantRemainPendingAsAmbiguous() {
        val first = weight(0).copy(id = "duplicate-a")
        val second = weight(0).copy(id = "duplicate-b")

        val plan = AutomaticExportPolicy.plan(
            listOf(first, second),
            RepeatedWeighInPolicy.LATEST_IN_WINDOW,
            10 * MINUTE,
        )

        assertTrue(plan.groupsToExport.isEmpty())
        assertTrue(plan.recordsSkippedByPolicy.isEmpty())
        assertEquals("OCZEKUJE", first.exportStatus)
        assertEquals("OCZEKUJE", second.exportStatus)
    }

    private fun weight(minutes: Long, userId: Long = 7, profile: String? = "User 1") = row(
        minutes = minutes,
        userId = userId,
        profile = profile,
        type = 1,
        rawValue = 80_000 - (minutes * 10).toInt(),
    )

    private fun heartRate(minutes: Long, userId: Long = 7, profile: String? = "User 1") = row(
        minutes = minutes,
        userId = userId,
        profile = profile,
        type = 11,
        rawValue = 70 + minutes.toInt(),
    )

    private fun row(minutes: Long, userId: Long?, profile: String?, type: Int, rawValue: Int): MeasurementEntity {
        val source = MeasurementMapper.toEntity(
            WppMeasurement(
                uid = (minutes + type).toLong(),
                validUserIdCount = if (userId == null) 0 else 1,
                userIds = userId?.let(::listOf).orEmpty(),
                attribution = 0,
                algorithm = 3,
                timestampSeconds = BASE_SECONDS + minutes * 60,
                values = listOf(WppValue(type, rawValue, if (type == 11) 0 else -3)),
            ),
        )
        return source.copy(
            manualProfile = profile,
            profileAssignmentSource = profile?.let { "WPP_MAP" },
            exportApproved = true,
            exportStatus = "OCZEKUJE",
        )
    }

    private companion object {
        const val BASE_SECONDS = 1_800_000_000L
        const val MINUTE = 60_000L
    }
}
