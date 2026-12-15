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

    @Test
    fun initialWindowKeepsLongHistoryPannableBeforeZoom() {
        val longDays = (0 until 90).map { index ->
            ActivityStepDay(start.plusDays(index.toLong()), (index + 1).toLong())
        }
        val full = StepChartMath.full(longDays)!!
        val initial = StepChartMath.initial(longDays, maxVisibleDays = 30)!!

        assertEquals(30, initial.dayCount)
        assertEquals(full.endEpochDay, initial.endEpochDay)
        assertTrue(!StepChartMath.isFull(initial, longDays))

        val earlier = StepChartMath.pan(initial, longDays, 5f)
        assertEquals(full.startEpochDay, earlier.startEpochDay)
        assertEquals(initial.dayCount, earlier.dayCount)
    }

    @Test
    fun slowDirectionWithManySmallMovesKeepsTheAccumulatedPan() {
        val longDays = (0 until 90).map { index ->
            ActivityStepDay(start.plusDays(index.toLong()), (index + 1).toLong())
        }
        val initial = StepChartMath.initial(longDays, maxVisibleDays = 30)!!
        val increments = List(100) { 0.0005f }

        val panned = StepChartMath.pan(initial, longDays, increments.sum())

        assertTrue(panned.startEpochDay < initial.startEpochDay)
        assertEquals(initial.dayCount, panned.dayCount)
    }

    @Test
    fun slowAndFastDragsWithTheSameTotalDistanceProduceTheSameViewport() {
        val longDays = (0 until 90).map { index ->
            ActivityStepDay(start.plusDays(index.toLong()), (index + 1).toLong())
        }
        val initial = StepChartMath.initial(longDays, maxVisibleDays = 30)!!
        val totalDrag = 0.2f
        val slowDrag = List(100) { totalDrag / 100f }.sum()

        val fastViewport = StepChartMath.pan(initial, longDays, totalDrag)
        val slowViewport = StepChartMath.pan(initial, longDays, slowDrag)

        assertEquals(fastViewport, slowViewport)
    }

    @Test
    fun panningStopsAtBothEdgesOfTheFetchedHistory() {
        val longDays = (0 until 90).map { index ->
            ActivityStepDay(start.plusDays(index.toLong()), (index + 1).toLong())
        }
        val full = StepChartMath.full(longDays)!!
        val initial = StepChartMath.initial(longDays, maxVisibleDays = 30)!!

        val earliest = StepChartMath.pan(initial, longDays, 10f)
        val latest = StepChartMath.pan(initial, longDays, -10f)

        assertEquals(full.startEpochDay, earliest.startEpochDay)
        assertEquals(initial.dayCount, earliest.dayCount)
        assertEquals(full.endEpochDay, latest.endEpochDay)
        assertEquals(initial.dayCount, latest.dayCount)
    }

    @Test
    fun yAxisTicksAlwaysCoverDataMaximum() {
        val exactTick = StepChartMath.yAxisTicks(10_000.0)
        val betweenTicks = StepChartMath.yAxisTicks(10_001.0)
        val tiny = StepChartMath.yAxisTicks(0.35)

        assertTrue(exactTick.last() >= 10_000.0)
        assertTrue(betweenTicks.last() >= 10_001.0)
        assertTrue(tiny.last() >= 0.35)
        assertTrue(StepChartMath.yAxisTicks(0.0).last() >= 1.0)
        assertTrue(StepChartMath.yAxisTicks(Double.NaN).last() >= 1.0)
    }
}
