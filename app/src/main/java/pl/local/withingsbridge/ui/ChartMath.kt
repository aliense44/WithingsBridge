package pl.local.withingsbridge.ui

import pl.local.withingsbridge.data.AnalysisPoint
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

internal data class ChartStats(val min: Double, val max: Double, val average: Double, val change: Double?, val count: Int)

/** Pure geometry and statistics for the trend chart, kept free of Compose so it can be unit-tested. */
internal object ChartMath {
    fun stats(points: List<AnalysisPoint>): ChartStats? {
        if (points.isEmpty()) return null
        val values = points.map { it.value }
        val ordered = points.sortedBy { it.timestampMillis }
        return ChartStats(
            min = values.min(),
            max = values.max(),
            average = values.average(),
            change = if (ordered.size > 1) ordered.last().value - ordered.first().value else null,
            count = points.size,
        )
    }

    /** X position of a point; points are placed by time, not by index, so gaps in the data stay visible. */
    fun xFor(timestamp: Long, firstTimestamp: Long, lastTimestamp: Long, left: Float, right: Float): Float {
        if (lastTimestamp <= firstTimestamp) return (left + right) / 2f
        val fraction = (timestamp - firstTimestamp).toDouble() / (lastTimestamp - firstTimestamp).toDouble()
        return left + (right - left) * fraction.toFloat()
    }

    /** Index of the point whose x is closest to [touchX]. Round-to-nearest, never floor. */
    fun nearestIndex(touchX: Float, xs: List<Float>): Int {
        if (xs.isEmpty()) return -1
        var best = 0
        var bestDistance = abs(xs[0] - touchX)
        for (i in 1 until xs.size) {
            val d = abs(xs[i] - touchX)
            if (d < bestDistance) { best = i; bestDistance = d }
        }
        return best
    }

    /** Axis range padded by 8% so the line never touches the frame; degenerate ranges are widened. */
    fun axisRange(min: Double, max: Double): Pair<Double, Double> {
        val spread = max - min
        if (spread < 1e-9) {
            val pad = maxOf(abs(min) * 0.02, 0.5)
            return (min - pad) to (max + pad)
        }
        val pad = spread * 0.08
        return (min - pad) to (max + pad)
    }

    /** "Nice" tick values (1, 2, 5 x 10^n) covering [min, max]. */
    fun niceTicks(min: Double, max: Double, target: Int = 4): List<Double> {
        if (max <= min || target < 2) return listOf(min)
        val rawStep = (max - min) / (target - 1)
        val magnitude = 10.0.pow(floor(log10(rawStep)))
        val residual = rawStep / magnitude
        val step = magnitude * when {
            residual <= 1.0 -> 1.0
            residual <= 2.0 -> 2.0
            residual <= 5.0 -> 5.0
            else -> 10.0
        }
        val first = ceil(min / step) * step
        val ticks = mutableListOf<Double>()
        var v = first
        while (v <= max + step * 1e-6) { ticks += v; v += step }
        return ticks
    }
}

/** Visible time window of the trend chart. It never extends beyond the real measurement history. */
internal data class ChartViewport(val startMillis: Long, val endMillis: Long) {
    val spanMillis: Long get() = (endMillis - startMillis).coerceAtLeast(0L)
}

/** Pure viewport rules for pinch zoom, one-finger pan, reset and visible-point filtering. */
internal object ChartViewportMath {
    private const val MIN_SPAN_MILLIS = 1_000L

    fun full(points: List<AnalysisPoint>): ChartViewport? {
        if (points.isEmpty()) return null
        val ordered = points.sortedBy { it.timestampMillis }
        return ChartViewport(ordered.first().timestampMillis, ordered.last().timestampMillis)
    }

    fun isFull(viewport: ChartViewport, points: List<AnalysisPoint>): Boolean {
        val full = full(points) ?: return true
        return viewport.startMillis <= full.startMillis && viewport.endMillis >= full.endMillis
    }

    fun visible(points: List<AnalysisPoint>, viewport: ChartViewport): List<AnalysisPoint> =
        points.filter { it.timestampMillis in viewport.startMillis..viewport.endMillis }

    /** Zooms around [focusFraction] (0 = left edge, 1 = right edge). */
    fun zoom(
        viewport: ChartViewport,
        points: List<AnalysisPoint>,
        focusFraction: Float,
        zoomFactor: Float,
    ): ChartViewport {
        val full = full(points) ?: return viewport
        val fullSpan = full.spanMillis
        if (fullSpan <= 0L || zoomFactor <= 0f) return full
        val oldSpan = viewport.spanMillis.coerceAtLeast(0L)
        if (oldSpan <= 0L) return full
        val minSpan = minOf(fullSpan, MIN_SPAN_MILLIS)
        val newSpan = (oldSpan / zoomFactor.toDouble()).toLong().coerceIn(minSpan, fullSpan)
        val focus = focusFraction.coerceIn(0f, 1f)
        val focusTime = viewport.startMillis + (oldSpan * focus).toLong()
        val start = focusTime - (newSpan * focus).toLong()
        return clamp(ChartViewport(start, start + newSpan), full)
    }

    /**
     * Moves the viewport by a fraction of its span. Positive [dragFraction] means a rightward finger movement, which
     * reveals earlier measurements. A full-history viewport cannot move.
     */
    fun pan(viewport: ChartViewport, points: List<AnalysisPoint>, dragFraction: Float): ChartViewport {
        val full = full(points) ?: return viewport
        if (isFull(viewport, points) || viewport.spanMillis <= 0L) return full
        val shift = (viewport.spanMillis * dragFraction.toDouble()).toLong()
        return clamp(ChartViewport(viewport.startMillis - shift, viewport.endMillis - shift), full)
    }

    private fun clamp(viewport: ChartViewport, full: ChartViewport): ChartViewport {
        if (full.spanMillis <= 0L) return full
        var start = viewport.startMillis
        var end = viewport.endMillis
        if (end - start > full.spanMillis) return full
        if (start < full.startMillis) {
            end += full.startMillis - start
            start = full.startMillis
        }
        if (end > full.endMillis) {
            start -= end - full.endMillis
            end = full.endMillis
        }
        start = start.coerceIn(full.startMillis, full.endMillis)
        end = end.coerceIn(start, full.endMillis)
        return ChartViewport(start, end)
    }
}
