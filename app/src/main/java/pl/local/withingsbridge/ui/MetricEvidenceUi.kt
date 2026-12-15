package pl.local.withingsbridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R

private val personalBlue = Color(0xFF4A9DFF)
private val personalPurple = Color(0xFF9B8CFF)
private val manufacturerPurple = Color(0xFFB29BFF)
private val manufacturerOrange = Color(0xFFFFA45C)
private val derivedBlue = Color(0xFF4A9DFF)
private val researchMagenta = Color(0xFFE07BFF)

internal fun DetailMetric.iconRes(): Int = when (this) {
    DetailMetric.WEIGHT -> R.drawable.ic_metric_weight
    DetailMetric.BODY_FAT -> R.drawable.ic_metric_body_fat
    DetailMetric.FAT_MASS -> R.drawable.ic_metric_fat_mass
    DetailMetric.LEAN -> R.drawable.ic_metric_lean
    DetailMetric.MUSCLE -> R.drawable.ic_metric_muscle
    DetailMetric.WATER -> R.drawable.ic_metric_water
    DetailMetric.BONE -> R.drawable.ic_metric_bone
    DetailMetric.BMI -> R.drawable.ic_metric_bmi
    DetailMetric.BMR -> R.drawable.ic_metric_bmr
    DetailMetric.HEART_RATE -> R.drawable.ic_metric_heart_rate
    DetailMetric.VISCERAL_FAT -> R.drawable.ic_metric_visceral_fat
    DetailMetric.VASCULAR_AGE -> R.drawable.ic_metric_vascular_age
    DetailMetric.METABOLIC_AGE -> R.drawable.ic_metric_metabolic_age
}

@Composable
private fun MetricIcon(metric: DetailMetric) {
    Image(
        painter = painterResource(metric.iconRes()),
        contentDescription = null,
        modifier = Modifier.size(24.dp),
        colorFilter = ColorFilter.tint(BridgePalette.cyan),
    )
}

