package pl.local.withingsbridge.ui

import pl.local.withingsbridge.health.ActivityStepDay
import java.time.LocalDate
import kotlin.math.roundToLong

/** Inclusive range of local calendar days shown by the steps chart. */
internal data class StepChartViewport(val startEpochDay: Long, val endEpochDay: Long) {
    val dayCount: Int get() = (endEpochDay - startEpochDay + 1L).coerceAtLeast(1L).toInt()
}

/**
 * Pure day-based zoom and pan rules. Unlike the measurement chart, a step bar is one calendar day, so the viewport
 * works in epoch days and never treats a missing day as a value. Only dates already present in [days] are visible.
 */
internal object StepChartMath {
    fun full(days: List<ActivityStepDay>): StepChartViewport? {
        if (days.isEmpty()) return null
        val first = days.minOf { it.date.toEpochDay() }
        val last = days.maxOf { it.date.toEpochDay() }
        return StepChartViewport(first, last)
    }

    /**
     * Default visible window. Long selected ranges keep all fetched days available to pan, but start with a readable
     * recent window rather than squeezing 90 bars into one screen.
     */
    fun initial(days: List<ActivityStepDay>, maxVisibleDays: Int = 30): StepChartViewport? {
        val full = full(days) ?: return null
        val visible = maxVisibleDays.coerceAtLeast(1)
        if (full.dayCount <= visible) return full
        return StepChartViewport(full.endEpochDay - visible + 1L, full.endEpochDay)
    }

    /** Y-axis ticks whose last value is never below [maxValue], including when the nice step ends before it. */
    fun yAxisTicks(maxValue: Double, target: Int = 4): List<Double> {
        if (!maxValue.isFinite() || maxValue <= 0.0) return listOf(0.0, 1.0)
        val ticks = ChartMath.niceTicks(0.0, maxValue, target).toMutableList()
        if (ticks.isEmpty()) return listOf(0.0, 1.0)
        if (ticks.last() >= maxValue) return ticks
        val step = if (ticks.size > 1) ticks[1] - ticks[0] else maxValue
        if (step <= 0.0 || !step.isFinite()) return listOf(0.0, maxValue)
        var next = ticks.last() + step
        while (next < maxValue) {
            ticks += next
            next += step
        }
        ticks += next
        return ticks
    }

    fun isFull(viewport: StepChartViewport, days: List<ActivityStepDay>): Boolean {
        val full = full(days) ?: return true
        return viewport.startEpochDay <= full.startEpochDay && viewport.endEpochDay >= full.endEpochDay
    }

    fun visible(days: List<ActivityStepDay>, viewport: StepChartViewport): List<ActivityStepDay> =
        days.filter { it.date.toEpochDay() in viewport.startEpochDay..viewport.endEpochDay }

    fun zoom(
        viewport: StepChartViewport,
        days: List<ActivityStepDay>,
        focusFraction: Float,
        zoomFactor: Float,
    ): StepChartViewport {
        val full = full(days) ?: return viewport
        if (full.dayCount <= 1 || zoomFactor <= 0f) return full
        val newCount = (viewport.dayCount / zoomFactor.toDouble()).roundToLong().toInt()
            .coerceIn(1, full.dayCount)
        val focus = focusFraction.coerceIn(0f, 1f)
        val focusDay = viewport.startEpochDay + ((viewport.dayCount - 1) * focus).roundToLong()
        val start = focusDay - ((newCount - 1) * focus).roundToLong()
        return clamp(StepChartViewport(start, start + newCount - 1L), full)
    }

    fun pan(viewport: StepChartViewport, days: List<ActivityStepDay>, dragFraction: Float): StepChartViewport {
        val full = full(days) ?: return viewport
        if (isFull(viewport, days) || viewport.dayCount >= full.dayCount) return full
        val shift = (viewport.dayCount * dragFraction.toDouble()).roundToLong()
        return clamp(StepChartViewport(viewport.startEpochDay - shift, viewport.endEpochDay - shift), full)
    }

    /** Center x of a calendar-day slot inside the chart drawing bounds. */
    fun xFor(date: LocalDate, viewport: StepChartViewport, left: Float, right: Float): Float {
        val count = viewport.dayCount.coerceAtLeast(1)
        val slot = (right - left) / count
        val index = (date.toEpochDay() - viewport.startEpochDay).coerceIn(0L, count - 1L)
        return left + (index + 0.5f) * slot
    }

    private fun clamp(viewport: StepChartViewport, full: StepChartViewport): StepChartViewport {
        if (full.dayCount <= 1) return full
        if (viewport.dayCount >= full.dayCount) return full
        var start = viewport.startEpochDay
        var end = viewport.endEpochDay
        if (start < full.startEpochDay) {
            end += full.startEpochDay - start
            start = full.startEpochDay
        }
        if (end > full.endEpochDay) {
            start -= end - full.endEpochDay
            end = full.endEpochDay
        }
        start = start.coerceIn(full.startEpochDay, full.endEpochDay)
        end = end.coerceIn(start, full.endEpochDay)
        if (end - start + 1L > full.dayCount) return full
        return StepChartViewport(start, end)
    }
}
