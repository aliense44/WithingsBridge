package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrendGestureMathTest {
    @Test
    fun smallMovementStaysBelowTheTouchSlop() {
        assertNull(TrendGestureMath.axis(2f, 3f, touchSlop = 8f))
    }

    @Test
    fun dominantDirectionWinsForDiagonalGestures() {
        assertEquals(TrendDragAxis.VERTICAL, TrendGestureMath.axis(4f, 12f, touchSlop = 8f))
        assertEquals(TrendDragAxis.HORIZONTAL, TrendGestureMath.axis(12f, 4f, touchSlop = 8f))
        assertEquals(TrendDragAxis.HORIZONTAL, TrendGestureMath.axis(10f, 10f, touchSlop = 8f))
    }

    @Test
    fun invalidGestureValuesDoNotChooseAnAxis() {
        assertNull(TrendGestureMath.axis(Float.NaN, 12f, touchSlop = 8f))
        assertNull(TrendGestureMath.axis(12f, Float.POSITIVE_INFINITY, touchSlop = 8f))
        assertNull(TrendGestureMath.axis(12f, 12f, touchSlop = Float.NaN))
    }
}
