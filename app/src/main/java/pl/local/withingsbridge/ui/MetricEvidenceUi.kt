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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R

private val personalBlue = Color(0xFF4A9DFF)
private val personalPurple = Color(0xFF9B8CFF)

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
    var showInfo by remember(row.metric) { mutableStateOf(false) }
    val metricName = stringResource(row.metric.labelRes)
    val infoDescription = stringResource(R.string.metric_info_cd, metricName)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(metricName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    TextButton(
                        onClick = { showInfo = true },
                        modifier = Modifier.size(48.dp).semantics { contentDescription = infoDescription },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    ) {
                        Text("i", style = MaterialTheme.typography.titleMedium, color = BridgePalette.cyan)
                    }
                }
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
                stringResource(
                    if (indicators.referenceUnavailable == ReferenceUnavailable.NO_REFERENCE) {
                        R.string.indicator_reference_none_short
                    } else {
                        referenceUnavailableText(indicators.referenceUnavailable)
                    },
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        if (showInfo) MetricInfoDialog(row = row, indicators = indicators, onDismiss = { showInfo = false })
    }
}

internal fun referenceUnavailableText(unavailable: ReferenceUnavailable?): Int = when (unavailable) {
    ReferenceUnavailable.NO_PROFILE -> R.string.indicator_reference_no_profile
    ReferenceUnavailable.NO_DATE_OF_BIRTH -> R.string.indicator_reference_no_dob
    ReferenceUnavailable.NO_SEX -> R.string.indicator_reference_no_sex
    ReferenceUnavailable.UNDER_TWENTY -> R.string.indicator_reference_under_twenty
    ReferenceUnavailable.OVER_SEVENTY_NINE -> R.string.indicator_reference_over_seventy_nine
    ReferenceUnavailable.NO_HEIGHT -> R.string.indicator_reference_no_height
    ReferenceUnavailable.NO_WEIGHT -> R.string.indicator_reference_no_weight
    ReferenceUnavailable.INVALID_VALUE -> R.string.indicator_no_reliable
    ReferenceUnavailable.NO_REFERENCE, null -> R.string.indicator_reference_none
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
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        ReferenceEvidenceBar(indicator)
        Text(
            shortReferenceStatus(indicator),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private fun ResearchBmiZone.zoneRes(): Int = when (this) {
    ResearchBmiZone.BELOW_18_5 -> R.string.indicator_bmi_zone_below
    ResearchBmiZone.FROM_18_5_TO_24_9 -> R.string.indicator_bmi_zone_normal
    ResearchBmiZone.FROM_25_TO_29_9 -> R.string.indicator_bmi_zone_above
    ResearchBmiZone.AT_LEAST_30 -> R.string.indicator_bmi_zone_high
}

private fun ReferenceCategory.zoneRes(): Int = when (this) {
    ReferenceCategory.LOW -> R.string.indicator_bmi_zone_below
    ReferenceCategory.BELOW -> R.string.indicator_bmi_zone_below
    ReferenceCategory.NORMAL -> R.string.indicator_bmi_zone_normal
    ReferenceCategory.ABOVE -> R.string.indicator_bmi_zone_above
    ReferenceCategory.HIGH -> R.string.indicator_bmi_zone_high
}

@Composable
internal fun shortReferenceStatus(indicator: ReferenceIndicator): String = when (indicator.evidenceClass) {
    EvidenceClass.CLINICAL -> stringResource(
        R.string.indicator_bmi_status,
        stringResource((indicator.category ?: ReferenceRanges.bmiCategory(indicator.value)).zoneRes()),
    )
    EvidenceClass.CLINICAL_DERIVED -> stringResource(
        R.string.indicator_weight_status,
        stringResource((indicator.category ?: ReferenceCategory.NORMAL).zoneRes()),
    )
    EvidenceClass.MANUFACTURER -> stringResource(
        if (indicator.category == ReferenceCategory.HIGH) R.string.indicator_vfi_status_high else R.string.indicator_vfi_status_normal,
    )
    EvidenceClass.MANUFACTURER_OBSERVED -> stringResource(
        R.string.indicator_wbs13_observed_status,
        stringResource(
            when (indicator.category ?: ReferenceCategory.NORMAL) {
                ReferenceCategory.LOW, ReferenceCategory.BELOW -> R.string.indicator_wbs13_category_low
                ReferenceCategory.NORMAL -> R.string.indicator_wbs13_category_normal
                ReferenceCategory.ABOVE, ReferenceCategory.HIGH -> R.string.indicator_wbs13_category_high
            },
        ),
    )
    EvidenceClass.RESEARCH -> {
        val zone = MetricEvidenceLogic.researchBmiZone(indicator.value, indicator.researchMarkers)
        if (zone == null) {
            stringResource(R.string.indicator_reference_none_short)
        } else {
            stringResource(R.string.indicator_gallagher_status, stringResource(zone.zoneRes()))
        }
    }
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
        fun fourBands(low: Double, referenceHigh: Double, highStart: Double) {
            segment(left, x(low), ReferenceCategory.LOW.color())
            segment(x(low), x(referenceHigh), ReferenceCategory.NORMAL.color())
            segment(x(referenceHigh), x(highStart), ReferenceCategory.ABOVE.color())
            segment(x(highStart), right, ReferenceCategory.HIGH.color())
        }
        when (indicator.evidenceClass) {
            EvidenceClass.CLINICAL, EvidenceClass.CLINICAL_DERIVED -> {
                val normalLow = indicator.normalLow ?: return@Canvas
                val normalHigh = indicator.normalHigh ?: return@Canvas
                val highStart = indicator.highStart ?: ReferenceRanges.BMI_HIGH_START
                fourBands(normalLow, normalHigh, highStart)
            }
            EvidenceClass.MANUFACTURER -> {
                val normalHigh = indicator.normalHigh ?: return@Canvas
                segment(left, x(normalHigh), ReferenceCategory.NORMAL.color())
                segment(x(normalHigh), right, ReferenceCategory.HIGH.color())
            }
            EvidenceClass.MANUFACTURER_OBSERVED -> {
                val normalLow = indicator.normalLow ?: return@Canvas
                val normalHigh = indicator.normalHigh ?: return@Canvas
                segment(left, x(normalLow), ReferenceCategory.LOW.color())
                segment(x(normalLow), x(normalHigh), ReferenceCategory.NORMAL.color())
                segment(x(normalHigh), right, ReferenceCategory.HIGH.color())
            }
            EvidenceClass.RESEARCH -> {
                if (indicator.researchMarkers.size != 3) return@Canvas
                segment(left, x(indicator.researchMarkers[0]), ReferenceCategory.LOW.color())
                segment(x(indicator.researchMarkers[0]), x(indicator.researchMarkers[1]), ReferenceCategory.NORMAL.color())
                segment(x(indicator.researchMarkers[1]), x(indicator.researchMarkers[2]), ReferenceCategory.ABOVE.color())
                segment(x(indicator.researchMarkers[2]), right, ReferenceCategory.HIGH.color())
            }
        }
        val markerX = x(indicator.value)
        val triangle = Path().apply {
            moveTo(markerX - 4.dp.toPx(), top - 5.dp.toPx())
            lineTo(markerX + 4.dp.toPx(), top - 5.dp.toPx())
            lineTo(markerX, top - 1.dp.toPx())
            close()
        }
        drawPath(triangle, BridgePalette.text)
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
        val fourReferenceColors = listOf(
            ReferenceCategory.LOW.color(),
            ReferenceCategory.NORMAL.color(),
            ReferenceCategory.ABOVE.color(),
            ReferenceCategory.HIGH.color(),
        )
        if (references.any { it.evidenceClass == EvidenceClass.CLINICAL }) {
            LegendLine(colors = fourReferenceColors, text = stringResource(R.string.indicator_legend_bmi))
        }
        if (references.any { it.evidenceClass == EvidenceClass.CLINICAL_DERIVED }) {
            LegendLine(colors = fourReferenceColors, text = stringResource(R.string.indicator_legend_weight))
        }
        if (references.any { it.evidenceClass == EvidenceClass.MANUFACTURER }) {
            LegendLine(
                colors = listOf(ReferenceCategory.NORMAL.color(), ReferenceCategory.HIGH.color()),
                text = stringResource(R.string.indicator_legend_vfi),
            )
        }
        if (references.any { it.evidenceClass == EvidenceClass.MANUFACTURER_OBSERVED }) {
            LegendLine(
                colors = listOf(ReferenceCategory.LOW.color(), ReferenceCategory.NORMAL.color(), ReferenceCategory.HIGH.color()),
                text = stringResource(R.string.indicator_legend_wbs13_observed),
            )
        }
        if (references.any { it.evidenceClass == EvidenceClass.RESEARCH }) {
            LegendLine(colors = fourReferenceColors, text = stringResource(R.string.indicator_legend_gallagher))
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
