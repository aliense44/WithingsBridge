package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.data.AnalysisPoint

class ChartViewportMathTest {
    private val points = listOf(
        AnalysisPoint(0, 80.0),
        AnalysisPoint(25_000, 81.0),
        AnalysisPoint(50_000, 82.0),
        AnalysisPoint(75_000, 83.0),
        AnalysisPoint(100_000, 84.0),
    )

    @Test
    fun fullViewportUsesOnlyTheRealHistory() {
        val full = ChartViewportMath.full(points)!!
        assertEquals(0L, full.startMillis)
        assertEquals(100_000L, full.endMillis)
        assertTrue(ChartViewportMath.isFull(full, points))
        assertEquals(points, ChartViewportMath.visible(points, full))
    }

    @Test
    fun zoomKeepsTheFocusedTimeUnderTheFingers() {
        val full = ChartViewportMath.full(points)!!
        val zoomed = ChartViewportMath.zoom(full, points, focusFraction = 0.5f, zoomFactor = 2f)
        assertEquals(25_000L, zoomed.startMillis)
        assertEquals(75_000L, zoomed.endMillis)
        assertEquals(3, ChartViewportMath.visible(points, zoomed).size)
        assertFalse(ChartViewportMath.isFull(zoomed, points))
    }

    @Test
    fun zoomOutIsClampedToTheAvailableHistory() {
        val full = ChartViewportMath.full(points)!!
        val zoomed = ChartViewportMath.zoom(full, points, focusFraction = 1f, zoomFactor = 0.2f)
        assertEquals(full, zoomed)
    }

    @Test
    fun panMovesTheWindowAndStopsAtHistoryEdges() {
        val full = ChartViewportMath.full(points)!!
        val zoomed = ChartViewportMath.zoom(full, points, 0.5f, 4f)
        val rightDrag = ChartViewportMath.pan(zoomed, points, 10f)
        assertEquals(full.startMillis, rightDrag.startMillis)
        assertEquals(25_000L, rightDrag.endMillis)

        val leftDrag = ChartViewportMath.pan(zoomed, points, -10f)
        assertEquals(75_000L, leftDrag.startMillis)
        assertEquals(full.endMillis, leftDrag.endMillis)
    }

    @Test
    fun panningAFullHistoryViewportDoesNothing() {
        val full = ChartViewportMath.full(points)!!
        assertEquals(full, ChartViewportMath.pan(full, points, -0.5f))
        assertEquals(full, ChartViewportMath.pan(full, points, 0.5f))
    }

    @Test
    fun selectionGeometryUsesTheCurrentVisiblePoints() {
        val full = ChartViewportMath.full(points)!!
        val zoomed = ChartViewportMath.zoom(full, points, 0.5f, 2f)
        val visible = ChartViewportMath.visible(points, zoomed)
        val xs = visible.map { ChartMath.xFor(it.timestampMillis, zoomed.startMillis, zoomed.endMillis, 0f, 100f) }
        assertEquals(1, ChartMath.nearestIndex(49f, xs))
        assertEquals(50_000L, visible[ChartMath.nearestIndex(49f, xs)].timestampMillis)
    }

    @Test
    fun selectionTimestampIsIndependentOfViewportChanges() {
        val selectedTimestamp = 50_000L
        val full = ChartViewportMath.full(points)!!
        val zoomed = ChartViewportMath.zoom(full, points, 1f, 2f)
        assertEquals(50_000L, selectedTimestamp)
        assertEquals(listOf(50_000L, 75_000L, 100_000L), ChartViewportMath.visible(points, zoomed).map { it.timestampMillis })
    }

    @Test
    fun emptyHistoryHasNoViewport() {
        assertEquals(null, ChartViewportMath.full(emptyList()))
    }
}
