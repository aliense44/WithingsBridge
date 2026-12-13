package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue

class MeasurementHistoryGrouperTest {
    @Test
    fun groupsWeightAndHeartRateRowsWithExactTimestampAndSameWppUser() {
        val weight = row(uid = 11, seconds = 1_800_000_000, userId = 50569271, values = listOf(value(1, 87_700)))
        val heart = row(uid = 12, seconds = 1_800_000_000, userId = 50569271, values = listOf(value(11, 80)))

        val groups = MeasurementHistoryGrouper.group(listOf(weight, heart))

        assertEquals(1, groups.size)
        assertEquals(2, groups.single().records.size)
        assertTrue(groups.single().isCombinedWeighIn)
        assertEquals(weight.id, groups.single().primary.id)
    }

    @Test
    fun doesNotGroupRowsOnlyBecauseTheyAreInTheSameMinute() {
        val weight = row(uid = 11, seconds = 1_800_000_000, userId = 9, values = listOf(value(1, 87_700)))
        val heart = row(uid = 12, seconds = 1_800_000_001, userId = 9, values = listOf(value(11, 80)))

        assertEquals(2, MeasurementHistoryGrouper.group(listOf(weight, heart)).size)
    }

    @Test
    fun keepsIndependentWeightRowsSeparateEvenWhenHeartRateHasSameTimeAndProfile() {
        val firstWeight = row(uid = 11, seconds = 1_800_000_000, userId = 9, values = listOf(value(1, 87_700)))
        val secondWeight = row(uid = 12, seconds = 1_800_000_000, userId = 9, values = listOf(value(1, 87_600)))
        val heart = row(uid = 13, seconds = 1_800_000_000, userId = 9, values = listOf(value(11, 80)))

        val groups = MeasurementHistoryGrouper.group(listOf(firstWeight, secondWeight, heart))

        assertEquals(3, groups.size)
        assertTrue(groups.none { it.isCombinedWeighIn })
    }

    @Test
    fun leavesRowsSeparateWhenTheyDoNotHaveOneUnambiguousWppUserId() {
        val weight = row(uid = 11, seconds = 1_800_000_000, userId = null, values = listOf(value(1, 87_700)))
        val heart = row(uid = 12, seconds = 1_800_000_000, userId = null, values = listOf(value(11, 80)))

        assertEquals(2, MeasurementHistoryGrouper.group(listOf(weight, heart)).size)
    }

    @Test
    fun leavesGuestRowsSeparate() {
        val weight = row(uid = 11, seconds = 1_800_000_000, userId = 9, attribution = 1, values = listOf(value(1, 87_700)))
        val heart = row(uid = 12, seconds = 1_800_000_000, userId = 9, attribution = 1, values = listOf(value(11, 80)))

        val groups = MeasurementHistoryGrouper.group(listOf(weight, heart))

        assertEquals(2, groups.size)
        assertFalse(groups.any { it.isCombinedWeighIn })
    }

    @Test
    fun leavesRowsWithOverlappingSourceMetricsSeparateAndDoesNotMutateRoomEntities() {
        val weight = row(uid = 11, seconds = 1_800_000_000, userId = 9, values = listOf(value(1, 87_700)))
        val secondWeightAndHeart = row(
            uid = 12,
            seconds = 1_800_000_000,
            userId = 9,
            values = listOf(value(1, 87_700), value(11, 80)),
        )
        val before = listOf(weight.id, secondWeightAndHeart.id)

        val groups = MeasurementHistoryGrouper.group(listOf(weight, secondWeightAndHeart))

        assertEquals(2, groups.size)
        assertEquals(before, listOf(weight.id, secondWeightAndHeart.id))
        assertTrue(groups.all { it.records.size == 1 })
    }

    private fun row(
        uid: Long,
        seconds: Long,
        userId: Long?,
        attribution: Int = 0,
        values: List<WppValue>,
    ): MeasurementEntity = MeasurementMapper.toEntity(
        WppMeasurement(
            uid = uid,
            validUserIdCount = if (userId == null) 0 else 1,
            userIds = userId?.let(::listOf).orEmpty(),
            attribution = attribution,
            algorithm = 3,
            timestampSeconds = seconds,
            values = values,
        ),
    )

    private fun value(type: Int, raw: Int) = WppValue(type, raw, if (type == 11) 0 else -3)
}
