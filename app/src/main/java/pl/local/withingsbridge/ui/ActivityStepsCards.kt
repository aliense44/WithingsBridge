package pl.local.withingsbridge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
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
private fun StepStatTile(label: Int, value: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    val fill = Brush.linearGradient(
        listOf(
            BridgePalette.surfaceRaised.copy(alpha = 0.76f),
            BridgePalette.surface.copy(alpha = 0.56f),
            BridgePalette.backgroundLift.copy(alpha = 0.76f),
        ),
    )
    val edge = Brush.linearGradient(
        listOf(BridgePalette.cyan.copy(alpha = 0.35f), BridgePalette.outline.copy(alpha = 0.5f)),
    )
    Column(
        modifier.fillMaxWidth().background(fill, shape).border(1.dp, edge, shape).padding(horizontal = 9.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.titleMedium, color = BridgePalette.text)
    }
}

@Composable
private fun StepStatsSummary(stats: ActivityStepStats) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StepStatTile(
            label = R.string.steps_stat_total,
            value = formatStepCount(stats.total),
            modifier = Modifier.weight(1f),
        )
        StepStatTile(
            label = R.string.steps_stat_average,
            value = stats.averagePerConfirmedDay?.let { formatDecimal(it, 0) } ?: stringResource(R.string.steps_no_value),
            modifier = Modifier.weight(1f),
        )
        StepStatTile(
            label = R.string.steps_stat_active,
            value = stats.activeDays.toString(),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StepSourceTrendBlock(state: ActivityStepSourceState, neutralLabel: String?) {
    val stats = stepDayStats(state.days)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        neutralLabel?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        StepStatsSummary(stats)
        ActivityStepChart(state.days, stats)
    }
}

/** Separate steps section for Trends. Sources stay separate; no app/device label is exposed in this view. */
@Composable
internal fun TrendsStepsCard(
    state: ActivityStepsUiState,
    days: Int,
    onDays: (Int) -> Unit,
    onRefresh: () -> Unit,
) {
    var showInfo by rememberSaveable { mutableStateOf(false) }
    BridgeCard(featured = true, contentPadding = 14.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.trends_steps_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
            )
            val infoDescription = stringResource(R.string.steps_info_cd)
            TextButton(
                onClick = { showInfo = true },
                modifier = Modifier.padding(horizontal = 2.dp).semantics { contentDescription = infoDescription },
            ) {
                Text("i", style = MaterialTheme.typography.titleMedium, color = BridgePalette.cyan)
            }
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
            val neutralLabel = if (state.sources.size > 1) {
                stringResource(R.string.steps_neutral_source, index + 1)
            } else {
                null
            }
            StepSourceTrendBlock(source, neutralLabel)
        }
    }
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(stringResource(R.string.steps_info_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.steps_info_sum), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.steps_info_average), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.steps_info_active), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.steps_info_axes), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.steps_info_gestures), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.steps_observational_note), style = MaterialTheme.typography.bodySmall)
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
