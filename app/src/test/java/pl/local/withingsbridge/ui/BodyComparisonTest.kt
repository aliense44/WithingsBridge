package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue
import pl.local.withingsbridge.data.AnalysisMetric
import pl.local.withingsbridge.data.AnalysisPoint
import pl.local.withingsbridge.data.MeasurementMapper

class BodyComparisonTest {
    private val previous = AnalysisPoint(timestampMillis = 1_000L, value = 31.4, groupKey = "previous")
    private val current = AnalysisPoint(timestampMillis = 2_000L, value = 30.8, groupKey = "current")

    @Test
    fun comparesWithTheLatestEarlierPointOfTheSameMetric() {
        val comparison = BodyComparisonLogic.compare(
            currentValue = current.value,
            previous = BodyComparisonLogic.previous(listOf(previous, current), current.groupKey),
            unit = BodyDeltaUnit.PERCENTAGE_POINTS,
        )

        assertEquals(31.4, comparison?.previousValue ?: 0.0, 0.0001)
        assertEquals(-0.6, comparison?.difference ?: 0.0, 0.0001)
        assertEquals(BodyDeltaUnit.PERCENTAGE_POINTS, comparison?.unit)
    }

    @Test
    fun missingPreviousMeasurementIsNotAnInventedZero() {
        assertNull(BodyComparisonLogic.previous(listOf(current), current.groupKey))
        assertNull(BodyComparisonLogic.compare(current.value, null, BodyDeltaUnit.KILOGRAMS))
    }

    @Test
    fun aDifferenceThatRoundsAwayIsNoChange() {
        assertTrue(BodyComparisonLogic.isUnchanged(0.004))
        assertFalse(BodyComparisonLogic.isUnchanged(0.006))
    }

    @Test
    fun everyBodyMetricHasTheRequiredDeltaUnit() {
        assertEquals(BodyDeltaUnit.PERCENTAGE_POINTS, BodyCardMetric.FAT.deltaUnit)
        assertEquals(BodyDeltaUnit.KILOGRAMS, BodyCardMetric.LEAN.deltaUnit)
        assertEquals(BodyDeltaUnit.KILOGRAMS, BodyCardMetric.MUSCLE.deltaUnit)
        assertEquals(BodyDeltaUnit.KILOGRAMS, BodyCardMetric.WATER.deltaUnit)
        assertEquals(BodyDeltaUnit.KILOGRAMS, BodyCardMetric.BONE.deltaUnit)
        assertEquals(BodyDeltaUnit.NONE, BodyCardMetric.BMI.deltaUnit)
        assertEquals(AnalysisMetric.BMI, BodyCardMetric.BMI.analysisMetric)
    }

    @Test
    fun everyBodyCardReadsItsOwnAnalysisMetricAndBodySelection() {
        assertEquals(AnalysisMetric.BODY_FAT, BodyCardMetric.FAT.analysisMetric)
        assertEquals(AnalysisMetric.LEAN_MASS, BodyCardMetric.LEAN.analysisMetric)
        assertEquals(AnalysisMetric.MUSCLE_MASS, BodyCardMetric.MUSCLE.analysisMetric)
        assertEquals(AnalysisMetric.WATER_MASS, BodyCardMetric.WATER.analysisMetric)
        assertEquals(AnalysisMetric.BONE_MASS, BodyCardMetric.BONE.analysisMetric)
        assertEquals(BodyMetric.FAT, BodyCardMetric.FAT.bodyMetric)
        assertEquals(BodyMetric.LEAN, BodyCardMetric.LEAN.bodyMetric)
        assertNull(BodyCardMetric.MUSCLE.bodyMetric)
        assertEquals(BodyMetric.WATER, BodyCardMetric.WATER.bodyMetric)
        assertEquals(BodyMetric.BONE, BodyCardMetric.BONE.bodyMetric)
        assertNull(BodyCardMetric.BMI.bodyMetric)
    }

    @Test
    fun comparisonUsesOnlyTheSelectedProfilesRecords() {
        val records = listOf(
            record(id = "a-old", timestamp = 1_000L, profile = "A", bodyFat = 31.4),
            record(id = "a-current", timestamp = 2_000L, profile = "A", bodyFat = 30.8),
            record(id = "b-between", timestamp = 1_500L, profile = "B", bodyFat = 44.0),
        )
        val selected = ProfileSelectionLogic.filter(records, ProfileSelection.Named("A"))
        val currentKey = "a-current"

        val previous = BodyComparisonLogic.previousFor(selected, currentKey, BodyCardMetric.FAT) { null }

        assertEquals(31.4, previous?.value ?: 0.0, 0.0001)
        assertEquals("a-old", previous?.groupKey)
    }

    private fun record(id: String, timestamp: Long, profile: String, bodyFat: Double) =
        MeasurementMapper.toEntity(
            WppMeasurement(
                uid = timestamp,
                validUserIdCount = 1,
                userIds = listOf(7L),
                attribution = 0,
                algorithm = 3,
                timestampSeconds = timestamp / 1_000L,
                values = listOf(WppValue(1, 80_000, -3)),
            ),
        ).copy(
            id = id,
            measuredAtMillis = timestamp,
            timestampEstimated = true,
            manualProfile = profile,
            bodyFatPercent = bodyFat,
            bodyFatPercentDerived = false,
        )
}
