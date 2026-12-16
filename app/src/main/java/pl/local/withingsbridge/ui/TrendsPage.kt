package pl.local.withingsbridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.AnalysisMetric
import pl.local.withingsbridge.data.AnalysisPoint
import pl.local.withingsbridge.data.AnalysisRange
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementAnalysis
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementHistoryGrouper
import pl.local.withingsbridge.data.ProfileHeightChange
import pl.local.withingsbridge.data.ProfileHeightTimeline

@Composable
private fun AnalysisMetric.title(): String = stringResource(
    when (this) {
        AnalysisMetric.WEIGHT -> R.string.metric_weight
        AnalysisMetric.BMI -> R.string.metric_bmi
        AnalysisMetric.BODY_FAT -> R.string.metric_body_fat
        AnalysisMetric.FAT_MASS -> R.string.metric_fat_mass
        AnalysisMetric.LEAN_MASS -> R.string.metric_lean
        AnalysisMetric.MUSCLE_MASS -> R.string.metric_muscle
        AnalysisMetric.BONE_MASS -> R.string.metric_bone
        AnalysisMetric.WATER_MASS -> R.string.metric_water
        AnalysisMetric.BMR -> R.string.metric_bmr
        AnalysisMetric.HEART_RATE -> R.string.metric_heart_rate
    },
)

@Composable
private fun AnalysisRange.title(): String = stringResource(
    when (this) {
        AnalysisRange.DAYS_7 -> R.string.range_7d
        AnalysisRange.DAYS_30 -> R.string.range_30d
        AnalysisRange.DAYS_90 -> R.string.range_90d
        AnalysisRange.YEAR_1 -> R.string.range_1y
        AnalysisRange.ALL -> R.string.range_all
    },
)

/** Chart identity changes even when two selected ranges happen to produce structurally equal point lists. */
internal data class TrendChartContextKey(
    val profileKey: String,
    val metricName: String,
    val range: AnalysisRange,
)

/** Presentation precision for trend values. Counts and ages stay integral; physical measurements use two decimals. */
private fun AnalysisMetric.presentationDigits(): Int = when (this) {
    AnalysisMetric.BMR, AnalysisMetric.HEART_RATE -> 0
    else -> MeasurementFormat.DEFAULT_DECIMALS
}

