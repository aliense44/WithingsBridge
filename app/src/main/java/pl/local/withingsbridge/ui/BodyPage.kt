package pl.local.withingsbridge.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementHistoryGrouper

/** The four whole-body values the WBS13 can deliver. None of them is, or implies, a per-segment value. */
internal enum class BodyMetric { FAT, LEAN, WATER, BONE }

private data class BodyReading(val metric: BodyMetric, val value: Double, val unit: String, val derived: Boolean)

private fun readings(records: List<MeasurementEntity>): List<BodyReading> = buildList {
    records.firstOrNull { it.bodyFatPercent != null }?.let { add(BodyReading(BodyMetric.FAT, it.bodyFatPercent!!, "%", it.bodyFatPercentDerived)) }
    records.firstOrNull { it.leanMassKg != null }?.let { add(BodyReading(BodyMetric.LEAN, it.leanMassKg!!, "kg", it.leanMassDerived)) }
    records.firstNotNullOfOrNull { it.waterMassKg }?.let { add(BodyReading(BodyMetric.WATER, it, "kg", false)) }
    records.firstNotNullOfOrNull { it.boneMassKg }?.let { add(BodyReading(BodyMetric.BONE, it, "kg", false)) }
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

@Composable
internal fun BodyPage(
    measurements: List<MeasurementEntity>,
    profiles: List<LocalProfile>,
    selection: ProfileSelection,
    onSelectProfile: (ProfileSelection) -> Unit,
) {
    val records = remember(measurements, selection) { ProfileSelectionLogic.filter(measurements, selection) }
    val latestGroup = remember(records) { MeasurementHistoryGrouper.group(records).firstOrNull() }
    val available = remember(latestGroup) { latestGroup?.let { readings(it.records) }.orEmpty() }
    var chosen by rememberSaveable { mutableStateOf(BodyMetric.FAT.name) }
    val current = available.firstOrNull { it.metric.name == chosen } ?: available.firstOrNull()
    val heightCm = (selection as? ProfileSelection.Named)?.let { sel -> profiles.firstOrNull { it.name == sel.name }?.heightCm }
    val weight = latestGroup?.records?.firstNotNullOfOrNull { it.weightKg }
    val bmi = if (weight != null && heightCm != null && heightCm > 0) weight / ((heightCm / 100.0) * (heightCm / 100.0)) else null

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = BridgeSpacing.page, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProfileSelector(profiles, selection, onSelectProfile)
        BridgeCard(featured = true) {
            Text(stringResource(R.string.body_title), style = MaterialTheme.typography.titleLarge)
            if (current == null) {
                Text(stringResource(R.string.body_no_data), color = MaterialTheme.colorScheme.onSurfaceVariant)
                BodySilhouette(BridgePalette.cyan, 0.25f, Modifier.align(Alignment.CenterHorizontally).height(220.dp).fillMaxWidth())
            } else {
                val animated = rememberAnimationsEnabled()
                val glow by animateFloatAsState(0.55f, tween(if (animated) 600 else 0), label = "bodyGlow")
                BodySilhouette(current.metric.glow(), glow, Modifier.align(Alignment.CenterHorizontally).height(240.dp).fillMaxWidth())
                Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(formatDecimal(current.value), style = MaterialTheme.typography.displayMedium, color = current.metric.glow())
                    Text(current.unit, modifier = Modifier.padding(bottom = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(current.metric.label(), modifier = Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.titleMedium)
                if (current.derived) Text(stringResource(R.string.badge_derived), modifier = Modifier.align(Alignment.CenterHorizontally), color = BridgePalette.teal, style = MaterialTheme.typography.labelMedium)
                val selectorDescription = stringResource(R.string.body_selector_cd)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).semantics { contentDescription = selectorDescription },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    available.forEach { reading ->
                        FilterChip(
                            selected = reading.metric == current.metric,
                            onClick = { chosen = reading.metric.name },
                            label = { Text(reading.metric.label(), maxLines = 1) },
                        )
                    }
                }
            }
            Text(stringResource(R.string.body_caption), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

/** Decorative whole-body outline. The glow is uniform across the figure; no region is highlighted. */
@Composable
internal fun BodySilhouette(glowColor: Color, glowAlpha: Float, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.body_silhouette_cd)
    Canvas(modifier.semantics { contentDescription = description }) {
        val h = size.height
        val cx = size.width / 2f
        val unit = h / 100f
        val glowStroke = Stroke(width = unit * 5f, cap = StrokeCap.Round)
        val lineStroke = Stroke(width = unit * 1.6f, cap = StrokeCap.Round)
        drawCircle(
            Brush.radialGradient(listOf(glowColor.copy(alpha = glowAlpha * 0.5f), Color.Transparent), center = Offset(cx, h * 0.5f), radius = h * 0.62f),
            radius = h * 0.62f,
            center = Offset(cx, h * 0.5f),
        )
        val body = Path().apply {
            moveTo(cx, h * 0.24f)
            cubicTo(cx - unit * 20, h * 0.26f, cx - unit * 24, h * 0.40f, cx - unit * 22, h * 0.54f)
            cubicTo(cx - unit * 20, h * 0.66f, cx - unit * 12, h * 0.74f, cx - unit * 11, h * 0.94f)
            moveTo(cx, h * 0.24f)
            cubicTo(cx + unit * 20, h * 0.26f, cx + unit * 24, h * 0.40f, cx + unit * 22, h * 0.54f)
            cubicTo(cx + unit * 20, h * 0.66f, cx + unit * 12, h * 0.74f, cx + unit * 11, h * 0.94f)
        }
        drawCircle(glowColor.copy(alpha = glowAlpha * 0.4f), unit * 8f, Offset(cx, h * 0.12f))
        drawCircle(glowColor, unit * 6f, Offset(cx, h * 0.12f), style = lineStroke)
        drawPath(body, glowColor.copy(alpha = glowAlpha), style = glowStroke)
        drawPath(body, Color(0xFFDAFFFF), style = lineStroke)
    }
}
