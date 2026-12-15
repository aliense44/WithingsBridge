package pl.local.withingsbridge.ui

import pl.local.withingsbridge.data.AnalysisPoint
import java.time.ZoneId
import java.util.Locale

/** Three display lines for the selected trend point: value, measurement date and clock time. */
internal data class TrendTooltipLines(
    val valueLine: String,
    val dateLine: String,
    val timeLine: String,
) {
    val text: String get() = "$valueLine\n$dateLine\n$timeLine"
}

/**
 * Builds the tooltip from the point's own measurement timestamp. A timestamp that the scale did not provide is kept
 * visibly approximate instead of being presented as a certain weigh-in time.
 */
internal fun trendTooltipLines(
    point: AnalysisPoint,
    unit: String,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
    digits: Int = MeasurementFormat.DEFAULT_DECIMALS,
): TrendTooltipLines {
    val approximatePrefix = if (point.timestampEstimated) "~" else ""
    return TrendTooltipLines(
        valueLine = "${formatDecimal(point.value, digits, locale)} $unit",
        dateLine = formatDateLocal(point.timestampMillis, zone, locale),
        timeLine = approximatePrefix + formatTimeLocal(point.timestampMillis, zone, locale),
    )
}
