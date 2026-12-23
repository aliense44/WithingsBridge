package pl.local.withingsbridge.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R

@Composable
private fun InfoHeading(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = BridgePalette.cyan)
}

@Composable
private fun InfoText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SourceLink(name: String, url: String?) {
    InfoText(name)
    if (url != null) {
        val uriHandler = LocalUriHandler.current
        Text(
            url,
            modifier = Modifier.clickable { runCatching { uriHandler.openUri(url) } },
            style = MaterialTheme.typography.labelSmall,
            color = BridgePalette.cyan,
        )
    }
}

@Composable
private fun ReferenceSource(indicator: ReferenceIndicator) {
    when (indicator.evidenceClass) {
        EvidenceClass.CLINICAL -> SourceLink(
            stringResource(R.string.metric_source_cdc_name),
            ReferenceRanges.BMI_SOURCE_URL,
        )
        EvidenceClass.CLINICAL_DERIVED -> SourceLink(
            stringResource(R.string.metric_source_cdc_name),
            ReferenceRanges.BMI_SOURCE_URL,
        )
        EvidenceClass.MANUFACTURER -> SourceLink(stringResource(R.string.metric_source_withings_name), null)
        EvidenceClass.MANUFACTURER_OBSERVED -> SourceLink(stringResource(R.string.metric_source_withings_observed_name), null)
        EvidenceClass.RESEARCH -> SourceLink(
            stringResource(R.string.metric_source_gallagher_name),
            ReferenceModels.GALLAGHER_SOURCE_URL,
        )
    }
}

@Composable
private fun MethodText(row: DetailRow) {
    when (row.metric) {
        DetailMetric.WEIGHT -> InfoText(stringResource(R.string.metric_info_weight_method))
        DetailMetric.BMI -> InfoText(stringResource(R.string.metric_info_bmi_method))
        DetailMetric.BODY_FAT -> InfoText(stringResource(R.string.metric_info_body_fat_method))
        DetailMetric.FAT_MASS -> InfoText(stringResource(R.string.metric_info_fat_mass_method))
        DetailMetric.BMR -> InfoText(stringResource(R.string.metric_info_bmr_method))
        DetailMetric.VISCERAL_FAT -> InfoText(stringResource(R.string.metric_info_vfi_method))
        else -> InfoText(stringResource(R.string.metric_info_scale_method))
    }
}

@Composable
private fun PersonalInfo(row: DetailRow, indicators: DualMetricIndicators) {
    val personal = indicators.personal
    if (personal == null) {
        InfoText(
            stringResource(
                when (indicators.personalUnavailable) {
                    PersonalUnavailable.NO_PROFILE -> R.string.indicator_personal_no_profile
                    PersonalUnavailable.INSUFFICIENT_HISTORY -> R.string.indicator_personal_not_enough
                    PersonalUnavailable.INVALID_VALUE, null -> R.string.indicator_no_reliable
                },
            ),
        )
        return
    }
    InfoText(stringResource(R.string.indicator_legend_personal))
    InfoText(stringResource(R.string.indicator_personal_history_n, personal.sampleCount))
    InfoText(
        stringResource(
            R.string.metric_info_personal_values,
            formatDetailValue(DetailRow(row.metric, personal.minimum, row.source)),
            formatDetailValue(DetailRow(row.metric, personal.median, row.source)),
            formatDetailValue(DetailRow(row.metric, personal.maximum, row.source)),
            formatDetailValue(DetailRow(row.metric, personal.value, row.source)),
        ),
    )
}

