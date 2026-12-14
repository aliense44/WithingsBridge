package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.data.AnalysisPoint
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class TrendTooltipTest {
    private val warsaw = ZoneId.of("Europe/Warsaw")
    private val english = Locale.US
    private val firstMillis = ZonedDateTime.of(2026, 12, 14, 7, 35, 0, 0, warsaw).toInstant().toEpochMilli()
    private val secondMillis = ZonedDateTime.of(2026, 12, 15, 8, 10, 0, 0, warsaw).toInstant().toEpochMilli()

    @Test
    fun tooltipShowsValueDateAndMeasurementTimeInThePhoneZone() {
        val lines = trendTooltipLines(AnalysisPoint(firstMillis, 86.8), "kg", warsaw, english)

        assertTrue(lines.valueLine.endsWith(" kg"))
        assertEquals(formatDateLocal(firstMillis, warsaw, english), lines.dateLine)
        assertEquals("7:35 AM", lines.timeLine)
        assertEquals(3, lines.text.lines().size)
    }

    @Test
    fun timeUsesTheLocalZoneRatherThanAUtcClockTime() {
        val point = AnalysisPoint(firstMillis, 86.8)
        val local = trendTooltipLines(point, "kg", warsaw, english)
        val utc = trendTooltipLines(point, "kg", ZoneId.of("UTC"), english)

        assertEquals("7:35 AM", local.timeLine)
        assertEquals("6:35 AM", utc.timeLine)
        assertNotEquals(local.timeLine, utc.timeLine)
    }

    @Test
    fun estimatedMeasurementTimeIsMarkedAsApproximate() {
        val point = AnalysisPoint(firstMillis, 86.8, timestampEstimated = true)
        val lines = trendTooltipLines(point, "kg", warsaw, english)

        assertEquals("~7:35 AM", lines.timeLine)
    }

    @Test
    fun changingTheSelectedPointUpdatesValueDateAndTimeTogether() {
        val first = trendTooltipLines(AnalysisPoint(firstMillis, 86.8), "kg", warsaw, english)
        val second = trendTooltipLines(AnalysisPoint(secondMillis, 87.2), "kg", warsaw, english)

        assertTrue(first.valueLine != second.valueLine)
        assertTrue(first.dateLine != second.dateLine)
        assertTrue(first.timeLine != second.timeLine)
    }
}
