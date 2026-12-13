package pl.local.withingsbridge.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R
import pl.local.withingsbridge.ble.AutoBleSnapshot
import pl.local.withingsbridge.security.KlStoreStatus
import pl.local.withingsbridge.sync.SyncPhase
import pl.local.withingsbridge.sync.SyncUiState

@Composable
internal fun DevicePage(
    syncState: SyncUiState,
    klStatus: KlStoreStatus,
    lastSyncAtMillis: Long?,
    autoBle: AutoBleSnapshot,
    healthStatus: String,
    pendingExport: Int,
    onSync: () -> Unit,
    onCancel: () -> Unit,
    onAutoBleEnabled: (Boolean) -> Unit,
    onProfiles: () -> Unit,
    onSettings: () -> Unit,
) {
    val control = syncButtonState(syncState.isBusy, klStatus)
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = BridgeSpacing.page, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BridgeCard(featured = true) {
            ScaleVisual(syncState.isBusy, Modifier.align(Alignment.CenterHorizontally))
            Text(stringResource(R.string.device_model), style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
            StatusBadge(
                if (klStatus.usable) stringResource(R.string.device_status_ready) else stringResource(R.string.device_status_needs_kl),
                positive = klStatus.usable,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Text(stringResource(R.string.device_verified_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SyncSummaryCard(syncState, klStatus, lastSyncAtMillis, control, onSync, onCancel)
        SyncTimeline(syncState)
        PairingHelpCard()

        BridgeCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.device_autosync), style = MaterialTheme.typography.titleMedium)
                    Text(autoBle.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = autoBle.enabled, onCheckedChange = onAutoBleEnabled)
            }
        }
        BridgeCard {
            Text(stringResource(R.string.device_health_connect), style = MaterialTheme.typography.titleMedium)
            Text(healthStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (pendingExport > 0) Text(stringResource(R.string.device_pending_export, pendingExport), style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = onProfiles, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.device_profiles)) }
        OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.device_diagnostics)) }
    }
}

/** Decorative scale illustration. The pulse is skipped when the system animation scale is 0. */
@Composable
private fun ScaleVisual(active: Boolean, modifier: Modifier = Modifier) {
    val animationsEnabled = rememberAnimationsEnabled()
    val pulse by if (active && animationsEnabled) {
        rememberInfiniteTransition(label = "scalePulse").animateFloat(0.35f, 0.9f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "pulse")
    } else androidx.compose.runtime.rememberUpdatedState(if (active) 0.7f else 0.35f)
    Canvas(modifier.size(150.dp)) {
        val s = size.minDimension
        drawCircle(Brush.radialGradient(listOf(BridgePalette.cyan.copy(alpha = pulse * 0.35f), Color.Transparent)), radius = s * 0.72f)
        val body = Size(s * 0.78f, s * 0.78f)
        val topLeft = Offset((size.width - body.width) / 2f, (size.height - body.height) / 2f)
        drawRoundRect(
            Brush.linearGradient(listOf(BridgePalette.surfaceHighlight, BridgePalette.surface)),
            topLeft, body, CornerRadius(s * 0.14f),
        )
        drawRoundRect(BridgePalette.cyan.copy(alpha = 0.7f), topLeft, body, CornerRadius(s * 0.14f), style = Stroke(s * 0.012f))
        val display = Size(body.width * 0.46f, body.height * 0.17f)
        val dTop = Offset(size.width / 2f - display.width / 2f, topLeft.y + body.height * 0.14f)
        drawRoundRect(Color(0xFF031019), dTop, display, CornerRadius(s * 0.04f))
        drawRoundRect(BridgePalette.cyan.copy(alpha = pulse), dTop, display, CornerRadius(s * 0.04f), style = Stroke(s * 0.01f))
        listOf(-0.2f, 0.2f).forEach { dx ->
            drawCircle(BridgePalette.teal.copy(alpha = 0.55f), s * 0.07f, Offset(size.width / 2f + body.width * dx, topLeft.y + body.height * 0.68f), style = Stroke(s * 0.01f))
        }
    }
}

@Composable
private fun SyncTimeline(state: SyncUiState) {
    BridgeCard {
        Text(stringResource(R.string.device_timeline), style = MaterialTheme.typography.titleMedium)
        val activeIndex = syncTimeline.indexOf(state.phase).let { if (state.phase == SyncPhase.PAIRING) syncTimeline.indexOf(SyncPhase.CONNECTING) else it }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            syncTimeline.forEachIndexed { index, phase ->
                val reached = activeIndex >= 0 && index <= activeIndex
                val current = index == activeIndex && state.isBusy
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(10.dp).clip(CircleShape)
                            .background(if (reached) BridgePalette.cyan else BridgePalette.outline),
                    )
                    Text(
                        stringResource(phase.labelRes()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (current) BridgePalette.cyan else if (reached) BridgePalette.text else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.isFailed) {
                Text(
                    state.failure.messageRes()?.let { stringResource(it) } ?: stringResource(R.string.sync_phase_failed),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
internal fun PairingHelpCard() {
    BridgeCard {
        Text(stringResource(R.string.pairing_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.pairing_unverified), style = MaterialTheme.typography.bodySmall, color = BridgePalette.teal)
        Text(stringResource(R.string.pairing_stage_a), style = MaterialTheme.typography.titleSmall)
        listOf(R.string.pairing_a_1, R.string.pairing_a_2, R.string.pairing_a_3).forEachIndexed { i, res ->
            Text("${i + 1}. " + stringResource(res), style = MaterialTheme.typography.bodyMedium)
        }
        Text(stringResource(R.string.pairing_a_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.pairing_stage_b), style = MaterialTheme.typography.titleSmall)
        listOf(R.string.pairing_b_1, R.string.pairing_b_2, R.string.pairing_b_3, R.string.pairing_b_4).forEachIndexed { i, res ->
            Text("${i + 1}. " + stringResource(res), style = MaterialTheme.typography.bodyMedium)
        }
        Text(stringResource(R.string.pairing_b_note), style = MaterialTheme.typography.bodySmall, color = BridgePalette.teal)
    }
}
