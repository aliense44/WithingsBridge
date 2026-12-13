package pl.local.withingsbridge.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R
import pl.local.withingsbridge.ble.AutoBleSnapshot
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementHistoryGrouper
import pl.local.withingsbridge.security.KlStoreStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun BridgeHeader(title: String, onMore: () -> Unit) {
    Surface(color = Color(0xFF061522)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BridgeLogo(Modifier.size(48.dp), "Logo Withings Bridge")
            Column(Modifier.weight(1f)) {
                Text("Withings Bridge", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onMore, modifier = Modifier.size(48.dp)) {
                BridgeIcon(BridgeIconKind.SETTINGS, tint = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
internal fun BridgeLogo(modifier: Modifier = Modifier, contentDescription: String?) {
    Box(modifier.clip(RoundedCornerShape(14.dp))) {
        Image(
            painter = painterResource(R.drawable.bridge_logo),
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.16f; scaleY = 1.16f },
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
internal fun HomePage(
    status: String,
    measurements: List<MeasurementEntity>,
    healthStatus: String,
    count: Int,
    pending: Int,
    klStatus: KlStoreStatus,
    autoBle: AutoBleSnapshot,
    lastSyncAtMillis: Long?,
    profiles: List<LocalProfile>,
    onSync: () -> Unit,
    onCancel: () -> Unit,
    onHistory: () -> Unit,
    onProfiles: () -> Unit,
    onAnalysis: () -> Unit,
    onMore: () -> Unit,
    onAutoBleEnabled: (Boolean) -> Unit,
) {
    val groups = remember(measurements) { MeasurementHistoryGrouper.group(measurements) }
    val latestGroup = groups.firstOrNull()
    val latest = latestGroup?.primary
    val previousWeight = latest?.let { current ->
        groups.drop(1).asSequence()
            .filter { sameComparisonProfile(current, it.primary) }
            .mapNotNull { it.records.firstOrNull { row -> row.weightKg != null }?.weightKg }
            .firstOrNull()
    }
    val weightChange = latest?.weightKg?.let { currentWeight -> previousWeight?.let { currentWeight - it } }
    val busy = status.contains("Szukam") || status.contains("Nawiązuję") || status.contains("Połączono") ||
        status.contains("Uwierzytelniam") || status.contains("Znaleziono") || status.contains("Przygotowuję")
    val control = syncButtonState(busy, klStatus)
    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        DeviceCard(
            model = "${pl.local.withingsbridge.devices.Wbs13ScaleAdapter.descriptor.displayName} · ${pl.local.withingsbridge.devices.Wbs13ScaleAdapter.descriptor.model}",
            status = when { busy -> "Synchronizacja"; klStatus.usable -> "Gotowa"; else -> "Wymaga klucza" },
            lastSync = lastSyncAtMillis?.let(::formatHomeDate) ?: "brak udanej synchronizacji",
            onSync = if (busy) onCancel else onSync,
            syncLabel = if (count == 0 && !busy) "Dodaj wagę" else control.label,
            syncEnabled = control.enabled,
        )
        if (count == 0) {
            BridgeCard {
                Text("Twoja lokalna historia zaczyna się tutaj", style = MaterialTheme.typography.titleLarge)
                Text("Włącz Bluetooth, zapisz KL i zbliż się do wagi. Odczyty zostaną zapisane na tym telefonie.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        control.hint?.let { hint ->
            BridgeCard { Text(hint, color = MaterialTheme.colorScheme.primary) }
        }

        SyncStatusCard(
            title = "Automatyczna synchronizacja",
            description = "${autoBle.message}\nBody Smart WBS13 · ${profiles.size} profili lokalnych",
            checked = autoBle.enabled,
            onCheckedChange = onAutoBleEnabled,
        )

        if (largeText) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricSummaryCard("Pomiary", count.toString(), Modifier.fillMaxWidth(), onHistory)
                MetricSummaryCard("Do eksportu", pending.toString(), Modifier.fillMaxWidth(), onMore)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricSummaryCard("Profile", profiles.size.toString(), Modifier.fillMaxWidth(), onProfiles)
                MetricSummaryCard("Health Connect", "Otwórz", Modifier.fillMaxWidth(), onMore)
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricSummaryCard("Pomiary", count.toString(), Modifier.weight(1f), onHistory)
                MetricSummaryCard("Do eksportu", pending.toString(), Modifier.weight(1f), onMore)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricSummaryCard("Profile", profiles.size.toString(), Modifier.weight(1f), onProfiles)
                MetricSummaryCard("Health Connect", "Otwórz", Modifier.weight(1f), onMore)
            }
        }

        BridgeCard {
            Text("Ostatni pomiar", style = MaterialTheme.typography.titleMedium)
            if (latest == null) {
                Text("Brak zapisanych odczytów.", style = MaterialTheme.typography.headlineSmall)
                Text("Po synchronizacji pokażemy tu datę, profil i rzeczywiste wartości z wagi.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                latest.weightKg?.let { weight ->
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(formatHomeNumber(weight), style = MaterialTheme.typography.headlineLarge, color = BridgePalette.cyan)
                        Text("kg", modifier = Modifier.padding(bottom = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(formatHomeDate(latest.measuredAtMillis) + if (latest.timestampEstimated) " · czas przybliżony" else "")
                StatusBadge(homeProfileLabel(latest), positive = !latest.manualProfile.isNullOrBlank())
                weightChange?.let { change ->
                    val prefix = if (change > 0) "+" else ""
                    Text("$prefix${formatHomeNumber(change)} kg od poprzedniego pomiaru", color = MaterialTheme.colorScheme.primary)
                }
            }
            Text("Health Connect · $healthStatus", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = onAnalysis, modifier = Modifier.fillMaxWidth()) { Text("Otwórz analizę") }
        }
        if (!largeText) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onAnalysis, modifier = Modifier.weight(1f)) { Text("Analiza") }
                OutlinedButton(onClick = onHistory, modifier = Modifier.weight(1f)) { Text("Historia") }
            }
        }
        SecondaryButton("Więcej ustawień i diagnostyki", onMore, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun MetricSummaryCard(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF123047)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ProfilesPage(
    sourceUserIds: List<Long>,
    mappings: List<pl.local.withingsbridge.data.WppProfileMapping>,
    profiles: List<LocalProfile>,
    measurements: List<MeasurementEntity>,
    onMap: (Long, String, Boolean, Boolean) -> Unit,
    onSaveProfile: (String?, String) -> Unit,
    onProfileHeight: (String, String) -> Unit,
    onProfileConsent: (String, Boolean) -> Unit,
    onProfileAutoExport: (String, Boolean) -> Unit,
    onArchiveProfile: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Profile lokalne", style = MaterialTheme.typography.headlineMedium)
        Text("Utwórz profile lokalne i jawnie mapuj numeryczne identyfikatory zwracane przez wagę. Wartości pomiarów nie są używane do rozpoznawania osób.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        WppProfileMappingCard(
            sourceUserIds = sourceUserIds,
            mappings = mappings,
            profiles = profiles,
            profileMeasurementCounts = profiles.associate { profile ->
                profile.name to measurements.count { it.manualProfile.equals(profile.name, ignoreCase = true) }
            },
            onMap = onMap,
            onSaveProfile = onSaveProfile,
            onProfileHeight = onProfileHeight,
            onProfileConsent = onProfileConsent,
            onProfileAutoExport = onProfileAutoExport,
            onArchiveProfile = onArchiveProfile,
        )
    }
}

private fun homeProfileLabel(record: MeasurementEntity): String = when {
    record.guest -> "Gość"
    !record.manualProfile.isNullOrBlank() -> record.manualProfile
    record.sourceUserId != null -> "ID WPP ${record.sourceUserId} · nieprzypisany"
    else -> "Nieprzypisany"
}

private fun sameComparisonProfile(current: MeasurementEntity, previous: MeasurementEntity): Boolean = when {
    current.guest -> previous.guest
    !current.manualProfile.isNullOrBlank() -> previous.manualProfile == current.manualProfile
    current.sourceUserId != null -> !previous.guest && previous.sourceUserId == current.sourceUserId
    else -> false
}

private fun formatHomeNumber(value: Double): String = String.format(Locale.forLanguageTag("pl-PL"), "%.1f", value)

private fun formatHomeDate(epochMillis: Long): String = DateTimeFormatter
    .ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("pl-PL"))
    .withZone(ZoneId.systemDefault())
    .format(Instant.ofEpochMilli(epochMillis))
