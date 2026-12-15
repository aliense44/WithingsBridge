package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import pl.local.withingsbridge.data.AnalysisRange

class TrendChartContextKeyTest {
    @Test
    fun rangeChangeInvalidatesChartEvenWhenThePointListIsUnchanged() {
        val thirtyDays = TrendChartContextKey("all", "WEIGHT", AnalysisRange.DAYS_30)
        val sevenDays = thirtyDays.copy(range = AnalysisRange.DAYS_7)

        // The point list may be structurally identical when all readings already fall within seven days.
        assertNotEquals(thirtyDays, sevenDays)
        assertEquals(thirtyDays.profileKey, sevenDays.profileKey)
        assertEquals(thirtyDays.metricName, sevenDays.metricName)
    }

    @Test
    fun metricAndProfileChangesAlsoInvalidateChartIdentity() {
        val initial = TrendChartContextKey("profile:Example", "WEIGHT", AnalysisRange.DAYS_7)

        assertNotEquals(initial, initial.copy(metricName = "BODY_FAT"))
        assertNotEquals(initial, initial.copy(profileKey = "profile:All"))
    }
}
