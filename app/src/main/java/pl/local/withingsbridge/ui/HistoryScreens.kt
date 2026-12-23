package pl.local.withingsbridge.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementMapper
import pl.local.withingsbridge.data.MeasurementHistoryGroup
import pl.local.withingsbridge.data.ProfileHeightChange
import pl.local.withingsbridge.data.ProfileHeightTimeline
import pl.local.withingsbridge.data.MeasurementHistoryGrouper

/** History tab: one entry per weigh-in (grouped by the existing grouper), newest first. */
@Composable
internal fun HistoryPage(
    measurements: List<MeasurementEntity>,
    profiles: List<LocalProfile>,
    onOpen: (MeasurementHistoryGroup) -> Unit,
) {
    val groups = remember(measurements) { MeasurementHistoryGrouper.group(measurements) }
    if (groups.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(BridgeSpacing.page), verticalArrangement = Arrangement.Center) {
            BridgeCard(featured = true) {
                Text(stringResource(R.string.history_empty_title), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.history_empty_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    var statusName by rememberSaveable { mutableStateOf(HistoryStatusFilter.ALL.name) }
    var profileFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val status = HistoryStatusFilter.valueOf(statusName)
    // A profile that disappeared (archived) must not leave the list empty with no way back.
    val activeProfileFilter = profileFilter?.takeIf { name -> profiles.any { it.name.equals(name, true) } }
    val visible = remember(groups, status, activeProfileFilter) { HistoryLogic.filter(groups, status, activeProfileFilter) }
    val statusDescription = stringResource(R.string.history_filter_cd)
    val profileDescription = stringResource(R.string.history_filter_profile_cd)

    Column(Modifier.fillMaxSize().padding(horizontal = BridgeSpacing.page), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).semantics { contentDescription = statusDescription },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(status == HistoryStatusFilter.ALL, { statusName = HistoryStatusFilter.ALL.name }, { Text(stringResource(R.string.history_filter_all)) })
            FilterChip(status == HistoryStatusFilter.UNASSIGNED, { statusName = HistoryStatusFilter.UNASSIGNED.name }, { Text(stringResource(R.string.history_filter_unassigned)) })
            FilterChip(status == HistoryStatusFilter.ASSIGNED, { statusName = HistoryStatusFilter.ASSIGNED.name }, { Text(stringResource(R.string.history_filter_assigned)) })
        }
        if (profiles.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).semantics { contentDescription = profileDescription },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(activeProfileFilter == null, { profileFilter = null }, { Text(stringResource(R.string.history_filter_all_profiles)) })
                profiles.forEach { profile ->
                    FilterChip(
                        selected = activeProfileFilter.equals(profile.name, true),
                        onClick = { profileFilter = profile.name },
                        label = { Text(profile.name, maxLines = 1) },
                    )
                }
            }
        }
        if (visible.isEmpty()) {
            Text(
                stringResource(R.string.history_none_in_filter),
                modifier = Modifier.padding(vertical = 20.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(visible, key = { it.key }) { group -> HistoryEntryCard(group, onClick = { onOpen(group) }) }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun HistoryEntryCard(group: MeasurementHistoryGroup, onClick: () -> Unit) {
    val primary = group.primary
    val shape = RoundedCornerShape(20.dp)
    val weight = group.records.firstNotNullOfOrNull { it.weightKg }
    val summary = remember(group) { MeasurementDetails.summary(group.records) }
    val openDescription = stringResource(R.string.history_open_cd)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).border(1.dp, BridgePalette.outline.copy(alpha = 0.65f), shape)
            .semantics { contentDescription = openDescription },
        shape = shape,
        color = BridgePalette.surface,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(formatHistoryDateTime(group.measuredAtMillis), style = MaterialTheme.typography.titleMedium)
                    Text(
                        primary.manualProfile?.takeIf { it.isNotBlank() } ?: stringResource(R.string.profile_unassigned),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (primary.timestampEstimated) {
                        Text(stringResource(R.string.history_estimated_time), style = MaterialTheme.typography.labelSmall, color = BridgePalette.teal)
                    }
                }
                val headline = weight?.let { "${formatDecimal(it)} kg" }
                    ?: group.records.firstNotNullOfOrNull { it.heartRateBpm }?.let { "${formatDecimal(it, 0)} bpm" }
                    ?: stringResource(R.string.history_no_weight)
                Text(headline, style = MaterialTheme.typography.titleLarge, color = BridgePalette.cyan, textAlign = TextAlign.End)
            }
            summary.forEach { row ->
                Text(
                    "${stringResource(row.metric.labelRes)}: ${formatDetailValue(row)}" +
                        if (row.source == ValueSource.CALCULATED) " · ${stringResource(R.string.badge_derived)}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (group.isCombinedWeighIn) {
                Text(
                    stringResource(R.string.history_combined, group.records.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Full-screen detail of one weigh-in. All values come from the stored records of the group. */
@Composable
internal fun MeasurementDetailPage(
    group: MeasurementHistoryGroup,
    profiles: List<LocalProfile>,
    onBack: () -> Unit,
    onAssign: (List<MeasurementEntity>, String?, Boolean?) -> Unit,
    onDelete: (List<MeasurementEntity>) -> Unit,
    heightHistory: List<ProfileHeightChange> = emptyList(),
) {
    val records = group.records
    val primary = group.primary
    val groupKey = group.key
    var confirmDelete by rememberSaveable(groupKey) { mutableStateOf(false) }
    val profile = primary.manualProfile?.let { name -> profiles.firstOrNull { it.name.equals(name, true) } }
    val heightAt = remember(heightHistory, profile?.name, profile?.heightCm) {
        ProfileHeightTimeline.resolver(heightHistory, profile?.name, profile?.heightCm)
    }
    val rows = remember(records, heightAt) { MeasurementDetails.rows(records, heightAt) }
    val weightRow = rows.firstOrNull { it.metric == DetailMetric.WEIGHT }
    val others = rows.filter { it.metric != DetailMetric.WEIGHT }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = BridgeSpacing.page, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val backDescription = stringResource(R.string.cd_back)
        val deleteDescription = stringResource(R.string.delete_measurement_cd)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = backDescription },
            ) {
                Text("‹  " + stringResource(R.string.detail_back))
            }
            IconButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = deleteDescription },
            ) {
                BridgeIcon(BridgeIconKind.TRASH, tint = MaterialTheme.colorScheme.error)
            }
        }
        BridgeCard(featured = true) {
            Text(
                stringResource(if (group.isCombinedWeighIn) R.string.detail_weigh_in_title else R.string.detail_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(formatHistoryDateTime(group.measuredAtMillis), style = MaterialTheme.typography.titleLarge)
            if (primary.timestampEstimated) {
                StatusBadge(stringResource(R.string.history_estimated_time))
            }
            if (weightRow != null) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(formatDecimal(weightRow.value), style = MaterialTheme.typography.displayMedium, color = BridgePalette.cyan)
                    Text("kg", modifier = Modifier.padding(bottom = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            DetailLine(stringResource(R.string.detail_profile), profileLabelText(primary))
        }

        BridgeCard {
            Text(stringResource(R.string.detail_values), style = MaterialTheme.typography.titleMedium)
            if (rows.isEmpty()) {
                Text(stringResource(R.string.detail_no_values), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            (listOfNotNull(weightRow) + others).forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = BridgePalette.outline.copy(alpha = 0.35f))
                ValueRow(row)
            }
            if (rows.any { it.metric == DetailMetric.BMI }) {
                Text(stringResource(R.string.body_bmi_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (rows.any { it.metric in setOf(DetailMetric.BODY_FAT, DetailMetric.LEAN, DetailMetric.MUSCLE, DetailMetric.WATER) }) {
                Text(stringResource(R.string.detail_bia_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        ReferenceRangeCard(rows)

        BridgeCard {
            Text(stringResource(R.string.detail_health_connect), style = MaterialTheme.typography.titleMedium)
            if (records.any { it.guest }) {
                Text(stringResource(R.string.detail_guest_note), style = MaterialTheme.typography.bodySmall)
            }
            records.forEachIndexed { index, record ->
                val label = exportStatusRes(record.exportStatus)?.let { stringResource(it) } ?: record.exportStatus
                val prefix = if (records.size > 1) stringResource(R.string.detail_source_n, index + 1) else stringResource(R.string.detail_status)
                DetailLine(prefix, label)
                if (!record.exportError.isNullOrBlank()) {
                    Text(exportErrorText(record.exportError), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        AssignmentCard(group, groupKey, profiles, onAssign)

        WppDetailsCard(group, rows)
        Spacer(Modifier.height(8.dp))
    }

    if (confirmDelete) {
        val valueText = weightRow?.let { formatDetailValue(it) }
            ?: records.firstNotNullOfOrNull { it.heartRateBpm }?.let { "${formatDecimal(it, 0)} bpm" }
            ?: stringResource(R.string.history_no_weight)
        val bodyText = stringResource(
            R.string.delete_measurement_body,
            formatHistoryDateTime(group.measuredAtMillis),
            valueText,
        )
        val scopeText = if (group.isCombinedWeighIn) {
            stringResource(R.string.delete_measurement_group_note, records.size)
        } else {
            stringResource(R.string.delete_measurement_single_note)
        }
        val healthConnectText = stringResource(R.string.delete_measurement_health_connect_note)
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_measurement_title)) },
            text = { Text(bodyText + "\n\n" + scopeText + "\n\n" + healthConnectText) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(records)
                }) { Text(stringResource(R.string.delete_measurement_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun AssignmentCard(
    group: MeasurementHistoryGroup,
    groupKey: String,
    profiles: List<LocalProfile>,
    onAssign: (List<MeasurementEntity>, String?, Boolean?) -> Unit,
) {
    val records = group.records
    val primary = group.primary
    var profile by remember(groupKey, primary.manualProfile) { mutableStateOf(primary.manualProfile.orEmpty()) }
    val exportable = HealthExportTypes.exportableRecords(records)
    var approvalChoice by remember(groupKey) { mutableStateOf<Boolean?>(null) }
    val initiallyAllApproved = exportable.isNotEmpty() && exportable.all { it.exportApproved }
    val approved = approvalChoice ?: initiallyAllApproved
    val typeLabels = HealthExportTypes.labelRes(exportable).map { stringResource(it) }
    // Height is profile data, not a measurement metric, so it is added here only when the chosen profile has one.
    val consentTypes = if (profiles.firstOrNull { it.name.equals(profile, true) }?.heightCm != null) {
        typeLabels + stringResource(R.string.export_type_height)
    } else typeLabels
    BridgeCard {
        Text(stringResource(R.string.detail_assign_title, records.size), style = MaterialTheme.typography.titleMedium)
        if (profiles.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                profiles.forEach { p ->
                    FilterChip(profile.equals(p.name, true), { profile = p.name }, { Text(p.name, maxLines = 1) })
                }
            }
        }
        OutlinedTextField(
            profile,
            { profile = it },
            label = { Text(stringResource(R.string.detail_profile_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            if (consentTypes.isEmpty()) stringResource(R.string.detail_no_export_types)
            else stringResource(R.string.detail_export_consent_covers, consentTypes.joinToString()),
            style = MaterialTheme.typography.bodySmall,
        )
        if (exportable.map { it.exportApproved }.distinct().size > 1 && approvalChoice == null) {
            Text(stringResource(R.string.detail_partial_consent), style = MaterialTheme.typography.bodySmall)
        }
        Row(
            Modifier.fillMaxWidth().clickable(enabled = profile.isNotBlank() && exportable.isNotEmpty()) { approvalChoice = !approved },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = approved,
                onCheckedChange = { approvalChoice = it },
                enabled = profile.isNotBlank() && exportable.isNotEmpty(),
            )
            Text(stringResource(R.string.detail_allow_export), style = MaterialTheme.typography.bodySmall)
        }
        PrimaryButton(
            stringResource(R.string.detail_save_assignment),
            onClick = { onAssign(records, profile.trim().takeIf(String::isNotEmpty), approvalChoice) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun WppDetailsCard(group: MeasurementHistoryGroup, rows: List<DetailRow>) {
    var expanded by rememberSaveable(group.key) { mutableStateOf(false) }
    val records = group.records
    val rawEntries = records.flatMap { record -> record.rawValues.split(';').filter(String::isNotBlank) }
    val rawTypes = rawEntries.mapNotNull { it.substringBefore(':').toIntOrNull() }.distinct().sorted()
    val unmappedTypes = rawTypes.filterNot { type -> MeasurementMapper.isKnownType(type) }
    val directMetricCount = rows.count { it.source == ValueSource.SCALE }
    val calculatedMetricCount = rows.count { it.source == ValueSource.CALCULATED }
    BridgeCard {
        Text(stringResource(R.string.detail_source_records), style = MaterialTheme.typography.titleMedium)
        Text(
            if (records.size > 1) stringResource(R.string.detail_source_count, records.size) else stringResource(R.string.detail_source_single),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(if (expanded) R.string.detail_hide_wpp else R.string.detail_show_wpp))
        }
        if (expanded) {
            Text(
                stringResource(
                    R.string.detail_wpp_audit_summary,
                    rawEntries.size,
                    rawTypes.size,
                    directMetricCount,
                    calculatedMetricCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (unmappedTypes.isNotEmpty()) {
                Text(
                    stringResource(R.string.detail_wpp_unknown_types, unmappedTypes.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = BridgePalette.teal,
                )
            }
            val dash = stringResource(R.string.value_none)
            records.forEachIndexed { index, record ->
                Text(
                    stringResource(
                        R.string.detail_wpp_source,
                        index + 1,
                        record.measurementUid?.toString() ?: dash,
                        record.validUserIdCount?.toString() ?: dash,
                        record.scaleUserIds.ifBlank { dash },
                        record.sourceUserId?.toString() ?: dash,
                        record.algorithm?.toString() ?: dash,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (record.rawValues.isNotBlank()) {
                    Text(stringResource(R.string.detail_wpp_raw, record.rawValues), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (record.wppDiagnostics.isNotBlank()) {
                    Text(
                        stringResource(R.string.detail_wpp_extended_metadata, record.wppDiagnostics),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ValueRow(row: DetailRow) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(row.metric.labelRes), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(if (row.source == ValueSource.CALCULATED) R.string.detail_source_calculated else R.string.detail_source_scale),
                style = MaterialTheme.typography.labelSmall,
                color = if (row.source == ValueSource.CALCULATED) BridgePalette.teal else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(formatDetailValue(row), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, modifier = Modifier.weight(0.4f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, modifier = Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End)
    }
}

@Composable
internal fun formatDetailValue(row: DetailRow): String {
    val number = formatDecimal(row.value, row.metric.digits)
    val unit = row.metric.unit.symbol ?: row.metric.unit.labelRes?.let { stringResource(it) }
    return when {
        unit == null -> number
        row.metric.unit == UnitKind.PERCENT -> "$number%"
        else -> "$number $unit"
    }
}

@Composable
internal fun profileLabelText(record: MeasurementEntity): String = when {
    !record.manualProfile.isNullOrBlank() && record.profileAssignmentSource == "WPP_MAP" ->
        stringResource(R.string.profile_label_wpp_map, record.manualProfile)
    !record.manualProfile.isNullOrBlank() -> stringResource(R.string.profile_label_manual, record.manualProfile)
    record.guest -> stringResource(R.string.profile_label_guest)
    record.sourceUserId != null -> stringResource(R.string.profile_label_wpp_unassigned, record.sourceUserId.toString())
    record.validUserIdCount != null && record.validUserIdCount > 1 -> stringResource(R.string.profile_label_ambiguous)
    else -> stringResource(R.string.profile_label_none)
}

/** Persisted legacy Polish text written by the DAO policy query; shown in the current app language. */
@Composable
internal fun exportErrorText(stored: String): String =
    if (stored == "Pominięto zgodnie z polityką kolejnych ważeń.") stringResource(R.string.export_skipped_policy_text) else stored
