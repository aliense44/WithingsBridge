package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReferenceRangesTest {
    @Test
    fun bmiUsesTheCdcAdultCategoryBoundaries() {
        assertEquals(ReferenceCategory.LOW, ReferenceRanges.bmiCategory(18.49))
        assertEquals(ReferenceCategory.NORMAL, ReferenceRanges.bmiCategory(18.5))
        assertEquals(ReferenceCategory.NORMAL, ReferenceRanges.bmiCategory(24.99))
        assertEquals(ReferenceCategory.ABOVE, ReferenceRanges.bmiCategory(25.0))
        assertEquals(ReferenceCategory.ABOVE, ReferenceRanges.bmiCategory(29.99))
        assertEquals(ReferenceCategory.HIGH, ReferenceRanges.bmiCategory(30.0))
    }

    @Test
    fun bmiRowProducesARangeAndPosition() {
        val range = ReferenceRanges.forRows(listOf(DetailRow(DetailMetric.BMI, 27.4, ValueSource.CALCULATED)))!!
        assertEquals(DetailMetric.BMI, range.metric)
        assertEquals(18.5, range.normalLow, 0.0)
        assertEquals(25.0, range.normalHigh, 0.0)
        assertEquals(ReferenceCategory.ABOVE, range.category)
    }

    @Test
    fun otherMetricsDoNotGetInventedRanges() {
        assertNull(
            ReferenceRanges.forRows(
                listOf(
                    DetailRow(DetailMetric.WEIGHT, 80.0, ValueSource.SCALE),
                    DetailRow(DetailMetric.BODY_FAT, 22.0, ValueSource.SCALE),
                    DetailRow(DetailMetric.BMR, 1_700.0, ValueSource.SCALE),
                ),
            ),
        )
        assertNull(ReferenceRanges.forRows(emptyList()))
    }

    @Test
    fun documentedSourceIsTheCdcAdultBmiPage() {
        assertEquals("https://www.cdc.gov/bmi/adult-calculator/bmi-categories.html", ReferenceRanges.BMI_SOURCE_URL)
    }
}