@Composable
private fun ReferenceInfo(indicators: DualMetricIndicators) {
    val indicator = indicators.reference
    if (indicator == null) {
        InfoText(stringResource(referenceUnavailableText(indicators.referenceUnavailable)))
        return
    }
    Text(
        shortReferenceStatus(indicator),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
    )
    InfoText(stringResource(R.string.metric_info_marker))
    when (indicator.evidenceClass) {
        EvidenceClass.CLINICAL -> {
            InfoText(stringResource(R.string.metric_info_bmi_thresholds))
            InfoText(stringResource(R.string.indicator_legend_bmi))
        }
        EvidenceClass.CLINICAL_DERIVED -> {
            InfoText(stringResource(R.string.indicator_legend_weight))
            val low = indicator.normalLow
            val high = indicator.normalHigh
            val highStart = indicator.highStart
            if (low != null && high != null && highStart != null) {
                InfoText(
                    stringResource(
                        R.string.metric_info_weight_thresholds,
                        formatDecimal(low),
                        formatDecimal(high),
                        formatDecimal(highStart),
                    ),
                )
            }
        }
        EvidenceClass.MANUFACTURER -> InfoText(stringResource(R.string.indicator_legend_vfi))
        EvidenceClass.MANUFACTURER_OBSERVED -> {
            InfoText(stringResource(R.string.indicator_legend_wbs13_observed))
            val low = indicator.normalLow
            val high = indicator.normalHigh
            if (low != null && high != null) {
                InfoText(stringResource(R.string.metric_info_wbs13_thresholds, formatDecimal(low), formatDecimal(high)))
            }
            indicator.observedProfileDescription?.let {
                InfoText(stringResource(R.string.metric_info_wbs13_profile_scope, it))
            }
        }
        EvidenceClass.RESEARCH -> {
            InfoText(stringResource(R.string.indicator_legend_gallagher))
            if (indicator.researchMarkers.size == 3) {
                InfoText(
                    stringResource(
                        R.string.indicator_gallagher_markers,
                        formatDecimal(indicator.researchMarkers[0]),
                        formatDecimal(indicator.researchMarkers[1]),
                        formatDecimal(indicator.researchMarkers[2]),
                    ),
                )
            }
        }
    }
    ReferenceSource(indicator)
}

@Composable
private fun LimitationTexts(row: DetailRow, indicators: DualMetricIndicators) {
    when (row.metric) {
        DetailMetric.WEIGHT -> InfoText(stringResource(R.string.indicator_weight_note))
        DetailMetric.BMI -> InfoText(stringResource(R.string.reference_bmi_adult_note))
        DetailMetric.BODY_FAT -> InfoText(stringResource(R.string.indicator_gallagher_note))
        DetailMetric.FAT_MASS -> InfoText(stringResource(R.string.indicator_gallagher_fat_mass_note))
        DetailMetric.VISCERAL_FAT -> InfoText(stringResource(R.string.indicator_vfi_note))
        DetailMetric.LEAN, DetailMetric.MUSCLE, DetailMetric.WATER, DetailMetric.BONE -> {
            if (indicators.reference?.evidenceClass == EvidenceClass.MANUFACTURER_OBSERVED) {
                InfoText(stringResource(R.string.indicator_wbs13_observed_note))
            } else {
                InfoText(stringResource(R.string.metric_info_no_norm))
            }
        }
        DetailMetric.BMR -> InfoText(stringResource(R.string.metric_info_bmr_limits))
        else -> {
            if (indicators.referenceUnavailable == ReferenceUnavailable.NO_REFERENCE) {
                InfoText(stringResource(R.string.metric_info_no_norm))
            }
        }
    }
    if (row.metric in setOf(
            DetailMetric.BODY_FAT,
            DetailMetric.FAT_MASS,
            DetailMetric.LEAN,
            DetailMetric.MUSCLE,
            DetailMetric.WATER,
            DetailMetric.BONE,
        )
    ) {
        InfoText(stringResource(R.string.detail_bia_note))
    }
}

@Composable
internal fun MetricInfoDialog(row: DetailRow, indicators: DualMetricIndicators, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.metric_info_title, stringResource(row.metric.labelRes))) },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                InfoHeading(stringResource(R.string.metric_info_source_heading))
                InfoText(
                    stringResource(
                        if (row.source == ValueSource.CALCULATED) R.string.detail_source_calculated else R.string.detail_source_scale,
                    ),
                )
                InfoHeading(stringResource(R.string.metric_info_method_heading))
                MethodText(row)
                InfoHeading(stringResource(R.string.metric_info_personal_heading))
                PersonalInfo(row, indicators)
                InfoHeading(stringResource(R.string.metric_info_reference_heading))
                ReferenceInfo(indicators)
                indicators.predictive?.let { predictive ->
                    InfoHeading(stringResource(R.string.metric_info_ree_heading))
                    InfoText(stringResource(R.string.indicator_predicted_ree, formatDecimal(predictive.predictedReeKcal)))
                    SourceLink(stringResource(R.string.metric_source_mifflin_name), ReferenceModels.MIFFLIN_SOURCE_URL)
                }
                InfoHeading(stringResource(R.string.metric_info_limits_heading))
                LimitationTexts(row, indicators)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.metric_info_close))
            }
        },
    )
}
