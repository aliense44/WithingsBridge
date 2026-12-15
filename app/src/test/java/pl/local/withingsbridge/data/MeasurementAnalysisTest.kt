package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue

class MeasurementAnalysisTest {
    @Test
    fun exposesOnlyMetricsPresentInRealMeasurementRows() {
        val records = listOf(row(1, 1_000, listOf(value(1, 80_000), value(8, 20_000))))
        val available = MeasurementAnalysis.availableMetrics(records)
        assertTrue(AnalysisMetric.WEIGHT in available)
        assertTrue(AnalysisMetric.FAT_MASS in available)
        assertFalse(AnalysisMetric.BMI in available)
        assertFalse(AnalysisMetric.HEART_RATE in available)
    }

    @Test
    fun bmiIsCalculatedOnlyWhenAValidProfileHeightExistsAndIsDerivedFromRecordedWeight() {
        val records = listOf(row(1, 1_000, listOf(value(1, 80_000))))
        assertFalse(AnalysisMetric.BMI in MeasurementAnalysis.availableMetrics(records))
        assertFalse(AnalysisMetric.BMI in MeasurementAnalysis.availableMetrics(records, 99))
        assertTrue(AnalysisMetric.BMI in MeasurementAnalysis.availableMetrics(records, 180))
        assertEquals(24.6913580247, MeasurementAnalysis.points(records, AnalysisMetric.BMI, 180).single().value, 1e-8)
    }

    @Test
    fun bmiUsesTheHeightValidAtEachMeasurementTimestamp() {
        val older = row(1, 1_000, listOf(value(1, 80_000)))
        val newer = row(2, 2_000, listOf(value(1, 80_000)))
        val heightAt: (Long) -> Int? = { at -> if (at < 1_500_000) 160 else 180 }

        val points = MeasurementAnalysis.points(listOf(older, newer), AnalysisMetric.BMI, heightAt)

        assertEquals(2, points.size)
        assertEquals(31.25, points[0].value, 1e-8)
        assertEquals(24.6913580247, points[1].value, 1e-8)
    }

    @Test
    fun profileHeightInputMustBeAWholeNumberInTheSupportedRange() {
        assertEquals(180, ProfileHeight.parse("180"))
        assertEquals(180, ProfileHeight.parse(" 180 "))
        assertNull(ProfileHeight.parse(""))
        assertNull(ProfileHeight.parse("99"))
        assertNull(ProfileHeight.parse("251"))
        assertNull(ProfileHeight.parse("180.5"))
    }

    @Test
    fun combinesSameWeighInRowsWithoutInventingValues() {
        val weight = row(10, 1_700_000_000, listOf(value(1, 82_000)), sourceUserId = 7)
        val heart = row(11, 1_700_000_000, listOf(value(11, 65)), sourceUserId = 7)
        val points = MeasurementAnalysis.points(listOf(weight, heart), AnalysisMetric.HEART_RATE)
        assertEquals(1, points.size)
        assertEquals(65.0, points.single().value, 0.0)
        assertEquals(1_700_000_000_000L, points.single().timestampMillis)
        assertEquals(MeasurementHistoryGrouper.group(listOf(weight, heart)).single().key, points.single().groupKey)
    }

    @Test
    fun pointsFromDifferentWeighInsKeepDifferentGroupKeysAndAreNotMerged() {
        val morning = row(31, 1_700_000_000, listOf(value(1, 80_000)), sourceUserId = 7)
        val evening = row(32, 1_700_003_600, listOf(value(1, 81_000)), sourceUserId = 7)
        val points = MeasurementAnalysis.points(listOf(morning, evening), AnalysisMetric.WEIGHT)
        assertEquals(2, points.size)
        assertEquals(2, points.mapNotNull { it.groupKey }.distinct().size)
        assertEquals(listOf(80.0, 81.0), points.map { it.value })
    }

    @Test
    fun trendPointsCarryTheMeasurementTimestampAndItsEstimatedFlag() {
        val measured = row(21, 1_700_000_000, listOf(value(1, 80_000)), sourceUserId = 7)
        val measuredPoint = MeasurementAnalysis.points(listOf(measured), AnalysisMetric.WEIGHT).single()
        assertEquals(1_700_000_000_000L, measuredPoint.timestampMillis)
        assertFalse(measuredPoint.timestampEstimated)

        val estimated = MeasurementMapper.toEntity(
            WppMeasurement(
                uid = 22,
                validUserIdCount = 1,
                userIds = listOf(7),
                attribution = 0,
                algorithm = 3,
                timestampSeconds = 0,
                values = listOf(value(1, 80_000)),
            ),
            receivedAtMillis = 1_900_000_000_000L,
        )
        val estimatedPoint = MeasurementAnalysis.points(listOf(estimated), AnalysisMetric.WEIGHT).single()
        assertEquals(1_900_000_000_000L, estimatedPoint.timestampMillis)
        assertTrue(estimatedPoint.timestampEstimated)
    }

    @Test
    fun rangeFiltersAreInclusiveAndAllKeepsTheWholeSeries() {
        val now = 2_000_000_000_000L
        val points = listOf(
            AnalysisPoint(now - 8L * 24 * 60 * 60 * 1000, 1.0),
            AnalysisPoint(now - 7L * 24 * 60 * 60 * 1000, 2.0),
            AnalysisPoint(now, 3.0),
            AnalysisPoint(now + 1, 4.0),
        )
        assertEquals(listOf(2.0, 3.0), MeasurementAnalysis.withinRange(points, AnalysisRange.DAYS_7, now).map { it.value })
        assertEquals(points, MeasurementAnalysis.withinRange(points, AnalysisRange.ALL, now))
    }

    @Test
    fun changeRequiresTwoActualDifferentPoints() {
        val first = AnalysisPoint(1, 70.0)
        val latest = AnalysisPoint(2, 72.5)
        assertEquals(2.5, MeasurementAnalysis.change(first, latest)!!, 0.0)
        assertNull(MeasurementAnalysis.change(first, first))
        assertNull(MeasurementAnalysis.change(null, latest))
    }

    private fun row(uid: Long, seconds: Long, values: List<WppValue>, sourceUserId: Long? = null): MeasurementEntity =
        MeasurementMapper.toEntity(
            WppMeasurement(
                uid = uid,
                validUserIdCount = if (sourceUserId == null) 0 else 1,
                userIds = sourceUserId?.let(::listOf).orEmpty(),
                attribution = 0,
                algorithm = 3,
                timestampSeconds = seconds,
                values = values,
            ),
        )

    private fun value(type: Int, rawValue: Int) = WppValue(type, rawValue, if (type == 11) 0 else -3)
}
