package pl.local.withingsbridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.AnalysisPoint
import pl.local.withingsbridge.data.LocalProfile
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal val isLargeText: Boolean
    @Composable get() = LocalDensity.current.fontScale > 1.15f

/** Profile chips shared by Today, Body and Trends. The selection is owned by the caller and survives recomposition. */
@Composable
internal fun ProfileSelector(
    profiles: List<LocalProfile>,
    selection: ProfileSelection,
    onSelect: (ProfileSelection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.profile_selector_cd)
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        profiles.forEach { profile ->
            FilterChip(
                selected = selection == ProfileSelection.Named(profile.name),
                onClick = { onSelect(ProfileSelection.Named(profile.name)) },
                label = { Text(profile.name, maxLines = 1) },
            )
        }
        FilterChip(
            selected = selection == ProfileSelection.Unassigned,
            onClick = { onSelect(ProfileSelection.Unassigned) },
            label = { Text(stringResource(R.string.profile_unassigned), maxLines = 1) },
        )
    }
}

/** Lays tiles out two per row, or one per row with large system fonts. */
@Composable
internal fun TileGrid(tiles: List<@Composable (Modifier) -> Unit>) {
    val perRow = if (isLargeText) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { tile -> tile(Modifier.weight(1f)) }
                if (row.size < perRow) repeat(perRow - row.size) { androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Axis-free sparkline: shape only, the exact values live on the Trends screen. */
@Composable
internal fun Sparkline(points: List<AnalysisPoint>, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (points.size < 2) return@Canvas
        val min = points.minOf { it.value }
        val max = points.maxOf { it.value }
        val range = AxisPad.range(min, max)
        val first = points.first().timestampMillis
        val last = points.last().timestampMillis
        val pad = 6.dp.toPx()
        val coords = points.map { p ->
            val x = ChartMath.xFor(p.timestampMillis, first, last, pad, size.width - pad)
            val y = size.height - pad - ((p.value - range.first) / (range.second - range.first)).toFloat() * (size.height - pad * 2)
            Offset(x, y)
        }
        val path = Path().apply { coords.forEachIndexed { i, c -> if (i == 0) moveTo(c.x, c.y) else lineTo(c.x, c.y) } }
        drawPath(
            path,
            Brush.horizontalGradient(listOf(BridgePalette.blue, BridgePalette.cyan, BridgePalette.teal)),
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
        )
        drawCircle(BridgePalette.cyanBright, 4.dp.toPx(), coords.last())
    }
}

private object AxisPad {
    fun range(min: Double, max: Double): Pair<Double, Double> = ChartMath.axisRange(min, max)
}

internal fun formatDecimal(
    value: Double,
    digits: Int = MeasurementFormat.DEFAULT_DECIMALS,
    locale: Locale = Locale.getDefault(),
): String = MeasurementFormat.decimal(value, digits, locale)

internal fun formatSigned(
    value: Double,
    digits: Int = MeasurementFormat.DEFAULT_DECIMALS,
    locale: Locale = Locale.getDefault(),
): String = MeasurementFormat.signed(value, digits, locale)

internal fun formatDateTimeLocal(epochMillis: Long): String = DateTimeFormatter
    .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    .withLocale(Locale.getDefault())
    .withZone(ZoneId.systemDefault())
    .format(Instant.ofEpochMilli(epochMillis))

internal fun formatDateLocal(
    epochMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String = DateTimeFormatter
    .ofLocalizedDate(FormatStyle.MEDIUM)
    .withLocale(locale)
    .withZone(zone)
    .format(Instant.ofEpochMilli(epochMillis))

/** Clock time in the phone's zone, always in 24-hour form regardless of the system 12/24-hour preference. */
internal fun formatTimeLocal(
    epochMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String = DateTimeFormatter
    .ofPattern("HH:mm", locale)
    .withZone(zone)
    .format(Instant.ofEpochMilli(epochMillis))

/** Long date plus short time in the app language, e.g. "13 grudnia 2026, 19:22" / "December 13, 2026, 7:22 PM". */
internal fun formatHistoryDateTime(epochMillis: Long): String {
    val zone = ZoneId.systemDefault()
    val locale = Locale.getDefault()
    val instant = Instant.ofEpochMilli(epochMillis)
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).withZone(zone).format(instant)
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).withZone(zone).format(instant)
    return "$date, $time"
}
