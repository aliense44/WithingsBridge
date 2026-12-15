package pl.local.withingsbridge.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import pl.local.withingsbridge.R
import pl.local.withingsbridge.health.ActivityStepDay
import pl.local.withingsbridge.health.ActivityStepStats
import pl.local.withingsbridge.health.ActivityStepsPolicy

internal fun formatStepCount(value: Long): String = NumberFormat.getIntegerInstance().format(value)

@Composable
private fun stepsStatusText(state: ActivityStepsUiState): Int = when (state.status) {
    ActivityStepsStatus.IDLE, ActivityStepsStatus.LOADING -> R.string.steps_loading
    ActivityStepsStatus.NO_SOURCE -> R.string.steps_status_no_source
    ActivityStepsStatus.NO_PERMISSION -> R.string.steps_status_no_permission
    ActivityStepsStatus.PERMISSION_READ_FAILED -> R.string.steps_status_permission_failed
    ActivityStepsStatus.UNAVAILABLE -> R.string.activity_status_unavailable
    ActivityStepsStatus.HISTORY_PERMISSION -> R.string.steps_status_history_permission
    ActivityStepsStatus.HISTORY_UNAVAILABLE -> R.string.steps_status_history_unavailable
    ActivityStepsStatus.ERROR -> R.string.steps_status_error
    ActivityStepsStatus.CONTENT -> R.string.steps_loading
}

@Composable
private fun StepsMessage(state: ActivityStepsUiState) {
    if (state.status == ActivityStepsStatus.CONTENT) return
    Text(
        stringResource(stepsStatusText(state)),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun stepDayStats(days: List<ActivityStepDay>): ActivityStepStats = ActivityStepsPolicy.stats(days)

@Composable
private fun StepSourceTodayRow(state: ActivityStepSourceState) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // Today intentionally omits source package/device labels; values remain separate per source.
        Text(
            when {
                state.readFailed -> stringResource(R.string.steps_source_error)
                state.todaySteps == null -> stringResource(R.string.steps_no_value)
                else -> formatStepCount(state.todaySteps)
            },
            style = MaterialTheme.typography.headlineSmall,
            color = if (state.readFailed || state.todaySteps == null) MaterialTheme.colorScheme.onSurfaceVariant else BridgePalette.cyan,
            fontWeight = FontWeight.SemiBold,
        )
        state.source.profileName?.let { profile ->
            Text(profile, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.readAtMillis?.let { millis ->
            Text(
                stringResource(R.string.steps_refreshed_at, formatDateTimeLocal(millis)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Compact Today card. Every selected source keeps its own value; unassigned sources are never added together. */
@Composable
internal fun TodayStepsCard(state: ActivityStepsUiState, onRefresh: () -> Unit) {
    BridgeCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.today_steps_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            TextButton(onClick = onRefresh, enabled = state.status != ActivityStepsStatus.LOADING) {
                Text(stringResource(R.string.steps_refresh))
            }
        }
        StepsMessage(state)
        state.sources.forEachIndexed { index, source ->
            if (index > 0) androidx.compose.material3.HorizontalDivider(color = BridgePalette.outline.copy(alpha = 0.35f))
            StepSourceTodayRow(source)
        }
    }
}

@Composable
private fun StepBarChart(days: List<ActivityStepDay>, sourceLabel: String) {
    val stats = remember(days) { stepDayStats(days) }
    val maxValue = remember(days) {
        maxOf(
            days.maxOfOrNull { it.steps ?: 0L }?.toDouble() ?: 0.0,
            stats.movingAverage7.maxOfOrNull { it.average ?: 0.0 } ?: 0.0,
        ).coerceAtLeast(1.0)
    }
    val description = stringResource(
        R.string.steps_chart_cd,
        sourceLabel,
        formatStepCount(stats.total),
        stats.activeDays,
    )
    Canvas(
        Modifier.fillMaxWidth().height(150.dp).padding(vertical = 4.dp).semantics { contentDescription = description },
    ) {
        if (days.isEmpty()) return@Canvas
        val bottom = size.height - 2.dp.toPx()
        val top = 4.dp.toPx()
        val slot = size.width / days.size.coerceAtLeast(1)
        val barWidth = (slot * 0.64f).coerceAtLeast(1f)
        days.forEachIndexed { index, day ->
            val x = slot * index + (slot - barWidth) / 2f
            val steps = day.steps
            if (steps != null) {
                if (steps > 0L) {
                    val height = ((steps.toDouble() / maxValue) * (bottom - top)).toFloat().coerceAtLeast(1f)
                    drawRoundRect(
                        BridgePalette.cyan.copy(alpha = 0.72f),
                        Offset(x, bottom - height),
                        Size(barWidth, height),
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
        }
        val linePath = Path()
        var started = false
        stats.movingAverage7.forEachIndexed { index, point ->
            val average = point.average
            if (average == null) {
                started = false
                return@forEachIndexed
            }
            val x = slot * index + slot / 2f
            val y = bottom - ((average / maxValue) * (bottom - top)).toFloat()
            if (!started) {
                linePath.moveTo(x, y)
                started = true
            } else {
                linePath.lineTo(x, y)
            }
        }
        drawPath(linePath, BridgePalette.green, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun StepSourceTrendBlock(state: ActivityStepSourceState) {
    val stats = remember(state.days) { stepDayStats(state.days) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(state.source.label, style = MaterialTheme.typography.titleSmall)
        state.source.profileName?.let { profile ->
            Text(profile, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.readFailed) {
            Text(
                stringResource(R.string.steps_source_error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            return@Column
        }
        if (stats.confirmedDays == 0) {
            Text(
                stringResource(R.string.steps_no_value),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        StepBarChart(state.days, state.source.label)
        Text(
            stringResource(R.string.steps_total, formatStepCount(stats.total)),
            style = MaterialTheme.typography.bodySmall,
        )
        stats.averagePerConfirmedDay?.let { average ->
            Text(
                stringResource(R.string.steps_average, formatDecimal(average, 0)),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text(
            stringResource(R.string.steps_active_days, stats.activeDays),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            stringResource(R.string.steps_confirmed_days, stats.confirmedDays),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        stats.movingAverage7.lastOrNull { it.average != null }?.average?.let { average ->
            Text(
                stringResource(R.string.steps_moving_average, formatDecimal(average, 0)),
                style = MaterialTheme.typography.bodySmall,
                color = BridgePalette.green,
            )
        }
        Text(
            stringResource(R.string.steps_chart_legend),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Separate steps section for Trends. The chart is drawn per source; no values from different writers are merged. */
@Composable
internal fun TrendsStepsCard(
    state: ActivityStepsUiState,
    days: Int,
    onDays: (Int) -> Unit,
    onRefresh: () -> Unit,
) {
    BridgeCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.trends_steps_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            TextButton(onClick = onRefresh, enabled = state.status != ActivityStepsStatus.LOADING) {
                Text(stringResource(R.string.steps_refresh))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7, 30, 90).forEach { option ->
                androidx.compose.material3.FilterChip(
                    selected = days == option,
                    onClick = { onDays(option) },
                    label = { Text(stringResource(R.string.activity_window_days, option), maxLines = 1) },
                )
            }
        }
        StepsMessage(state)
        state.sources.forEachIndexed { index, source ->
            if (index > 0) androidx.compose.material3.HorizontalDivider(color = BridgePalette.outline.copy(alpha = 0.35f))
            StepSourceTrendBlock(source)
        }
        if (state.status == ActivityStepsStatus.CONTENT && state.sources.isNotEmpty()) {
            Text(
                stringResource(R.string.steps_observational_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
