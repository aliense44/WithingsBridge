package pl.local.withingsbridge.ui

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.health.ActivityStepDay

class StepChartMathTest {
    private val start = LocalDate.of(2026, 12, 1)
    private val days = (0 until 10).map { index ->
        ActivityStepDay(start.plusDays(index.toLong()), if (index == 4) null else 100L * (index + 1))
    }

    @Test
    fun fullViewportUsesInclusiveFirstAndLastCalendarDays() {
        val full = StepChartMath.full(days)

        assertEquals(start, full?.let { LocalDate.ofEpochDay(it.startEpochDay) })
        assertEquals(start.plusDays(9), full?.let { LocalDate.ofEpochDay(it.endEpochDay) })
        assertEquals(10, full?.dayCount)
        assertNull(StepChartMath.full(emptyList()))
    }

    @Test
    fun visibleDaysAreFilteredByCalendarDateAndMissingDaysAreNotFilledWithZero() {
        val viewport = StepChartViewport(start.plusDays(2).toEpochDay(), start.plusDays(5).toEpochDay())
        val visible = StepChartMath.visible(days, viewport)

        assertEquals(listOf(300L, 400L, null, 600L), visible.map { it.steps })
        assertEquals(start.plusDays(2), visible.first().date)
        assertEquals(start.plusDays(5), visible.last().date)
    }

    @Test
    fun zoomInKeepsViewportInsideFullRangeAndCenterFocus() {
        val full = StepChartMath.full(days)!!
        val zoomed = StepChartMath.zoom(full, days, 0.5f, 2f)

        assertEquals(5, zoomed.dayCount)
        assertTrue(zoomed.startEpochDay >= full.startEpochDay)
        assertTrue(zoomed.endEpochDay <= full.endEpochDay)
        assertTrue(zoomed.startEpochDay > full.startEpochDay)
        assertTrue(zoomed.endEpochDay < full.endEpochDay)
    }

    @Test
    fun zoomOutCannotExceedTheFullRange() {
        val full = StepChartMath.full(days)!!
        val partial = StepChartViewport(start.plusDays(2).toEpochDay(), start.plusDays(5).toEpochDay())
        val zoomed = StepChartMath.zoom(partial, days, 0.5f, 0.1f)

        assertTrue(StepChartMath.isFull(zoomed, days))
        assertEquals(full, zoomed)
    }

    @Test
    fun horizontalPanMovesByVisibleDaysAndClampsAtBothEdges() {
        val full = StepChartMath.full(days)!!
        val partial = StepChartViewport(start.plusDays(2).toEpochDay(), start.plusDays(5).toEpochDay())

        val leftEdge = StepChartMath.pan(partial, days, 10f)
        val rightEdge = StepChartMath.pan(partial, days, -10f)

        assertEquals(full.startEpochDay, leftEdge.startEpochDay)
        assertEquals(partial.dayCount, leftEdge.dayCount)
        assertEquals(full.endEpochDay, rightEdge.endEpochDay)
        assertEquals(partial.dayCount, rightEdge.dayCount)
    }

    @Test
    fun fullViewportCannotBePanned() {
        val full = StepChartMath.full(days)!!
        assertEquals(full, StepChartMath.pan(full, days, 5f))
    }

    @Test
    fun xForUsesCalendarDaySlotsAndClampsOutsideDates() {
        val viewport = StepChartViewport(start.toEpochDay(), start.plusDays(3).toEpochDay())
        assertEquals(50f, StepChartMath.xFor(start, viewport, 0f, 400f), 0.001f)
        assertEquals(350f, StepChartMath.xFor(start.plusDays(3), viewport, 0f, 400f), 0.001f)
        assertEquals(350f, StepChartMath.xFor(start.plusDays(20), viewport, 0f, 400f), 0.001f)
        assertEquals(250f, StepChartMath.xFor(start.plusDays(2), viewport, 0f, 400f), 0.001f)
    }
}