@Composable
internal fun SelectedMetricEvidenceRow(row: DetailRow, indicators: DualMetricIndicators) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetricIcon(row.metric)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(row.metric.labelRes), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(if (row.source == ValueSource.CALCULATED) R.string.detail_source_calculated else R.string.detail_source_scale),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (row.source == ValueSource.CALCULATED) BridgePalette.teal else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                formatDetailValue(row),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.End,
            )
        }
        indicators.personal?.let { PersonalHistoryIndicatorBlock(it) }
            ?: Text(
                stringResource(
                    when (indicators.personalUnavailable) {
                        PersonalUnavailable.NO_PROFILE -> R.string.indicator_personal_no_profile
                        PersonalUnavailable.INSUFFICIENT_HISTORY -> R.string.indicator_personal_not_enough
                        PersonalUnavailable.INVALID_VALUE, null -> R.string.indicator_no_reliable
                    },
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        indicators.reference?.let { ReferenceEvidenceBlock(it) }
            ?: Text(
                stringResource(referenceUnavailableText(indicators.referenceUnavailable)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        indicators.predictive?.let { predictive ->
            Text(
                stringResource(R.string.indicator_predicted_ree, formatDecimal(predictive.predictedReeKcal)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun referenceUnavailableText(reason: ReferenceUnavailable?): Int = when (reason) {
    ReferenceUnavailable.NO_PROFILE -> R.string.indicator_reference_no_profile
    ReferenceUnavailable.NO_DATE_OF_BIRTH -> R.string.indicator_reference_no_dob
    ReferenceUnavailable.NO_SEX -> R.string.indicator_reference_no_sex
    ReferenceUnavailable.UNDER_TWENTY -> R.string.indicator_reference_under_twenty
    ReferenceUnavailable.OVER_SEVENTY_NINE -> R.string.indicator_reference_over_seventy_nine
    ReferenceUnavailable.NO_HEIGHT -> R.string.indicator_reference_no_height
    ReferenceUnavailable.NO_WEIGHT -> R.string.indicator_reference_no_weight
    ReferenceUnavailable.NO_REFERENCE, null -> R.string.indicator_reference_none
    ReferenceUnavailable.INVALID_VALUE -> R.string.indicator_no_reliable_short
}

@Composable
private fun PersonalHistoryIndicatorBlock(indicator: PersonalHistoryIndicator) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            stringResource(R.string.indicator_personal_history_n, indicator.sampleCount),
            style = MaterialTheme.typography.labelSmall,
            color = BridgePalette.cyan,
        )
        PersonalHistoryBar(indicator)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            PersonalStat(stringResource(R.string.indicator_min), indicator.minimum)
            PersonalStat(stringResource(R.string.indicator_median), indicator.median)
            PersonalStat(stringResource(R.string.indicator_max), indicator.maximum)
        }
    }
}

@Composable
private fun PersonalStat(label: String, value: Double) {
    Text(
        "$label ${formatDecimal(value)}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun PersonalHistoryBar(indicator: PersonalHistoryIndicator) {
    Canvas(Modifier.fillMaxWidth().height(24.dp)) {
        val left = 2.dp.toPx()
        val right = size.width - 2.dp.toPx()
        val width = (right - left).coerceAtLeast(1f)
        val top = 9.dp.toPx()
        val barHeight = 7.dp.toPx()
        drawRoundRect(
            BridgePalette.surfaceHighlight,
            Offset(left, top),
            Size(width, barHeight),
            CornerRadius(barHeight / 2f),
        )
        drawRoundRect(
            personalBlue.copy(alpha = 0.38f),
            Offset(left, top),
            Size(width, barHeight),
            CornerRadius(barHeight / 2f),
        )
        val markerX = left + width * MetricEvidenceLogic.fraction(indicator.value, indicator.minimum, indicator.maximum)
        val triangle = Path().apply {
            moveTo(markerX - 4.dp.toPx(), top - 5.dp.toPx())
            lineTo(markerX + 4.dp.toPx(), top - 5.dp.toPx())
            lineTo(markerX, top - 1.dp.toPx())
            close()
        }
        drawPath(triangle, personalPurple)
        drawLine(personalPurple, Offset(markerX, top), Offset(markerX, top + barHeight), strokeWidth = 2.dp.toPx())
    }
}

@Composable
private fun ReferenceEvidenceBlock(indicator: ReferenceIndicator) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(
                    when (indicator.evidenceClass) {
                        EvidenceClass.CLINICAL -> R.string.indicator_reference_bmi
                        EvidenceClass.CLINICAL_DERIVED -> R.string.indicator_reference_weight
                        EvidenceClass.MANUFACTURER -> R.string.indicator_reference_vfi
                        EvidenceClass.RESEARCH -> R.string.indicator_reference_gallagher
                    },
                ),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = evidenceTint(indicator.evidenceClass),
            )
            indicator.category?.let {
                Text(stringResource(it.labelRes), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            }
        }
        ReferenceEvidenceBar(indicator)
        indicator.normalLow?.let { low ->
            val high = indicator.normalHigh
            if (high != null && indicator.metric == DetailMetric.WEIGHT) {
                Text(
                    stringResource(
                        R.string.indicator_weight_interval_numeric,
                        formatDecimal(low),
                        formatDecimal(high),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (indicator.evidenceClass == EvidenceClass.RESEARCH && indicator.researchMarkers.size == 3) {
            Text(
                stringResource(
                    R.string.indicator_gallagher_markers,
                    formatDecimal(indicator.researchMarkers[0]),
                    formatDecimal(indicator.researchMarkers[1]),
                    formatDecimal(indicator.researchMarkers[2]),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = researchMagenta,
            )
        }
        Text(
            stringResource(
                when {
                    indicator.evidenceClass == EvidenceClass.CLINICAL -> R.string.reference_bmi_adult_note
                    indicator.evidenceClass == EvidenceClass.CLINICAL_DERIVED -> R.string.indicator_weight_note
                    indicator.evidenceClass == EvidenceClass.RESEARCH && indicator.metric == DetailMetric.FAT_MASS -> R.string.indicator_gallagher_fat_mass_note
                    indicator.evidenceClass == EvidenceClass.RESEARCH -> R.string.indicator_gallagher_note
                    else -> R.string.indicator_vfi_note
                },
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun evidenceTint(evidence: EvidenceClass): Color = when (evidence) {
    EvidenceClass.CLINICAL -> BridgePalette.green
    EvidenceClass.CLINICAL_DERIVED -> derivedBlue
    EvidenceClass.MANUFACTURER -> manufacturerPurple
    EvidenceClass.RESEARCH -> researchMagenta
}

@Composable
private fun ReferenceEvidenceBar(indicator: ReferenceIndicator) {
    Canvas(Modifier.fillMaxWidth().height(24.dp)) {
        val left = 2.dp.toPx()
        val right = size.width - 2.dp.toPx()
        val width = (right - left).coerceAtLeast(1f)
        val top = 9.dp.toPx()
        val barHeight = 7.dp.toPx()
        drawRoundRect(
            BridgePalette.outline.copy(alpha = 0.35f),
            Offset(left, top),
            Size(width, barHeight),
            CornerRadius(barHeight / 2f),
        )
        fun x(value: Double): Float = left + width * MetricEvidenceLogic.fraction(value, indicator.scaleLow, indicator.scaleHigh)
        fun segment(start: Float, end: Float, color: Color) {
            if (end > start) drawRect(color, Offset(start, top), Size(end - start, barHeight))
        }
        when (indicator.evidenceClass) {
            EvidenceClass.CLINICAL -> {
                val normalLow = indicator.normalLow ?: return@Canvas
                val normalHigh = indicator.normalHigh ?: return@Canvas
                segment(left, x(normalLow), ReferenceCategory.LOW.color())
                segment(x(normalLow), x(normalHigh), ReferenceCategory.NORMAL.color())
                segment(x(normalHigh), x(30.0), ReferenceCategory.ABOVE.color())
                segment(x(30.0), right, ReferenceCategory.HIGH.color())
            }
            EvidenceClass.CLINICAL_DERIVED -> {
                val normalLow = indicator.normalLow ?: return@Canvas
                val normalHigh = indicator.normalHigh ?: return@Canvas
                segment(x(normalLow), x(normalHigh), derivedBlue.copy(alpha = 0.55f))
            }
            EvidenceClass.MANUFACTURER -> {
                val normalHigh = indicator.normalHigh ?: return@Canvas
                segment(left, x(normalHigh), manufacturerPurple.copy(alpha = 0.60f))
                segment(x(normalHigh), right, manufacturerOrange.copy(alpha = 0.55f))
            }
            EvidenceClass.RESEARCH -> {
                // Research markers are thresholds, not healthy/abnormal categories.
                indicator.researchMarkers.forEach { marker ->
                    val markerX = x(marker)
                    drawLine(researchMagenta, Offset(markerX, top - 2.dp.toPx()), Offset(markerX, top + barHeight + 2.dp.toPx()), strokeWidth = 1.5.dp.toPx())
                }
            }
        }
        val markerX = x(indicator.value)
        val markerColor = when (indicator.evidenceClass) {
            EvidenceClass.CLINICAL -> indicator.category?.color() ?: BridgePalette.text
            EvidenceClass.CLINICAL_DERIVED -> derivedBlue
            EvidenceClass.MANUFACTURER -> manufacturerPurple
            EvidenceClass.RESEARCH -> researchMagenta
        }
        val triangle = Path().apply {
            moveTo(markerX - 4.dp.toPx(), top - 5.dp.toPx())
            lineTo(markerX + 4.dp.toPx(), top - 5.dp.toPx())
            lineTo(markerX, top - 1.dp.toPx())
            close()
        }
        drawPath(triangle, markerColor)
        drawLine(BridgePalette.text, Offset(markerX, top), Offset(markerX, top + barHeight), strokeWidth = 2.dp.toPx())
    }
}

@Composable
internal fun IndicatorLegend(indicators: List<DualMetricIndicators>) {
    val references = indicators.mapNotNull { it.reference }
    val hasPersonal = indicators.any { it.personal != null }
    if (!hasPersonal && references.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.indicator_legend_title), style = MaterialTheme.typography.labelMedium)
        if (hasPersonal) {
            LegendLine(
                colors = listOf(personalBlue, personalPurple),
                text = stringResource(R.string.indicator_legend_personal),
            )
        }
        if (references.any { it.evidenceClass == EvidenceClass.CLINICAL }) {
            LegendLine(colors = emptyList(), text = stringResource(R.string.indicator_legend_bmi))
            listOf(ReferenceCategory.LOW, ReferenceCategory.NORMAL, ReferenceCategory.ABOVE, ReferenceCategory.HIGH).forEach { category ->
                Row(
                    Modifier.padding(start = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LegendSwatch(category.color())
                    Text(stringResource(category.labelRes), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (references.any { it.evidenceClass == EvidenceClass.CLINICAL_DERIVED }) {
            LegendLine(colors = listOf(derivedBlue), text = stringResource(R.string.indicator_legend_weight))
        }
        if (references.any { it.evidenceClass == EvidenceClass.MANUFACTURER }) {
            LegendLine(colors = listOf(manufacturerPurple, manufacturerOrange), text = stringResource(R.string.indicator_legend_vfi))
        }
        if (references.any { it.evidenceClass == EvidenceClass.RESEARCH }) {
            LegendLine(colors = listOf(researchMagenta), text = stringResource(R.string.indicator_legend_gallagher))
        }
        if (indicators.any { it.referenceUnavailable == ReferenceUnavailable.NO_REFERENCE }) {
            LegendLine(colors = emptyList(), text = stringResource(R.string.indicator_legend_no_reference))
        }
    }
}

@Composable
private fun LegendLine(colors: List<Color>, text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
        Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            colors.forEach { LegendSwatch(it) }
        }
        Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LegendSwatch(color: Color) {
    Canvas(Modifier.size(14.dp, 7.dp)) {
        drawRoundRect(color, cornerRadius = CornerRadius(size.height / 2f))
    }
}
