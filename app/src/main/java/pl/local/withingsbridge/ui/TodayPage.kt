package pl.local.withingsbridge.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.AnalysisMetric
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementAnalysis
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementHistoryGrouper
import pl.local.withingsbridge.security.KlStoreStatus
import pl.local.withingsbridge.sync.SyncUiState

@Composable
internal fun TodayPage(
    measurements: List<MeasurementEntity>,
    profiles: List<LocalProfile>,
    selection: ProfileSelection,
    onSelectProfile: (ProfileSelection) -> Unit,
    syncState: SyncUiState,
    klStatus: KlStoreStatus,
    lastSyncAtMillis: Long?,
    pendingExport: Int,
    stepsState: ActivityStepsUiState,
    onRefreshSteps: () -> Unit,
    onSync: () -> Unit,
    onCancel: () -> Unit,
    onHistory: () -> Unit,
    onTrends: () -> Unit,
    onOpenBody: () -> Unit,
) {
    val records = remember(measurements, selection) { ProfileSelectionLogic.filter(measurements, selection) }
    val groups = remember(records) { MeasurementHistoryGrouper.group(records) }
    val latestGroup = groups.firstOrNull()
    val latest = latestGroup?.primary
    val latestWeight = latestGroup?.records?.firstNotNullOfOrNull { it.weightKg }
    val previousWeight = latest?.let { current ->
        groups.drop(1).asSequence()
            .filter { sameComparisonProfile(current, it.primary) }
            .mapNotNull { g -> g.records.firstNotNullOfOrNull { it.weightKg } }
            .firstOrNull()
    }
    val delta = if (latestWeight != null && previousWeight != null) latestWeight - previousWeight else null
    val trendPoints = remember(records) {
        MeasurementAnalysis.points(records, AnalysisMetric.WEIGHT).takeLast(30)
    }
    val busy = syncState.isBusy
    val control = syncButtonState(busy, klStatus)
    val openBodyDescription = stringResource(R.string.today_weight_open_body_cd)
    val selectionKey = ProfileSelectionLogic.keyOf(selection)
    // First entry and an explicit profile change refresh once; recomposition alone never performs a Health Connect read.
    LaunchedEffect(selectionKey) { onRefreshSteps() }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = BridgeSpacing.page, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProfileSelector(profiles, selection, onSelectProfile)

        BridgeCard(
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onOpenBody)
                .semantics { contentDescription = openBodyDescription },
            featured = true,
        ) {
            Text(stringResource(R.string.today_weight_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (latestWeight == null) {
                Text(stringResource(R.string.today_no_data_title), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.today_no_data_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(formatDecimal(latestWeight), style = MaterialTheme.typography.displayMedium, color = BridgePalette.cyan)
                    Text("kg", modifier = Modifier.padding(bottom = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    if (delta != null) stringResource(R.string.today_delta_prev, formatSigned(delta)) else stringResource(R.string.today_delta_none),
                    color = if (delta != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val timestamp = formatDateTimeLocal(latest!!.measuredAtMillis) +
                    if (latest.timestampEstimated) " · " + stringResource(R.string.today_estimated_time) else ""
                Text(timestamp, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        SyncSummaryCard(syncState, klStatus, lastSyncAtMillis, control, onSync, onCancel)

        TodayStepsCard(stepsState, onRefreshSteps)

        if (latestGroup != null) {
            val tiles = buildList<@Composable (Modifier) -> Unit> {
                latestGroup.records.firstOrNull { it.bodyFatPercent != null }?.let { r ->
                    add { m -> SmallMetric(stringResource(R.string.metric_body_fat), formatDecimal(r.bodyFatPercent!!), "%", r.bodyFatPercentDerived, m) }
                }
                latestGroup.records.firstOrNull { it.leanMassKg != null }?.let { r ->
                    add { m -> SmallMetric(stringResource(R.string.metric_lean), formatDecimal(r.leanMassKg!!), "kg", r.leanMassDerived, m) }
                }
                latestGroup.records.firstNotNullOfOrNull { it.waterMassKg }?.let { v ->
                    add { m -> SmallMetric(stringResource(R.string.metric_water), formatDecimal(v), "kg", false, m) }
                }
                latestGroup.records.firstNotNullOfOrNull { it.boneMassKg }?.let { v ->
                    add { m -> SmallMetric(stringResource(R.string.metric_bone), formatDecimal(v), "kg", false, m) }
                }
                latestGroup.records.firstNotNullOfOrNull { it.basalMetabolicKcalPerDay }?.let { v ->
                    add { m -> SmallMetric(stringResource(R.string.metric_bmr), formatDecimal(v, 0), "kcal", false, m) }
                }
                latestGroup.records.firstNotNullOfOrNull { it.heartRateBpm }?.let { v ->
                    add { m -> SmallMetric(stringResource(R.string.metric_heart_rate), formatDecimal(v, 0), "bpm", false, m) }
                }
            }
            if (tiles.isNotEmpty()) TileGrid(tiles)
        }

        if (trendPoints.size >= 2) {
            BridgeCard {
                Text(stringResource(R.string.today_trend_title), style = MaterialTheme.typography.titleMedium)
                Sparkline(trendPoints, Modifier.height(72.dp))
                OutlinedButton(onClick = onTrends, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.nav_trends)) }
            }
        }

        OutlinedButton(onClick = onHistory, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.today_all_measurements))
        }
        if (pendingExport > 0) {
            Text(stringResource(R.string.device_pending_export, pendingExport), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SmallMetric(label: String, value: String, unit: String, derived: Boolean, modifier: Modifier) {
    BridgeCard(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge)
            Text(unit, modifier = Modifier.padding(bottom = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (derived) Text(stringResource(R.string.badge_derived), style = MaterialTheme.typography.labelSmall, color = BridgePalette.teal)
    }
}

/** Compact sync status with the current phase, the last success and the one action. Used on Today and Device. */
@Composable
internal fun SyncSummaryCard(
    syncState: SyncUiState,
    klStatus: KlStoreStatus,
    lastSyncAtMillis: Long?,
    control: SyncButtonState,
    onSync: () -> Unit,
    onCancel: () -> Unit,
) {
    BridgeCard {
        val busy = syncState.isBusy
        Text(stringResource(syncState.phase.labelRes()), style = MaterialTheme.typography.titleMedium)
        syncState.failure.messageRes()?.let {
            Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Text(
            lastSyncAtMillis?.let { stringResource(R.string.today_last_success, formatDateTimeLocal(it)) } ?: stringResource(R.string.today_never_synced),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        control.hintStatus?.takeIf { !busy }?.let { Text(it.userMessage(androidx.compose.ui.platform.LocalContext.current), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        PrimaryButton(
            label = stringResource(control.labelRes),
            onClick = if (busy) onCancel else onSync,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            enabled = control.enabled,
        )
    }
}
