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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    Surface(color = BridgePalette.background) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BridgeLogo(Modifier.size(48.dp), androidx.compose.ui.res.stringResource(R.string.cd_logo))
            Column(Modifier.weight(1f)) {
                Text("Withings Bridge", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val settingsDescription = androidx.compose.ui.res.stringResource(R.string.cd_settings)
            IconButton(onClick = onMore, modifier = Modifier.size(48.dp).semantics { contentDescription = settingsDescription }) {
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
internal fun ProfilesPage(
    sourceUserIds: List<Long>,
    mappings: List<pl.local.withingsbridge.data.WppProfileMapping>,
    profiles: List<LocalProfile>,
    measurements: List<MeasurementEntity>,
    onMap: (Long, String, Boolean, Boolean) -> Unit,
    onSaveProfile: (String?, String) -> Unit,
    onProfileHeight: (String, String) -> Unit,
    onProfileDemographics: (String, String, String) -> Unit,
    onProfileConsent: (String, Boolean) -> Unit,
    onProfileAutoExport: (String, Boolean) -> Unit,
    onArchiveProfile: (String) -> Unit,
    defaultProfileMode: String,
    pinnedProfile: String?,
    onDefaultProfileMode: (String) -> Unit,
    onPinnedProfile: (String?) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(androidx.compose.ui.res.stringResource(R.string.profiles_title), style = MaterialTheme.typography.headlineMedium)
        Text(androidx.compose.ui.res.stringResource(R.string.profiles_intro), color = MaterialTheme.colorScheme.onSurfaceVariant)
        ProfileDisplaySettingsCard(
            profiles = profiles,
            defaultProfileMode = defaultProfileMode,
            pinnedProfile = pinnedProfile,
            onDefaultProfileMode = onDefaultProfileMode,
            onPinnedProfile = onPinnedProfile,
        )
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
            onProfileDemographics = onProfileDemographics,
            onProfileConsent = onProfileConsent,
            onProfileAutoExport = onProfileAutoExport,
            onArchiveProfile = onArchiveProfile,
        )
    }
}

@Composable
private fun ProfileDisplaySettingsCard(
    profiles: List<LocalProfile>,
    defaultProfileMode: String,
    pinnedProfile: String?,
    onDefaultProfileMode: (String) -> Unit,
    onPinnedProfile: (String?) -> Unit,
) {
    BridgeCard {
        Text(androidx.compose.ui.res.stringResource(R.string.prof_default_title), style = MaterialTheme.typography.titleMedium)
        Text(
            androidx.compose.ui.res.stringResource(R.string.prof_default_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = defaultProfileMode == ProfilePreferenceLogic.LAST_USED,
                onClick = { onDefaultProfileMode(ProfilePreferenceLogic.LAST_USED) },
                label = { Text(androidx.compose.ui.res.stringResource(R.string.prof_default_last_used), maxLines = 1) },
            )
            profiles.forEach { profile ->
                FilterChip(
                    selected = defaultProfileMode.equals(profile.name, ignoreCase = true),
                    onClick = { onDefaultProfileMode(profile.name) },
                    label = { Text(profile.name, maxLines = 1) },
                )
            }
        }
        Text(androidx.compose.ui.res.stringResource(R.string.prof_order_title), style = MaterialTheme.typography.titleMedium)
        Text(
            androidx.compose.ui.res.stringResource(R.string.prof_order_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = pinnedProfile == null,
                onClick = { onPinnedProfile(null) },
                label = { Text(androidx.compose.ui.res.stringResource(R.string.prof_order_none), maxLines = 1) },
            )
            profiles.forEach { profile ->
                FilterChip(
                    selected = pinnedProfile.equals(profile.name, ignoreCase = true),
                    onClick = { onPinnedProfile(profile.name) },
                    label = { Text(profile.name, maxLines = 1) },
                )
            }
        }
    }
}

internal fun sameComparisonProfile(current: MeasurementEntity, previous: MeasurementEntity): Boolean = when {
    current.guest -> previous.guest
    !current.manualProfile.isNullOrBlank() -> previous.manualProfile == current.manualProfile
    current.sourceUserId != null -> !previous.guest && previous.sourceUserId == current.sourceUserId
    else -> false
}

