package pl.local.withingsbridge.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.AnalysisMetric
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementAnalysis
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementHistoryGrouper
import pl.local.withingsbridge.data.ProfileHeightChange
import pl.local.withingsbridge.data.ProfileHeightTimeline

private data class BodyCardSpec(
    val labelRes: Int,
    val value: String,
    val unit: String,
    val derived: Boolean,
    val iconRes: Int,
    val accent: Color,
    val metric: BodyMetric?,
)

private fun BodyMetric.analysisMetric(): AnalysisMetric = when (this) {
    BodyMetric.FAT -> AnalysisMetric.BODY_FAT
    BodyMetric.LEAN -> AnalysisMetric.LEAN_MASS
    BodyMetric.WATER -> AnalysisMetric.WATER_MASS
    BodyMetric.BONE -> AnalysisMetric.BONE_MASS
}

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

/**
 * Body composition is shown only from the selected profile's stored whole-body readings. The silhouette is a
 * supplied illustration selected by explicit profile sex; it never represents regional sensor data.
 */
@Composable
internal fun BodyPage(
    measurements: List<MeasurementEntity>,
    profiles: List<LocalProfile>,
    selection: ProfileSelection,
    onSelectProfile: (ProfileSelection) -> Unit,
    heightHistory: List<ProfileHeightChange> = emptyList(),
    onOpenTrends: () -> Unit = {},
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
    val silhouette = remember(selection, profiles) {
        BodySilhouetteSelectionLogic.forSelection(selection, profiles)
    }
    val bmi = latestGroup?.let { group ->
        group.records.firstNotNullOfOrNull { it.weightKg }?.let { weight ->
            MeasurementDetails.bmi(weight, heightAt(group.measuredAtMillis))
        }
    }
    val cards = buildBodyCards(latestGroup, bmi)
    val trendMetric = current?.metric?.analysisMetric()
    val trendPoints = remember(records, trendMetric, heightAt) {
        if (trendMetric == null) emptyList() else MeasurementAnalysis.points(records, trendMetric, heightAt)
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = BridgeSpacing.page, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProfileSelector(profiles, selection, onSelectProfile)
        BridgeCard(featured = true) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.body_title), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            }
            if (cards.isEmpty()) {
                Text(stringResource(R.string.body_no_data), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (silhouette != null) {
                    BodySilhouette(
                        asset = silhouette,
                        modifier = Modifier.align(Alignment.CenterHorizontally).height(240.dp).fillMaxWidth(),
                    )
                }
            } else {
                BodyCompositionContent(
                    cards = cards,
                    silhouette = silhouette,
                    selected = current?.metric,
                    onSelect = { metric -> chosen = metric.name },
                )
                if (available.isNotEmpty()) {
                    BodyMetricSelector(available, current?.metric) { chosen = it.name }
                }
            }
            Text(stringResource(R.string.body_caption), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (available.any { it.metric == BodyMetric.FAT || it.metric == BodyMetric.LEAN || it.metric == BodyMetric.WATER }) {
                Text(stringResource(R.string.detail_bia_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (bmi != null) {
                Text(stringResource(R.string.body_bmi_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (trendMetric != null && trendPoints.size >= 2) {
            BridgeCard {
                Text(stringResource(R.string.body_trend_title), style = MaterialTheme.typography.titleMedium)
                Sparkline(trendPoints.takeLast(30), Modifier.height(72.dp))
                OutlinedButton(onClick = onOpenTrends, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.nav_trends))
                }
            }
        }
    }
}

private fun buildBodyCards(
    latestGroup: pl.local.withingsbridge.data.MeasurementHistoryGroup?,
    bmi: Double?,
): List<BodyCardSpec> {
    val records = latestGroup?.records.orEmpty()
    val cards = mutableListOf<BodyCardSpec>()
    records.firstOrNull { it.bodyFatPercent != null }?.let { record ->
        cards += BodyCardSpec(
            labelRes = R.string.metric_body_fat,
            value = formatDecimal(record.bodyFatPercent!!),
            unit = "%",
            derived = record.bodyFatPercentDerived,
            iconRes = R.drawable.ic_metric_body_fat,
            accent = BodyMetric.FAT.glow(),
            metric = BodyMetric.FAT,
        )
    }
    records.firstOrNull { it.leanMassKg != null }?.let { record ->
        cards += BodyCardSpec(
            labelRes = R.string.metric_lean,
            value = formatDecimal(record.leanMassKg!!),
            unit = "kg",
            derived = record.leanMassDerived,
            iconRes = R.drawable.ic_metric_lean,
            accent = BodyMetric.LEAN.glow(),
            metric = BodyMetric.LEAN,
        )
    }
    records.firstNotNullOfOrNull { it.muscleMassKg }?.let { value ->
        cards += BodyCardSpec(
            labelRes = R.string.metric_muscle,
            value = formatDecimal(value),
            unit = "kg",
            derived = false,
            iconRes = R.drawable.ic_metric_muscle,
            accent = BridgePalette.teal,
            metric = null,
        )
    }
    records.firstNotNullOfOrNull { it.waterMassKg }?.let { value ->
        cards += BodyCardSpec(
            labelRes = R.string.metric_water,
            value = formatDecimal(value),
            unit = "kg",
            derived = false,
            iconRes = R.drawable.ic_metric_water,
            accent = BodyMetric.WATER.glow(),
            metric = BodyMetric.WATER,
        )
    }
    records.firstNotNullOfOrNull { it.boneMassKg }?.let { value ->
        cards += BodyCardSpec(
            labelRes = R.string.metric_bone,
            value = formatDecimal(value),
            unit = "kg",
            derived = false,
            iconRes = R.drawable.ic_metric_bone,
            accent = BodyMetric.BONE.glow(),
            metric = BodyMetric.BONE,
        )
    }
    if (bmi != null) {
        cards += BodyCardSpec(
            labelRes = R.string.metric_bmi,
            value = formatDecimal(bmi),
            unit = "",
            derived = true,
            iconRes = R.drawable.ic_metric_bmi,
            accent = BridgePalette.cyan,
            metric = null,
        )
    }
    return cards
}

@Composable
private fun BodyCompositionContent(
    cards: List<BodyCardSpec>,
    silhouette: BodySilhouetteAsset?,
    selected: BodyMetric?,
    onSelect: (BodyMetric) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val sideLayout = silhouette != null && cards.size >= 4 && !isLargeText && maxWidth >= 330.dp
        if (sideLayout) {
            val left = cards.filterIndexed { index, _ -> index % 2 == 0 }
            val right = cards.filterIndexed { index, _ -> index % 2 == 1 }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    left.forEach { card -> BodyMetricTile(card, selected, onSelect) }
                }
                Box(
                    Modifier.weight(0.95f).heightIn(min = 320.dp, max = 380.dp).padding(horizontal = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BodySilhouette(silhouette!!, Modifier.fillMaxSize())
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    right.forEach { card -> BodyMetricTile(card, selected, onSelect) }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (silhouette != null) {
                    BodySilhouette(
                        asset = silhouette,
                        modifier = Modifier.align(Alignment.CenterHorizontally).height(260.dp).fillMaxWidth(),
                    )
                }
                BodyCardGrid(cards, selected, onSelect)
            }
        }
    }
}

@Composable
private fun BodyCardGrid(cards: List<BodyCardSpec>, selected: BodyMetric?, onSelect: (BodyMetric) -> Unit) {
    val perRow = if (isLargeText) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cards.chunked(perRow).forEach { rowCards ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowCards.forEach { card ->
                    BodyMetricTile(card, selected, onSelect, Modifier.weight(1f))
                }
                repeat(perRow - rowCards.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun BodyMetricTile(
    card: BodyCardSpec,
    selected: BodyMetric?,
    onSelect: (BodyMetric) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val isSelected = card.metric != null && card.metric == selected
    val container by animateColorAsState(
        if (isSelected) card.accent.copy(alpha = 0.18f) else BridgePalette.backgroundLift.copy(alpha = 0.58f),
        label = "bodyMetricTile",
    )
    val click = card.metric?.let { metric -> { onSelect(metric) } }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (click != null) {
                    Modifier.clickable(role = Role.Button, onClick = click)
                } else {
                    Modifier
                },
            )
            .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) card.accent else BridgePalette.outline.copy(alpha = 0.65f), shape),
        shape = shape,
        color = container,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    painter = painterResource(card.iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = card.accent,
                )
                Text(
                    stringResource(card.labelRes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    card.value,
                    style = if (isSelected) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                    color = if (isSelected) card.accent else BridgePalette.text,
                )
                if (card.unit.isNotEmpty()) {
                    Text(
                        card.unit,
                        modifier = Modifier.padding(bottom = 3.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (card.derived) {
                Text(stringResource(R.string.badge_derived), style = MaterialTheme.typography.labelSmall, color = BridgePalette.teal)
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
private fun BodyMetricSelector(available: List<BodyReading>, selected: BodyMetric?, onSelect: (BodyMetric) -> Unit) {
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
    val container by animateColorAsState(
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
