package pl.local.withingsbridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementHistoryGrouper
import pl.local.withingsbridge.data.ProfileHeightChange
import pl.local.withingsbridge.data.ProfileHeightTimeline
import kotlin.math.abs

private data class BodyCardSpec(
    val labelRes: Int,
    val value: String,
    val rawValue: Double,
    val unit: String,
    val derived: Boolean,
    val iconRes: Int,
    val accent: Color,
    val kind: BodyCardMetric,
)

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
) {
    val records = remember(measurements, selection) { ProfileSelectionLogic.filter(measurements, selection) }
    val latestGroup = remember(records) { MeasurementHistoryGrouper.group(records).firstOrNull() }
    var showInfo by rememberSaveable { mutableStateOf(false) }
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
    val cards = remember(latestGroup, bmi) { buildBodyCards(latestGroup, bmi) }
    val composition = remember(latestGroup) {
        latestGroup?.let { group ->
            BodyCompositionBreakdownLogic.calculate(
                weightKg = group.records.firstNotNullOfOrNull { it.weightKg },
                bodyFatPercent = group.records.firstNotNullOfOrNull { it.bodyFatPercent },
                muscleMassKg = group.records.firstNotNullOfOrNull { it.muscleMassKg },
                boneMassKg = group.records.firstNotNullOfOrNull { it.boneMassKg },
            )
        }
    }
    val previousByMetric = remember(records, latestGroup?.key, heightAt) {
        val groupKey = latestGroup?.key ?: return@remember emptyMap()
        BodyCardMetric.entries.associateWith { metric ->
            BodyComparisonLogic.previousFor(records, groupKey, metric, heightAt)
        }
    }
    val comparisons = remember(cards, previousByMetric) {
        cards.associate { card ->
            card.kind to BodyComparisonLogic.compare(card.rawValue, previousByMetric[card.kind], card.kind.deltaUnit)
        }
    }
    val hasBiaNote = cards.any { card ->
        card.kind == BodyCardMetric.FAT || card.kind == BodyCardMetric.LEAN || card.kind == BodyCardMetric.WATER
    }
    val hasBmiNote = bmi != null

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = BridgeSpacing.page, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProfileSelector(profiles, selection, onSelectProfile)
        BridgeCard(featured = true, contentPadding = 12.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.body_title), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (hasBiaNote || hasBmiNote) {
                    val infoDescription = stringResource(R.string.body_info_cd)
                    TextButton(
                        onClick = { showInfo = true },
                        modifier = Modifier.size(40.dp).semantics { contentDescription = infoDescription },
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text("i", style = MaterialTheme.typography.titleMedium, color = BridgePalette.cyan)
                    }
                }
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
                    comparisons = comparisons,
                    silhouette = silhouette,
                )
                composition?.let { BodyCompositionBarSection(it) }
            }
        }
        if (showInfo && (hasBiaNote || hasBmiNote)) {
            AlertDialog(
                onDismissRequest = { showInfo = false },
                title = { Text(stringResource(R.string.body_info_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (hasBiaNote) {
                            Text(
                                stringResource(R.string.detail_bia_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (hasBmiNote) {
                            Text(
                                stringResource(R.string.body_bmi_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showInfo = false }) {
                        Text(stringResource(R.string.metric_info_close))
                    }
                },
            )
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
        val value = record.bodyFatPercent!!
        cards += BodyCardSpec(
            labelRes = R.string.metric_body_fat,
            value = formatDecimal(value),
            rawValue = value,
            unit = "%",
            derived = record.bodyFatPercentDerived,
            iconRes = R.drawable.ic_metric_body_fat,
            accent = BridgePalette.blue,
            kind = BodyCardMetric.FAT,
        )
    }
    records.firstOrNull { it.leanMassKg != null }?.let { record ->
        val value = record.leanMassKg!!
        cards += BodyCardSpec(
            labelRes = R.string.metric_lean,
            value = formatDecimal(value),
            rawValue = value,
            unit = "kg",
            derived = record.leanMassDerived,
            iconRes = R.drawable.ic_metric_lean,
            accent = BridgePalette.cyan,
            kind = BodyCardMetric.LEAN,
        )
    }
    records.firstNotNullOfOrNull { it.muscleMassKg }?.let { value ->
        cards += BodyCardSpec(
            labelRes = R.string.metric_muscle,
            value = formatDecimal(value),
            rawValue = value,
            unit = "kg",
            derived = false,
            iconRes = R.drawable.ic_metric_muscle,
            accent = BridgePalette.teal,
            kind = BodyCardMetric.MUSCLE,
        )
    }
    records.firstNotNullOfOrNull { it.waterMassKg }?.let { value ->
        cards += BodyCardSpec(
            labelRes = R.string.metric_water,
            value = formatDecimal(value),
            rawValue = value,
            unit = "kg",
            derived = false,
            iconRes = R.drawable.ic_metric_water,
            accent = BridgePalette.cyanBright,
            kind = BodyCardMetric.WATER,
        )
    }
    records.firstNotNullOfOrNull { it.boneMassKg }?.let { value ->
        cards += BodyCardSpec(
            labelRes = R.string.metric_bone,
            value = formatDecimal(value),
            rawValue = value,
            unit = "kg",
            derived = false,
            iconRes = R.drawable.ic_metric_bone,
            accent = BridgePalette.teal,
            kind = BodyCardMetric.BONE,
        )
    }
    if (bmi != null) {
        cards += BodyCardSpec(
            labelRes = R.string.metric_bmi,
            value = formatDecimal(bmi),
            rawValue = bmi,
            unit = "",
            derived = true,
            iconRes = R.drawable.ic_metric_bmi,
            accent = BridgePalette.cyan,
            kind = BodyCardMetric.BMI,
        )
    }
    return cards
}

@Composable
private fun BodyCompositionContent(
    cards: List<BodyCardSpec>,
    comparisons: Map<BodyCardMetric, BodyComparison?>,
    silhouette: BodySilhouetteAsset?,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableWidthDp = maxWidth.value
        val sideLayout = silhouette != null &&
            BodyLayoutPolicy.useSideColumns(cards.size, availableWidthDp, isLargeText)
        if (sideLayout) {
            val left = cards.filterIndexed { index, _ -> index % 2 == 0 }
            val right = cards.filterIndexed { index, _ -> index % 2 == 1 }
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    left.forEach { card -> BodyMetricTile(card, comparisons[card.kind]) }
                }
                Box(
                    Modifier.weight(1.23f).fillMaxHeight().heightIn(min = 300.dp).padding(horizontal = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BodySilhouette(silhouette!!, Modifier.fillMaxSize())
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    right.forEach { card -> BodyMetricTile(card, comparisons[card.kind]) }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (silhouette != null) {
                    BodySilhouette(
                        asset = silhouette,
                        modifier = Modifier.align(Alignment.CenterHorizontally).height(260.dp).fillMaxWidth(),
                    )
                }
                BodyCardGrid(
                    cards = cards,
                    comparisons = comparisons,
                    columns = BodyLayoutPolicy.fallbackGridColumns(availableWidthDp, isLargeText),
                )
            }
        }
    }
}

@Composable
private fun BodyCardGrid(
    cards: List<BodyCardSpec>,
    comparisons: Map<BodyCardMetric, BodyComparison?>,
    columns: Int,
) {
    val perRow = columns.coerceIn(1, 2)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        cards.chunked(perRow).forEach { rowCards ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowCards.forEach { card ->
                    BodyMetricTile(card, comparisons[card.kind], Modifier.weight(1f))
                }
                repeat(perRow - rowCards.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun BodyCompositionBarSection(breakdown: BodyCompositionBreakdown) {
    val description = stringResource(R.string.body_composition_bar_cd)
    val fatColor = Color(0xFFB795FF)
    val muscleColor = BridgePalette.cyanBright
    val boneColor = BridgePalette.green
    fun colorFor(component: BodyCompositionComponent): Color = when (component) {
        BodyCompositionComponent.FAT -> fatColor
        BodyCompositionComponent.MUSCLE -> muscleColor
        BodyCompositionComponent.BONE -> boneColor
    }
    val shape = RoundedCornerShape(50)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(17.dp)
            .clip(shape)
            .semantics { contentDescription = description },
    ) {
        var x = 0f
        breakdown.segments.forEach { item ->
            val segment = size.width * item.fraction.coerceIn(0f, 1f)
            if (segment > 0f) {
                drawRect(colorFor(item.component), topLeft = Offset(x, 0f), size = Size(segment, size.height))
                x += segment
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        breakdown.segments.forEach { item ->
            val label = when (item.component) {
                BodyCompositionComponent.FAT -> stringResource(R.string.body_bar_fat)
                BodyCompositionComponent.MUSCLE -> stringResource(R.string.body_bar_muscle)
                BodyCompositionComponent.BONE -> stringResource(R.string.body_bar_bone)
            }
            BodyCompositionLegendItem(
                color = colorFor(item.component),
                label = label,
                percent = item.percent,
                modifier = Modifier.weight(1f),
            )
        }
    }
    Text(
        stringResource(R.string.body_bar_note),
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

@Composable
private fun BodyCompositionLegendItem(
    color: Color,
    label: String,
    percent: Double,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(8.dp)
                .clip(RoundedCornerShape(50))
                .background(color),
        )
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                "${formatDecimal(percent)} %",
                style = MaterialTheme.typography.labelLarge,
                color = BridgePalette.text,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BodyMetricTile(
    card: BodyCardSpec,
    comparison: BodyComparison?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val fill = Brush.linearGradient(
        listOf(
            BridgePalette.surfaceRaised.copy(alpha = 0.78f),
            BridgePalette.surface.copy(alpha = 0.58f),
            BridgePalette.backgroundLift.copy(alpha = 0.78f),
        ),
    )
    val edge = Brush.linearGradient(
        listOf(BridgePalette.cyan.copy(alpha = 0.42f), BridgePalette.outline.copy(alpha = 0.55f)),
    )
    Surface(
        modifier = modifier.fillMaxWidth().border(1.dp, edge, shape),
        shape = shape,
        color = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(
            Modifier.background(fill, shape).padding(horizontal = 5.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    painter = painterResource(card.iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = card.accent,
                )
                Text(
                    stringResource(card.labelRes),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    card.value,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleLarge,
                    color = BridgePalette.text,
                    maxLines = 1,
                )
                if (card.unit.isNotEmpty()) {
                    Text(
                        card.unit,
                        modifier = Modifier.padding(bottom = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            if (card.derived) {
                Text(stringResource(R.string.badge_derived), style = MaterialTheme.typography.labelSmall, color = BridgePalette.teal)
            }
            BodyComparisonLines(comparison, card.kind.deltaUnit)
        }
    }
}

@Composable
private fun BodyComparisonLines(comparison: BodyComparison?, unit: BodyDeltaUnit) {
    if (comparison == null) {
        Text(
            stringResource(R.string.body_delta_first),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    if (BodyComparisonLogic.isUnchanged(comparison.difference)) {
        Text(
            stringResource(R.string.body_delta_unchanged),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val direction = if (comparison.difference > 0.0) "↑" else "↓"
    val sign = if (comparison.difference > 0.0) "+" else "−"
    val suffix = when (unit) {
        BodyDeltaUnit.PERCENTAGE_POINTS -> " p.p."
        BodyDeltaUnit.KILOGRAMS -> " kg"
        BodyDeltaUnit.NONE -> ""
    }
    Text(
        "$direction $sign${formatDecimal(abs(comparison.difference))}$suffix",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        stringResource(R.string.body_delta_vs_previous),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
