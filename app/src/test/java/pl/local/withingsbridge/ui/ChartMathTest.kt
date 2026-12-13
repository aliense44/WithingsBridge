package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.data.AnalysisPoint

class ChartMathTest {
    @Test
    fun statsOfEmptyIsNull() = assertNull(ChartMath.stats(emptyList()))

    @Test
    fun singlePointHasNoChange() {
        val s = ChartMath.stats(listOf(AnalysisPoint(1, 80.0)))!!
        assertNull(s.change)
        assertEquals(80.0, s.average, 0.0)
    }

    @Test
    fun statsUseChronologicalFirstAndLast() {
        val s = ChartMath.stats(listOf(AnalysisPoint(30, 78.0), AnalysisPoint(10, 80.0), AnalysisPoint(20, 79.0)))!!
        assertEquals(-2.0, s.change!!, 1e-9)
        assertEquals(78.0, s.min, 0.0)
        assertEquals(80.0, s.max, 0.0)
        assertEquals(79.0, s.average, 1e-9)
    }

    @Test
    fun nearestIndexRoundsInsteadOfFlooring() {
        val xs = listOf(0f, 100f, 200f)
        assertEquals(1, ChartMath.nearestIndex(60f, xs))
        assertEquals(0, ChartMath.nearestIndex(40f, xs))
        assertEquals(2, ChartMath.nearestIndex(999f, xs))
        assertEquals(-1, ChartMath.nearestIndex(5f, emptyList()))
    }

    @Test
    fun xIsTimeProportionalAndSafeForOnePoint() {
        assertEquals(50f, ChartMath.xFor(5, 0, 10, 0f, 100f), 1e-4f)
        assertEquals(50f, ChartMath.xFor(5, 5, 5, 0f, 100f), 1e-4f)
    }

    @Test
    fun axisRangeWidensFlatSeries() {
        val (lo, hi) = ChartMath.axisRange(80.0, 80.0)
        assertTrue(lo < 80.0 && hi > 80.0)
    }

    @Test
    fun niceTicksAreOrderedAndCoverRange() {
        val ticks = ChartMath.niceTicks(77.3, 81.9, 4)
        assertTrue(ticks.size >= 2)
        assertEquals(ticks.sorted(), ticks)
        assertTrue(ticks.first() >= 77.3 && ticks.last() <= 81.9 + 1e-6)
    }
}
