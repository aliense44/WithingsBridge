package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetricIndicatorTest {
    @Test
    fun bmiMarkerUsesTheActualValueAndClampsOnlyAtTheEdges() {
        val inside = MetricIndicatorLogic.forRow(
            DetailRow(DetailMetric.BMI, 22.0, ValueSource.CALCULATED),
            emptyList(),
            hasSelectedProfile = false,
        ) as MetricIndicator.Medical
        assertEquals(22.0, inside.range.value, 0.0)
        assertEquals(
            ((22.0 - ReferenceRanges.BMI_SCALE_LOW) / (ReferenceRanges.BMI_SCALE_HIGH - ReferenceRanges.BMI_SCALE_LOW)).toFloat(),
            MetricIndicatorLogic.fraction(
                inside.range.value,
                inside.range.scaleLow,
                inside.range.scaleHigh,
            ),
            1e-6f,
        )

        val below = MetricIndicatorLogic.forRow(
            DetailRow(DetailMetric.BMI, 10.0, ValueSource.CALCULATED),
            emptyList(),
            hasSelectedProfile = false,
        ) as MetricIndicator.Medical
        assertEquals(0f, MetricIndicatorLogic.fraction(below.range.value, below.range.scaleLow, below.range.scaleHigh), 0f)
        assertEquals(ReferenceCategory.LOW, below.range.category)

        val above = MetricIndicatorLogic.forRow(
            DetailRow(DetailMetric.BMI, 50.0, ValueSource.CALCULATED),
            emptyList(),
            hasSelectedProfile = false,
        ) as MetricIndicator.Medical
        assertEquals(1f, MetricIndicatorLogic.fraction(above.range.value, above.range.scaleLow, above.range.scaleHigh), 0f)
        assertEquals(ReferenceCategory.HIGH, above.range.category)
    }

    @Test
    fun bmiBoundaryValuesKeepTheExistingCategories() {
        assertEquals(
            ReferenceCategory.LOW,
            (MetricIndicatorLogic.forRow(DetailRow(DetailMetric.BMI, 18.49, ValueSource.CALCULATED), emptyList(), false) as MetricIndicator.Medical).range.category,
        )
        assertEquals(
            ReferenceCategory.NORMAL,
            (MetricIndicatorLogic.forRow(DetailRow(DetailMetric.BMI, 18.5, ValueSource.CALCULATED), emptyList(), false) as MetricIndicator.Medical).range.category,
        )
        assertEquals(
            ReferenceCategory.NORMAL,
            (MetricIndicatorLogic.forRow(DetailRow(DetailMetric.BMI, 24.99, ValueSource.CALCULATED), emptyList(), false) as MetricIndicator.Medical).range.category,
        )
        assertEquals(
            ReferenceCategory.ABOVE,
            (MetricIndicatorLogic.forRow(DetailRow(DetailMetric.BMI, 25.0, ValueSource.CALCULATED), emptyList(), false) as MetricIndicator.Medical).range.category,
        )
        assertEquals(
            ReferenceCategory.HIGH,
            (MetricIndicatorLogic.forRow(DetailRow(DetailMetric.BMI, 30.0, ValueSource.CALCULATED), emptyList(), false) as MetricIndicator.Medical).range.category,
        )
    }

    @Test
    fun invalidOrMissingValuesDoNotProduceABar() {
        val missing = MetricIndicatorLogic.forRow(
            DetailRow(DetailMetric.WEIGHT, Double.NaN, ValueSource.SCALE),
            emptyList(),
            hasSelectedProfile = true,
        )
        assertEquals(MetricIndicator.Reason.NO_RELIABLE_DATA, (missing as MetricIndicator.Unavailable).reason)

        assertEquals(0.5f, MetricIndicatorLogic.fraction(80.0, 80.0, 80.0), 0f)
        assertEquals(0.5f, MetricIndicatorLogic.fraction(80.0, 90.0, 70.0), 0f)
        assertEquals(0.5f, MetricIndicatorLogic.fraction(Double.NaN, 70.0, 80.0), 0f)
    }

    @Test
    fun personalHistoryNeedsAtLeastThreeMeasurements() {
        val history = listOf(
            DetailRow(DetailMetric.WEIGHT, 70.0, ValueSource.SCALE),
            DetailRow(DetailMetric.WEIGHT, 71.0, ValueSource.SCALE),
        )
        val insufficient = MetricIndicatorLogic.forRow(
            DetailRow(DetailMetric.WEIGHT, 72.0, ValueSource.SCALE),
            history,
            hasSelectedProfile = true,
        )
        assertEquals(MetricIndicator.Reason.INSUFFICIENT_HISTORY, (insufficient as MetricIndicator.Unavailable).reason)

        val enough = MetricIndicatorLogic.forRow(
            DetailRow(DetailMetric.WEIGHT, 72.0, ValueSource.SCALE),
            history + DetailRow(DetailMetric.WEIGHT, 72.0, ValueSource.SCALE),
            hasSelectedProfile = true,
        ) as MetricIndicator.Personal
        assertEquals(70.0, enough.minimum, 0.0)
        assertEquals(72.0, enough.maximum, 0.0)
    }

    @Test
    fun personalHistoryHasNoHealthCategoryAndHandlesEqualBounds() {
        val history = listOf(
            DetailRow(DetailMetric.BODY_FAT, 20.0, ValueSource.SCALE),
            DetailRow(DetailMetric.BODY_FAT, 20.0, ValueSource.SCALE),
            DetailRow(DetailMetric.BODY_FAT, 20.0, ValueSource.SCALE),
        )
        val personal = MetricIndicatorLogic.forRow(
            DetailRow(DetailMetric.BODY_FAT, 20.0, ValueSource.SCALE),
            history,
            hasSelectedProfile = true,
        ) as MetricIndicator.Personal
        assertEquals(20.0, personal.minimum, 0.0)
        assertEquals(20.0, personal.maximum, 0.0)
        assertEquals(0.5f, MetricIndicatorLogic.fraction(personal.value, personal.minimum, personal.maximum), 0f)
        assertTrue(personal.maximum == personal.minimum)
    }

    @Test
    fun personalHistoryIsNotUsedWithoutASelectedLocalProfile() {
        val history = List(3) { DetailRow(DetailMetric.HEART_RATE, 60.0 + it, ValueSource.SCALE) }
        val unavailable = MetricIndicatorLogic.forRow(
            DetailRow(DetailMetric.HEART_RATE, 62.0, ValueSource.SCALE),
            history,
            hasSelectedProfile = false,
        )
        assertEquals(MetricIndicator.Reason.NO_PROFILE, (unavailable as MetricIndicator.Unavailable).reason)
    }
}
