package pl.local.withingsbridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R

/**
 * A compact, non-diagnostic visualisation for one value from a selected weigh-in.
 *
 * Medical indicators are limited to ranges in [ReferenceRanges]. Other metrics get a neutral comparison with the
 * selected local profile's own stored history, or no bar when that comparison would not be meaningful.
 */
internal sealed interface MetricIndicator {
    data class Medical(val range: ReferenceRangeView) : MetricIndicator

    data class Personal(
        val minimum: Double,
        val maximum: Double,
        val value: Double,
    ) : MetricIndicator

    data class Unavailable(val reason: Reason) : MetricIndicator

    enum class Reason {
        INSUFFICIENT_HISTORY,
        NO_PROFILE,
        NO_RELIABLE_DATA,
    }
}

internal object MetricIndicatorLogic {
    /** A range made from one or two points is not treated as a meaningful personal-history scale. */
    const val MIN_PERSONAL_SAMPLES = 3

    fun forRow(
        row: DetailRow,
        history: List<DetailRow>,
        hasSelectedProfile: Boolean,
    ): MetricIndicator {
        if (!row.value.isFinite()) return MetricIndicator.Unavailable(MetricIndicator.Reason.NO_RELIABLE_DATA)

        // The existing reference-range calculations stay the single source of medical thresholds.
        ReferenceRanges.forRows(listOf(row))?.let { return MetricIndicator.Medical(it) }

        if (!hasSelectedProfile) return MetricIndicator.Unavailable(MetricIndicator.Reason.NO_PROFILE)

        val values = history
            .asSequence()
            .filter { it.metric == row.metric && it.value.isFinite() }
            .map { it.value }
            .toList()
        if (values.size < MIN_PERSONAL_SAMPLES) {
            return MetricIndicator.Unavailable(MetricIndicator.Reason.INSUFFICIENT_HISTORY)
        }
        val minimum = values.min()
        val maximum = values.max()
        if (!minimum.isFinite() || !maximum.isFinite() || maximum < minimum) {
            return MetricIndicator.Unavailable(MetricIndicator.Reason.NO_RELIABLE_DATA)
        }
        return MetricIndicator.Personal(minimum = minimum, maximum = maximum, value = row.value)
    }

    /**
     * Position of [value] on a scale from [minimum] to [maximum]. Invalid or zero-width scales are deliberately
     * centred instead of dividing by zero; the caller still shows the actual value.
     */
    fun fraction(value: Double, minimum: Double, maximum: Double): Float {
        if (!value.isFinite() || !minimum.isFinite() || !maximum.isFinite()) return 0.5f
        val span = maximum - minimum
        if (!span.isFinite() || span <= 0.0) return 0.5f
        return ((value - minimum) / span).toFloat().coerceIn(0f, 1f)
    }
}

@Composable
internal fun SelectedMetricRow(row: DetailRow, indicator: MetricIndicator) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ValueRow(row)
        CompactMetricIndicator(indicator)
    }
}

/** One reusable compact indicator used by the selected-weigh-in panel in Trends. */
@Composable
internal fun CompactMetricIndicator(indicator: MetricIndicator, modifier: Modifier = Modifier) {
    when (indicator) {
        is MetricIndicator.Medical -> {
            val range = indicator.range
            Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.indicator_reference_range),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(range.category.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                MedicalReferenceBar(range)
            }
        }

        is MetricIndicator.Personal -> {
            Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    stringResource(
                        if (indicator.maximum > indicator.minimum) {
                            R.string.indicator_personal_history
                        } else {
                            R.string.indicator_personal_stable
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PersonalHistoryBar(indicator)
            }
        }

        is MetricIndicator.Unavailable -> {
            Text(
                stringResource(
                    when (indicator.reason) {
                        MetricIndicator.Reason.INSUFFICIENT_HISTORY -> R.string.indicator_not_enough_history
                        MetricIndicator.Reason.NO_PROFILE -> R.string.indicator_no_profile
                        MetricIndicator.Reason.NO_RELIABLE_DATA -> R.string.indicator_no_reliable
                    },
                ),
                modifier = modifier.fillMaxWidth(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MedicalReferenceBar(range: ReferenceRangeView) {
    val markerColor = range.category.color()
    Canvas(Modifier.fillMaxWidth().height(20.dp)) {
        val left = 2.dp.toPx()
        val right = size.width - 2.dp.toPx()
        val width = (right - left).coerceAtLeast(1f)
        val top = 8.dp.toPx()
        val barHeight = 7.dp.toPx()

        fun x(value: Double): Float {
            val fraction = MetricIndicatorLogic.fraction(value, range.scaleLow, range.scaleHigh)
            return left + width * fraction
        }

        drawRoundRect(
            BridgePalette.outline.copy(alpha = 0.35f),
            Offset(left, top),
            Size(width, barHeight),
            CornerRadius(barHeight / 2f),
        )
        fun segment(start: Float, end: Float, color: Color) {
            if (end > start) drawRect(color, Offset(start, top), Size(end - start, barHeight))
        }
        val lowEnd = x(range.normalLow)
        val normalEnd = x(range.normalHigh)
        val aboveEnd = x(ReferenceRanges.BMI_HIGH_START)
        segment(left, lowEnd, ReferenceCategory.LOW.color())
        segment(lowEnd, normalEnd, ReferenceCategory.NORMAL.color())
        segment(normalEnd, aboveEnd, ReferenceCategory.ABOVE.color())
        segment(aboveEnd, right, ReferenceCategory.HIGH.color())

        val markerX = x(range.value)
        val triangle = Path().apply {
            moveTo(markerX - 4.dp.toPx(), top - 6.dp.toPx())
            lineTo(markerX + 4.dp.toPx(), top - 6.dp.toPx())
            lineTo(markerX, top - 1.dp.toPx())
            close()
        }
        drawPath(triangle, markerColor)
        drawLine(
            BridgePalette.text,
            Offset(markerX, top),
            Offset(markerX, top + barHeight),
            strokeWidth = 2.dp.toPx(),
        )
    }
}

@Composable
private fun PersonalHistoryBar(indicator: MetricIndicator.Personal) {
    Canvas(Modifier.fillMaxWidth().height(20.dp)) {
        val left = 2.dp.toPx()
        val right = size.width - 2.dp.toPx()
        val width = (right - left).coerceAtLeast(1f)
        val top = 8.dp.toPx()
        val barHeight = 7.dp.toPx()

        drawRoundRect(
            BridgePalette.surfaceHighlight,
            Offset(left, top),
            Size(width, barHeight),
            CornerRadius(barHeight / 2f),
        )
        repeat(2) { index ->
            val dividerX = left + width * ((index + 1) / 3f)
            drawLine(
                BridgePalette.outline.copy(alpha = 0.8f),
                Offset(dividerX, top),
                Offset(dividerX, top + barHeight),
                strokeWidth = 1.dp.toPx(),
            )
        }

        val fraction = MetricIndicatorLogic.fraction(indicator.value, indicator.minimum, indicator.maximum)
        val markerX = left + width * fraction
        val triangle = Path().apply {
            moveTo(markerX - 4.dp.toPx(), top - 6.dp.toPx())
            lineTo(markerX + 4.dp.toPx(), top - 6.dp.toPx())
            lineTo(markerX, top - 1.dp.toPx())
            close()
        }
        drawPath(triangle, BridgePalette.cyan)
        drawLine(
            BridgePalette.cyan,
            Offset(markerX, top),
            Offset(markerX, top + barHeight),
            strokeWidth = 2.dp.toPx(),
        )
    }
}
