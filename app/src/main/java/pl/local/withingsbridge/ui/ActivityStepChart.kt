package pl.local.withingsbridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import pl.local.withingsbridge.R
import pl.local.withingsbridge.health.ActivityStepDay
import pl.local.withingsbridge.health.ActivityStepStats
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun formatStepAxisDate(date: LocalDate): String =
    DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()).format(date)

private fun formatStepTooltipDate(date: LocalDate): String =
    DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()).format(date)

/**
 * One bar per calendar day. Missing days are skipped rather than drawn as zero. Pinch zoom and horizontal panning
 * are handled here; a vertical gesture is deliberately not consumed so the parent Trends page can scroll.
 */
@Composable
internal fun ActivityStepChart(
    days: List<ActivityStepDay>,
    stats: ActivityStepStats,
    modifier: Modifier = Modifier,
) {
    if (days.isEmpty()) return
    val full = remember(days) { StepChartMath.full(days) ?: StepChartViewport(0L, 0L) }
    val viewportState = remember(days) {
        mutableStateOf(StepChartMath.initial(days) ?: full)
    }
    val selectedDateState = remember(days) { mutableStateOf<LocalDate?>(null) }
    val expandedState = remember(days) { mutableStateOf(false) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        StepChartPanel(
            days = days,
            stats = stats,
            full = full,
            viewportState = viewportState,
            selectedDateState = selectedDateState,
            showExpand = true,
            onExpand = { expandedState.value = true },
        )
    }

    if (expandedState.value) {
        val closeDescription = stringResource(R.string.steps_chart_close_cd)
        Dialog(
            onDismissRequest = { expandedState.value = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(Modifier.fillMaxSize(), color = BridgePalette.background) {
                Column(
                    Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.steps_chart_fullscreen_title),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        TextButton(
                            onClick = { expandedState.value = false },
                            modifier = Modifier.semantics { contentDescription = closeDescription },
                        ) {
                            Text(stringResource(R.string.metric_info_close))
                        }
                    }
                    StepChartPanel(
                        days = days,
                        stats = stats,
                        full = full,
                        viewportState = viewportState,
                        selectedDateState = selectedDateState,
                        modifier = Modifier.fillMaxSize(),
                        fillHeight = true,
                        showExpand = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepChartPanel(
    days: List<ActivityStepDay>,
    stats: ActivityStepStats,
    full: StepChartViewport,
    viewportState: MutableState<StepChartViewport>,
    selectedDateState: MutableState<LocalDate?>,
    modifier: Modifier = Modifier,
    fillHeight: Boolean = false,
    showExpand: Boolean = false,
    onExpand: () -> Unit = {},
) {
    val viewport = viewportState.value
    val visible = StepChartMath.visible(days, viewport)
    val selectedDay = selectedDateState.value?.let { date -> visible.firstOrNull { it.date == date && it.steps != null } }
    val measurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = BridgePalette.outline.copy(alpha = 0.45f)
    val labelStyle = TextStyle(color = axisColor, fontSize = 10.sp, fontFeatureSettings = "tnum")
    val tooltipStyle = TextStyle(color = BridgePalette.text, fontSize = 12.sp, fontFeatureSettings = "tnum")
    val description = stringResource(R.string.steps_chart_cd, formatStepCount(stats.total), stats.activeDays)
    val zoomOutDescription = stringResource(R.string.steps_zoom_out_cd)
    val zoomInDescription = stringResource(R.string.steps_zoom_in_cd)
    val expandDescription = stringResource(R.string.steps_chart_expand_cd)
    val tooltipText = if (selectedDay != null) {
        stringResource(
            R.string.steps_chart_tooltip,
            formatStepTooltipDate(selectedDay.date),
            formatStepCount(selectedDay.steps ?: 0L),
        )
    } else {
        null
    }
    val noBarsText = stringResource(R.string.steps_no_value)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val chartModifier = if (fillHeight) {
            Modifier.fillMaxWidth().weight(1f)
        } else {
            Modifier.fillMaxWidth().height(190.dp)
        }
        Box(chartModifier.semantics { contentDescription = description }) {
            Canvas(
                Modifier.fillMaxSize().pointerInput(days) {
                    val left = 50.dp.toPx()
                    val right = size.width - 12.dp.toPx()
                    val width = (right - left).coerceAtLeast(1f)
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var total = Offset.Zero
                        var axis: TrendDragAxis? = null
                        var multiTouch = false
                        var selectionCandidate = true
                        var panStartViewport: StepChartViewport? = null
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.any { it.isConsumed }) return@awaitEachGesture
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) {
                                if (selectionCandidate && !multiTouch && axis == null) {
                                    val tapX = event.changes.firstOrNull()?.position?.x
                                    if (tapX != null) {
                                        val current = StepChartMath.visible(days, viewportState.value)
                                        val tappable = current.filter { it.steps != null }
                                        val xs = tappable.map { StepChartMath.xFor(it.date, viewportState.value, left, right) }
                                        val index = nearestStepIndex(tapX, xs)
                                        selectedDateState.value = tappable.getOrNull(index)?.date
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
                                    viewportState.value = StepChartMath.zoom(viewportState.value, days, focus, zoom)
                                }
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            val change = pressed.first()
                            total += change.positionChange()
                            val decided = axis ?: TrendGestureMath.axis(total.x, total.y, touchSlop).also { axis = it }
                            if (decided == null) continue
                            if (decided == TrendDragAxis.VERTICAL) {
                                // Leave the vertical gesture to the parent scroll container.
                                return@awaitEachGesture
                            }
                            selectionCandidate = false
                            val startViewport = panStartViewport ?: viewportState.value.also { panStartViewport = it }
                            if (!StepChartMath.isFull(startViewport, days)) {
                                viewportState.value = StepChartMath.pan(startViewport, days, total.x / width)
                                change.consume()
                            }
                        }
                    }
                },
            ) {
                val left = 50.dp.toPx()
                val right = size.width - 12.dp.toPx()
                val top = 14.dp.toPx()
                val bottom = size.height - 24.dp.toPx()
                val visibleDays = StepChartMath.visible(days, viewportState.value)
                if (visibleDays.isEmpty()) {
                    val layout = measurer.measure(noBarsText, labelStyle)
                    drawText(layout, topLeft = Offset((size.width - layout.size.width) / 2f, (size.height - layout.size.height) / 2f))
                    return@Canvas
                }
                val maxSteps = visibleDays.mapNotNull { it.steps?.takeIf { value -> value > 0L } }.maxOrNull()?.toDouble() ?: 0.0
                val averageByDate = stats.movingAverage7.associateBy { it.date }
                val maxAverage = visibleDays.mapNotNull { averageByDate[it.date]?.average }.maxOrNull() ?: 0.0
                val ticks = StepChartMath.yAxisTicks(maxOf(maxSteps, maxAverage), 4)
                val axisMax = ticks.lastOrNull()?.coerceAtLeast(1.0) ?: 1.0
                fun yFor(value: Double) = bottom - (value / axisMax).toFloat() * (bottom - top)
                fun xFor(point: ActivityStepDay) = StepChartMath.xFor(point.date, viewportState.value, left, right)

                ticks.forEach { tick ->
                    val y = yFor(tick)
                    drawLine(gridColor, Offset(left, y), Offset(right, y), strokeWidth = 1.dp.toPx())
                    val layout = measurer.measure(formatStepCount(tick.toLong()), labelStyle)
                    drawText(layout, topLeft = Offset(left - layout.size.width - 5.dp.toPx(), y - layout.size.height / 2f))
                }

                val slot = (right - left) / viewportState.value.dayCount.coerceAtLeast(1)
                val barWidth = (slot * 0.64f).coerceAtLeast(1f)
                clipRect(left = left, top = top, right = right, bottom = bottom) {
                    visibleDays.forEach { day ->
                        val steps = day.steps ?: return@forEach
                        val x = xFor(day) - barWidth / 2f
                        if (steps > 0L) {
                            val height = (steps.toDouble() / axisMax).toFloat() * (bottom - top)
                            drawRoundRect(
                                BridgePalette.cyan.copy(alpha = 0.72f),
                                Offset(x, bottom - height.coerceAtLeast(1f)),
                                Size(barWidth, height.coerceAtLeast(1f)),
                                CornerRadius(1.5.dp.toPx()),
                            )
                        } else {
                            drawLine(
                                BridgePalette.cyan.copy(alpha = 0.6f),
                                Offset(x, bottom - 1.dp.toPx()),
                                Offset(x + barWidth, bottom - 1.dp.toPx()),
                                strokeWidth = 2.dp.toPx(),
                            )
                        }
                    }

                    val line = Path()
                    var started = false
                    visibleDays.forEach { day ->
                        val average = averageByDate[day.date]?.average
                        if (average == null) {
                            started = false
                            return@forEach
                        }
                        val point = Offset(xFor(day), yFor(average))
                        if (!started) {
                            line.moveTo(point.x, point.y)
                            started = true
                        } else {
                            line.lineTo(point.x, point.y)
                        }
                    }
                    if (started) drawPath(line, BridgePalette.green, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                }

                val labelEvery = ((visibleDays.size + 4) / 5).coerceAtLeast(1)
                visibleDays.forEachIndexed { index, day ->
                    if (index % labelEvery == 0 || index == visibleDays.lastIndex) {
                        val label = measurer.measure(formatStepAxisDate(day.date), labelStyle)
                        val x = (xFor(day) - label.size.width / 2f).coerceIn(left, right - label.size.width)
                        drawText(label, topLeft = Offset(x, bottom + 6.dp.toPx()))
                    }
                }

                if (selectedDay != null) {
                    val x = xFor(selectedDay)
                    drawLine(BridgePalette.cyan.copy(alpha = 0.45f), Offset(x, top), Offset(x, bottom), strokeWidth = 1.dp.toPx())
                    drawCircle(BridgePalette.cyanBright.copy(alpha = 0.35f), 8.dp.toPx(), Offset(x, yFor(selectedDay.steps!!.toDouble())))
                    drawCircle(BridgePalette.text, 3.5.dp.toPx(), Offset(x, yFor(selectedDay.steps!!.toDouble())))
                    val tip = measurer.measure(tooltipText.orEmpty(), tooltipStyle)
                    val pad = 6.dp.toPx()
                    val w = tip.size.width + pad * 2
                    val h = tip.size.height + pad * 2
                    val tx = (x - w / 2f).coerceIn(left, (right - w).coerceAtLeast(left))
                    val ty = if (yFor(selectedDay.steps!!.toDouble()) - h - 10.dp.toPx() >= 0f) {
                        yFor(selectedDay.steps!!.toDouble()) - h - 10.dp.toPx()
                    } else {
                        yFor(selectedDay.steps!!.toDouble()) + 10.dp.toPx()
                    }
                    drawRoundRect(BridgePalette.surfaceRaised, Offset(tx, ty), Size(w, h), CornerRadius(8.dp.toPx()))
                    drawRoundRect(BridgePalette.outline, Offset(tx, ty), Size(w, h), CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
                    drawText(tip, topLeft = Offset(tx + pad, ty + pad))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { viewportState.value = StepChartMath.zoom(viewportState.value, days, 0.5f, 1f / 1.6f) },
                modifier = Modifier.size(38.dp).semantics { contentDescription = zoomOutDescription },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text("−", style = MaterialTheme.typography.titleMedium, color = BridgePalette.cyan) }
            TextButton(
                onClick = { viewportState.value = StepChartMath.zoom(viewportState.value, days, 0.5f, 1.6f) },
                modifier = Modifier.size(38.dp).semantics { contentDescription = zoomInDescription },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text("+", style = MaterialTheme.typography.titleMedium, color = BridgePalette.cyan) }
            if (!StepChartMath.isFull(viewportState.value, days)) {
                TextButton(onClick = {
                    viewportState.value = full
                    selectedDateState.value = null
                }) {
                    Text(stringResource(R.string.trend_reset_view), style = MaterialTheme.typography.labelSmall)
                }
            }
            if (showExpand) {
                TextButton(
                    onClick = onExpand,
                    modifier = Modifier.size(38.dp).semantics { contentDescription = expandDescription },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                ) { Text("⤢", style = MaterialTheme.typography.titleMedium, color = BridgePalette.cyan) }
            }
        }
    }
}

private fun nearestStepIndex(touchX: Float, xs: List<Float>): Int {
    if (xs.isEmpty()) return -1
    var best = 0
    var bestDistance = kotlin.math.abs(xs[0] - touchX)
    for (index in 1 until xs.size) {
        val distance = kotlin.math.abs(xs[index] - touchX)
        if (distance < bestDistance) {
            best = index
            bestDistance = distance
        }
    }
    return best
}
