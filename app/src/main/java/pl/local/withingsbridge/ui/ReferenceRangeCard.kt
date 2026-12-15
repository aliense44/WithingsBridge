package pl.local.withingsbridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R

internal fun ReferenceCategory.color(): Color = when (this) {
    ReferenceCategory.LOW -> BridgePalette.blue
    ReferenceCategory.BELOW -> BridgePalette.blue.copy(alpha = 0.75f)
    ReferenceCategory.NORMAL -> BridgePalette.green
    ReferenceCategory.ABOVE -> Color(0xFFFFB020)
    ReferenceCategory.HIGH -> Color(0xFFFF5A5F)
}

@Composable
internal fun ReferenceRangeCard(rows: List<DetailRow>) {
    val range = ReferenceRanges.forRows(rows)
    BridgeCard {
        Text(stringResource(R.string.reference_title), style = MaterialTheme.typography.titleMedium)
        if (range == null) {
            Text(
                stringResource(R.string.reference_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@BridgeCard
        }
        Text(
            stringResource(
                R.string.reference_result,
                formatDecimal(range.value),
                stringResource(range.category.labelRes),
            ),
            style = MaterialTheme.typography.titleSmall,
        )
        val markerColor = range.category.color()
        Canvas(Modifier.fillMaxWidth().height(22.dp)) {
            val left = 2.dp.toPx()
            val right = size.width - 2.dp.toPx()
            val top = 4.dp.toPx()
            val barHeight = size.height - 8.dp.toPx()
            val width = (right - left).coerceAtLeast(1f)
            fun x(value: Double): Float {
                val fraction = ((value - range.scaleLow) / (range.scaleHigh - range.scaleLow)).toFloat().coerceIn(0f, 1f)
                return left + width * fraction
            }
            val lowEnd = x(range.normalLow)
            val normalEnd = x(range.normalHigh)
            val aboveEnd = x(ReferenceRanges.BMI_HIGH_START)
            fun segment(start: Float, end: Float, color: Color) {
                if (end > start) drawRect(color, Offset(start, top), Size(end - start, barHeight))
            }
            segment(left, lowEnd, ReferenceCategory.LOW.color())
            segment(lowEnd, normalEnd, ReferenceCategory.NORMAL.color())
            segment(normalEnd, aboveEnd, ReferenceCategory.ABOVE.color())
            segment(aboveEnd, right, ReferenceCategory.HIGH.color())
            val markerX = x(range.value)
            drawLine(
                BridgePalette.text,
                Offset(markerX, top - 2.dp.toPx()),
                Offset(markerX, top + barHeight + 2.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
            )
            drawCircle(markerColor, 5.dp.toPx(), Offset(markerX, top + barHeight / 2f))
            drawCircle(BridgePalette.text, 2.dp.toPx(), Offset(markerX, top + barHeight / 2f))
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            listOf(ReferenceCategory.LOW, ReferenceCategory.NORMAL, ReferenceCategory.ABOVE, ReferenceCategory.HIGH).forEach { category ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(category.color()))
                    Text(stringResource(category.labelRes), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text(
            stringResource(R.string.reference_bmi_adult_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.reference_others_none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
