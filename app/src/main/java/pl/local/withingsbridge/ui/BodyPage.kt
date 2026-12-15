package pl.local.withingsbridge.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementHistoryGrouper
import pl.local.withingsbridge.data.ProfileHeightChange
import pl.local.withingsbridge.data.ProfileHeightTimeline

@Composable
private fun BodyMetric.label(): String = stringResource(
    when (this) {
        BodyMetric.FAT -> R.string.metric_body_fat
        BodyMetric.LEAN -> R.string.metric_lean
        BodyMetric.WATER -> R.string.metric_water
        BodyMetric.BONE -> R.string.metric_bone
    },
)

private fun BodyMetric.glow(): Color = when (this) {
    BodyMetric.FAT -> BridgePalette.blue
    BodyMetric.LEAN -> BridgePalette.cyan
    BodyMetric.WATER -> BridgePalette.cyanBright
    BodyMetric.BONE -> BridgePalette.teal
}

@Composable
internal fun BodyPage(
    measurements: List<MeasurementEntity>,
    profiles: List<LocalProfile>,
    selection: ProfileSelection,
    onSelectProfile: (ProfileSelection) -> Unit,
    heightHistory: List<ProfileHeightChange> = emptyList(),
) {
    val records = remember(measurements, selection) { ProfileSelectionLogic.filter(measurements, selection) }
    val latestGroup = remember(records) { MeasurementHistoryGrouper.group(records).firstOrNull() }
    val available = remember(latestGroup) { latestGroup?.let { BodyReadings.from(it.records) }.orEmpty() }
    var chosen by rememberSaveable { mutableStateOf(BodyMetric.FAT.name) }
    val current = BodyReadings.current(available, chosen)
    val selectedProfile = (selection as? ProfileSelection.Named)?.let { sel -> profiles.firstOrNull { it.name == sel.name } }
    val heightAt = remember(heightHistory, selectedProfile?.name, selectedProfile?.heightCm) {
        ProfileHeightTimeline.resolver(heightHistory, selectedProfile?.name, selectedProfile?.heightCm)
    }
    val bmi = latestGroup?.let { group ->
        group.records.firstNotNullOfOrNull { it.weightKg }?.let { weight ->
            MeasurementDetails.bmi(weight, heightAt(group.measuredAtMillis))
        }
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = BridgeSpacing.page, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProfileSelector(profiles, selection, onSelectProfile)
        BridgeCard(featured = true) {
            Text(stringResource(R.string.body_title), style = MaterialTheme.typography.titleLarge)
            if (current == null) {
                Text(stringResource(R.string.body_no_data), color = MaterialTheme.colorScheme.onSurfaceVariant)
                BodySilhouette(BridgePalette.cyan, 0.25f, Modifier.align(Alignment.CenterHorizontally).height(260.dp).fillMaxWidth())
            } else {
                val animated = rememberAnimationsEnabled()
                val glow by animateFloatAsState(0.55f, tween(if (animated) 600 else 0), label = "bodyGlow")
                BodySilhouette(current.metric.glow(), glow, Modifier.align(Alignment.CenterHorizontally).height(300.dp).fillMaxWidth())
                Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(formatDecimal(current.value), style = MaterialTheme.typography.displayMedium, color = current.metric.glow())
                    Text(current.unit, modifier = Modifier.padding(bottom = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(current.metric.label(), modifier = Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.titleMedium)
                if (current.derived) Text(stringResource(R.string.badge_derived), modifier = Modifier.align(Alignment.CenterHorizontally), color = BridgePalette.teal, style = MaterialTheme.typography.labelMedium)
                BodyMetricSelector(available, current.metric) { chosen = it.name }
            }
            Text(stringResource(R.string.body_caption), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (available.any { it.metric == BodyMetric.FAT || it.metric == BodyMetric.LEAN || it.metric == BodyMetric.WATER }) {
                Text(stringResource(R.string.detail_bia_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (bmi != null) {
            BridgeCard {
                Text(stringResource(R.string.metric_bmi), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(formatDecimal(bmi), style = MaterialTheme.typography.headlineMedium)
                StatusBadge(stringResource(R.string.badge_derived_height))
                Text(stringResource(R.string.body_bmi_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}


/**
 * Metric picker laid out as a grid (two buttons per row, one per row with large system fonts) so that
 * every label stays fully visible in Polish and English. Metrics the scale did not send are shown dimmed
 * and cannot be selected; nothing is shrunk or clipped.
 */
@Composable
private fun BodyMetricSelector(available: List<BodyReading>, selected: BodyMetric, onSelect: (BodyMetric) -> Unit) {
    val description = stringResource(R.string.body_selector_cd)
    val perRow = if (isLargeText) 1 else 2
    Column(
        Modifier.fillMaxWidth().semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BodyMetric.entries.chunked(perRow).forEach { rowMetrics ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowMetrics.forEach { metric ->
                    MetricChoiceButton(
                        label = metric.label(),
                        selected = metric == selected,
                        enabled = available.any { it.metric == metric },
                        accent = metric.glow(),
                        onClick = { onSelect(metric) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricChoiceButton(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val container by androidx.compose.animation.animateColorAsState(
        if (selected) accent.copy(alpha = 0.22f) else BridgePalette.backgroundLift.copy(alpha = 0.6f),
        label = "metricButtonBg",
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 52.dp).border(if (selected) 1.5.dp else 1.dp, if (selected) accent else BridgePalette.outline.copy(alpha = 0.7f), shape),
        shape = shape,
        color = container,
    ) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                textAlign = TextAlign.Center,
                maxLines = 2,
                style = MaterialTheme.typography.labelLarge,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    selected -> BridgePalette.text
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}
