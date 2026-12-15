package pl.local.withingsbridge.ui

import kotlin.math.abs
import kotlin.math.hypot

internal enum class TrendDragAxis {
    HORIZONTAL,
    VERTICAL,
}

/**
 * Direction arbitration for the trend chart. The axis is only chosen after the touch slop is exceeded, and the
 * dominant movement wins so a diagonal gesture does not lock the chart unnecessarily.
 */
internal object TrendGestureMath {
    fun axis(dx: Float, dy: Float, touchSlop: Float): TrendDragAxis? {
        if (!dx.isFinite() || !dy.isFinite() || !touchSlop.isFinite() || touchSlop < 0f) return null
        if (hypot(dx.toDouble(), dy.toDouble()) < touchSlop.toDouble()) return null
        return if (abs(dx) >= abs(dy)) TrendDragAxis.HORIZONTAL else TrendDragAxis.VERTICAL
    }
}