@Composable
internal fun TrendsPage(
    measurements: List<MeasurementEntity>,
    profiles: List<LocalProfile>,
    selection: ProfileSelection,
    onSelectProfile: (ProfileSelection) -> Unit,
    heightHistory: List<ProfileHeightChange> = emptyList(),
    stepsState: ActivityStepsUiState,
    onRefreshSteps: (Int) -> Unit,
) {
    val records = remember(measurements, selection) { ProfileSelectionLogic.filter(measurements, selection) }
    val selectedProfile = (selection as? ProfileSelection.Named)?.let { sel -> profiles.firstOrNull { it.name == sel.name } }
    val heightAt = remember(heightHistory, selectedProfile?.name, selectedProfile?.heightCm) {
        ProfileHeightTimeline.resolver(heightHistory, selectedProfile?.name, selectedProfile?.heightCm)
    }
    val available = remember(records, heightAt) { MeasurementAnalysis.availableMetrics(records, heightAt) }
    var metricName by rememberSaveable { mutableStateOf(AnalysisMetric.WEIGHT.name) }
    var rangeName by rememberSaveable { mutableStateOf(AnalysisRange.DAYS_30.name) }
    var stepsDays by rememberSaveable { mutableIntStateOf(30) }
    val profileKey = ProfileSelectionLogic.keyOf(selection)
    LaunchedEffect(profileKey, stepsDays) { onRefreshSteps(stepsDays) }
    val metric = available.firstOrNull { it.name == metricName } ?: available.firstOrNull()
    val range = AnalysisRange.entries.firstOrNull { it.name == rangeName } ?: AnalysisRange.DAYS_30
    val chartContextKey = TrendChartContextKey(profileKey, metric?.name.orEmpty(), range)
    // Ticks once a minute so range windows do not freeze at the moment the screen was first composed.
    val now by produceState(System.currentTimeMillis()) {
        while (true) { delay(60_000); value = System.currentTimeMillis() }
    }
    val allPoints = remember(records, metric, heightAt) {
        if (metric == null) emptyList() else MeasurementAnalysis.points(records, metric, heightAt)
    }
    val points = remember(allPoints, range, now / 60_000) { MeasurementAnalysis.withinRange(allPoints, range, now) }
    val selectionKey = ProfileSelectionLogic.keyOf(selection)
    var selectedTimestamp by rememberSaveable(selectionKey, metric?.name ?: "", range.name) {
        mutableLongStateOf(-1L)
    }
    val selectedPoint = points.firstOrNull { it.timestampMillis == selectedTimestamp }
    val groups = remember(records) { MeasurementHistoryGrouper.group(records) }
    val groupsByKey = remember(groups) { groups.associateBy { it.key } }
    val selectedGroup = selectedPoint?.groupKey?.let(groupsByKey::get)

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = BridgeSpacing.page, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.trends_title), style = MaterialTheme.typography.headlineMedium)
        ProfileSelector(profiles, selection, onSelectProfile)
        TrendsStepsCard(
            state = stepsState,
            days = stepsDays,
            onDays = { stepsDays = it },
            onRefresh = { onRefreshSteps(stepsDays) },
        )
        if (records.isEmpty() || metric == null) {
            BridgeCard(featured = true) {
                Text(stringResource(R.string.trend_no_data), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            available.forEach { option -> FilterChip(selected = option == metric, onClick = { metricName = option.name }, label = { Text(option.title(), maxLines = 1) }) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnalysisRange.entries.forEach { option -> FilterChip(selected = option == range, onClick = { rangeName = option.name }, label = { Text(option.title(), maxLines = 1) }) }
        }
        BridgeCard(featured = true) {
            Text(metric.title(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val stats = ChartMath.stats(points)
            when {
                stats == null -> Text(stringResource(R.string.trend_no_points), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {
                    TrendChart(
                        points = points,
                        contextKey = chartContextKey,
                        unit = metric.unit,
                        digits = metric.presentationDigits(),
                        selectedTimestamp = selectedTimestamp,
                        onSelect = { selectedTimestamp = it },
                        modifier = Modifier.fillMaxWidth().height(220.dp),
                    )
                    if (points.size == 1) Text(stringResource(R.string.trend_one_point), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    StatRow(
                        listOf(
                            stringResource(R.string.trend_min) to formatDecimal(stats.min, metric.presentationDigits()),
                            stringResource(R.string.trend_max) to formatDecimal(stats.max, metric.presentationDigits()),
                            stringResource(R.string.trend_avg) to formatDecimal(stats.average, metric.presentationDigits()),
                            stringResource(R.string.trend_change) to (stats.change?.let { formatSigned(it, metric.presentationDigits()) } ?: "—"),
                        ),
                        unit = metric.unit,
                    )
                }
            }
            if (metric == AnalysisMetric.BMI) Text(stringResource(R.string.badge_derived_height), style = MaterialTheme.typography.labelSmall, color = BridgePalette.teal)
        }
        val selectedRows = remember(selectedGroup, heightAt) {
            selectedGroup?.let { MeasurementDetails.rows(it.records, heightAt) }.orEmpty()
        }
        val priorRows = remember(selectedRows, groups, selectedGroup, heightAt) {
            if (selectedGroup == null || selectedRows.isEmpty()) {
                emptyList()
            } else {
                val metrics = selectedRows.mapTo(mutableSetOf()) { it.metric }
                groups.asSequence()
                    .filter { group ->
                        MetricEvidenceLogic.isStrictlyEarlier(
                            candidateMeasuredAtMillis = group.measuredAtMillis,
                            candidateKey = group.key,
                            selectedMeasuredAtMillis = selectedGroup.measuredAtMillis,
                            selectedKey = selectedGroup.key,
                        )
                    }
                    .flatMap { group ->
                        MeasurementDetails.rows(group.records, heightAt).asSequence().filter { it.metric in metrics }
                    }
                    .toList()
            }
        }
        if (selectedGroup != null) {
            SelectedWeighInCard(
                group = selectedGroup,
                rows = selectedRows,
                priorRows = priorRows,
                profile = selectedProfile,
                selectedHeightCm = heightAt(selectedGroup.measuredAtMillis),
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SelectedWeighInCard(
    group: pl.local.withingsbridge.data.MeasurementHistoryGroup,
    rows: List<DetailRow>,
    priorRows: List<DetailRow>,
    profile: LocalProfile?,
    selectedHeightCm: Int?,
) {
    BridgeCard {
        Text(stringResource(R.string.trend_selected_weigh_in), style = MaterialTheme.typography.titleMedium)
        Text(formatHistoryDateTime(group.measuredAtMillis), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (rows.isEmpty()) {
            Text(stringResource(R.string.detail_no_values), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val selectedWeightKg = rows.firstOrNull { it.metric == DetailMetric.WEIGHT }?.value
            val indicators = remember(rows, priorRows, profile, group.measuredAtMillis, selectedHeightCm, selectedWeightKg) {
                rows.associate { row ->
                    row.metric to MetricEvidenceLogic.forRow(
                        row = row,
                        priorRows = priorRows,
                        profile = profile,
                        measuredAtMillis = group.measuredAtMillis,
                        heightCm = selectedHeightCm,
                        selectedWeightKg = selectedWeightKg,
                    )
                }
            }
            rows.forEachIndexed { index, row ->
                if (index > 0) androidx.compose.material3.HorizontalDivider(color = BridgePalette.outline.copy(alpha = 0.35f))
                SelectedMetricEvidenceRow(row, indicators.getValue(row.metric))
            }
        }
    }
}

@Composable
private fun StatRow(items: List<Pair<String, String>>, unit: String) {
    val perRow = if (isLargeText) 2 else 4
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Time-proportional line chart with pinch zoom, one-finger pan after zoom, tap selection and a tooltip. It only draws
 * real grouped weigh-ins; zooming and panning never create or interpolate data points.
 */
@Composable
internal fun TrendChart(
    points: List<AnalysisPoint>,
    contextKey: TrendChartContextKey,
    unit: String,
    modifier: Modifier = Modifier,
    digits: Int = MeasurementFormat.DEFAULT_DECIMALS,
    selectedTimestamp: Long = -1L,
    onSelect: (Long) -> Unit = {},
) {
    if (points.isEmpty()) return
    val full = remember(contextKey, points) { ChartViewportMath.full(points) ?: ChartViewport(0L, 0L) }
    val viewportState = remember(contextKey, points) { mutableStateOf(full) }
    val viewport = viewportState.value
    val visible = ChartViewportMath.visible(points, viewport)
    val selected = visible.firstOrNull { it.timestampMillis == selectedTimestamp }
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = BridgePalette.outline.copy(alpha = 0.5f)
    val labelStyle = TextStyle(color = axisColor, fontSize = 11.sp, fontFeatureSettings = "tnum")
    val tooltipStyle = TextStyle(color = BridgePalette.text, fontSize = 12.sp, fontFeatureSettings = "tnum")
    val noPointsText = stringResource(R.string.trend_no_points_in_view)
    val baseDescription = stringResource(R.string.trend_chart_cd)
    val description = if (selected != null) {
        val selectedTime = formatTimeLocal(selected.timestampMillis) +
            if (selected.timestampEstimated) " (${stringResource(R.string.trend_time_estimated)})" else ""
        baseDescription + " " + stringResource(
            R.string.trend_selected,
            "${formatDateLocal(selected.timestampMillis)}, $selectedTime",
            "${formatDecimal(selected.value, digits)} $unit",
        )
    } else {
        baseDescription
    }

    Box(modifier.semantics { contentDescription = description }) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(contextKey, points) {
                    val left = 44.dp.toPx()
                    val right = size.width - 14.dp.toPx()
                    val width = (right - left).coerceAtLeast(1f)
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var total = Offset.Zero
                        var axis: TrendDragAxis? = null
                        var multiTouch = false
                        var selectionCandidate = true
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.any { it.isConsumed }) return@awaitEachGesture
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) {
                                if (selectionCandidate && !multiTouch && axis == null) {
                                    val current = viewportState.value
                                    val currentVisible = ChartViewportMath.visible(points, current)
                                    val tapX = event.changes.firstOrNull()?.position?.x
                                    if (tapX != null) {
                                        val positions = currentVisible.map {
                                            ChartMath.xFor(it.timestampMillis, current.startMillis, current.endMillis, left, right)
                                        }
                                        ChartMath.nearestIndex(tapX, positions).takeIf { it >= 0 }?.let { index ->
                                            onSelect(currentVisible[index].timestampMillis)
                                        }
                                    }
                                }
                                return@awaitEachGesture
                            }

                            if (pressed.size >= 2) {
                                multiTouch = true
                                selectionCandidate = false
                                val zoom = event.calculateZoom()
                                if (zoom.isFinite() && zoom != 1f) {
                                    val centroidX = pressed.map { it.position.x }.average().toFloat()
                                    val focus = ((centroidX - left) / width).coerceIn(0f, 1f)
                                    viewportState.value = ChartViewportMath.zoom(viewportState.value, points, focus, zoom)
                                }
                                event.changes.forEach { it.consume() }
                                continue
                            }

                            val change = pressed.first()
                            total += change.positionChange()
                            val decided = axis ?: TrendGestureMath.axis(total.x, total.y, touchSlop).also { axis = it }
                            if (decided == null) continue
                            if (decided == TrendDragAxis.VERTICAL) {
                                // Leave the vertical event unconsumed so the parent vertical scroll takes over.
                                return@awaitEachGesture
                            }
                            selectionCandidate = false
                            val current = viewportState.value
                            if (!ChartViewportMath.isFull(current, points)) {
                                val next = ChartViewportMath.pan(current, points, change.positionChange().x / width)
                                viewportState.value = next
                                change.consume()
                            }
                        }
                    }
                },
        ) {
            val left = 44.dp.toPx()
            val right = size.width - 14.dp.toPx()
            val top = 14.dp.toPx()
            val bottom = size.height - 24.dp.toPx()
            if (visible.isEmpty()) {
                val layout = measurer.measure(noPointsText, labelStyle)
                drawText(layout, topLeft = Offset((size.width - layout.size.width) / 2f, (size.height - layout.size.height) / 2f))
                return@Canvas
            }
            val min = visible.minOf { it.value }
            val max = visible.maxOf { it.value }
            val (axisMin, axisMax) = ChartMath.axisRange(min, max)
            fun yFor(v: Double) = bottom - ((v - axisMin) / (axisMax - axisMin)).toFloat() * (bottom - top)
            fun xFor(point: AnalysisPoint) = ChartMath.xFor(point.timestampMillis, viewport.startMillis, viewport.endMillis, left, right)

            ChartMath.niceTicks(axisMin, axisMax, 4).forEach { tick ->
                val y = yFor(tick)
                drawLine(gridColor, Offset(left, y), Offset(right, y), strokeWidth = 1.dp.toPx())
                val layout = measurer.measure(formatDecimal(tick, digits), labelStyle)
                drawText(layout, topLeft = Offset(left - layout.size.width - 6.dp.toPx(), y - layout.size.height / 2f))
            }
            val firstLabel = measurer.measure(formatDateLocal(viewport.startMillis), labelStyle)
            drawText(firstLabel, topLeft = Offset(left, bottom + 6.dp.toPx()))
            if (viewport.spanMillis > 0L) {
                val lastLabel = measurer.measure(formatDateLocal(viewport.endMillis), labelStyle)
                drawText(lastLabel, topLeft = Offset(right - lastLabel.size.width, bottom + 6.dp.toPx()))
            }
            val coords = visible.map { Offset(xFor(it), yFor(it.value)) }
            if (coords.size > 1) {
                val line = Path().apply { coords.forEachIndexed { i, c -> if (i == 0) moveTo(c.x, c.y) else lineTo(c.x, c.y) } }
                val area = Path().apply {
                    moveTo(coords.first().x, bottom); coords.forEach { lineTo(it.x, it.y) }; lineTo(coords.last().x, bottom); close()
                }
                drawPath(area, Brush.verticalGradient(listOf(BridgePalette.cyan.copy(alpha = 0.28f), Color.Transparent), top, bottom))
                drawPath(line, Brush.horizontalGradient(listOf(BridgePalette.blue, BridgePalette.cyan, BridgePalette.teal)), style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round))
            }
            val dotRadius = if (coords.size > 60) 0f else 3.dp.toPx()
            if (dotRadius > 0f) coords.forEach { drawCircle(BridgePalette.cyan, dotRadius, it) }

            if (selected != null) {
                val idx = visible.indexOfFirst { it.timestampMillis == selected.timestampMillis }
                if (idx >= 0) {
                    val sel = coords[idx]
                    drawLine(BridgePalette.cyan.copy(alpha = 0.4f), Offset(sel.x, top), Offset(sel.x, bottom), strokeWidth = 1.dp.toPx())
                    drawCircle(BridgePalette.cyanBright.copy(alpha = 0.35f), 9.dp.toPx(), sel)
                    drawCircle(Color.White, 4.5.dp.toPx(), sel)

                    val tip = measurer.measure(trendTooltipLines(selected, unit, digits = digits).text, tooltipStyle)
                    val padPx = 6.dp.toPx()
                    val w = tip.size.width + padPx * 2
                    val h = tip.size.height + padPx * 2
                    val tx = (sel.x - w / 2f).coerceIn(left, (right - w).coerceAtLeast(left))
                    val ty = if (sel.y - h - 10.dp.toPx() >= 0f) sel.y - h - 10.dp.toPx() else sel.y + 10.dp.toPx()
                    drawRoundRect(BridgePalette.surfaceRaised, Offset(tx, ty), Size(w, h), CornerRadius(8.dp.toPx()))
                    drawRoundRect(BridgePalette.outline, Offset(tx, ty), Size(w, h), CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
                    drawText(tip, topLeft = Offset(tx + padPx, ty + padPx))
                }
            }
        }
        if (!ChartViewportMath.isFull(viewport, points)) {
            TextButton(
                onClick = { viewportState.value = full },
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
            ) {
                Text(stringResource(R.string.trend_reset_view), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
