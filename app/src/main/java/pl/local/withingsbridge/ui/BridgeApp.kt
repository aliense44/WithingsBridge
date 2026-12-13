package pl.local.withingsbridge.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.DiagnosticsRedactor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import pl.local.withingsbridge.ble.AutoBleController
import pl.local.withingsbridge.ble.AutoBleSnapshot
import pl.local.withingsbridge.BuildConfig
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementHistoryGroup
import pl.local.withingsbridge.data.MeasurementHistoryGrouper
import pl.local.withingsbridge.health.AutomaticExportSettings
import pl.local.withingsbridge.health.RepeatedWeighInPolicy
import pl.local.withingsbridge.security.KlInput
import pl.local.withingsbridge.security.KlStoreStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class Tab(val labelRes: Int, val icon: BridgeIconKind) {
    TODAY(R.string.nav_today, BridgeIconKind.HOME),
    BODY(R.string.nav_body, BridgeIconKind.BODY),
    TRENDS(R.string.nav_trends, BridgeIconKind.ANALYSIS),
    DEVICE(R.string.nav_device, BridgeIconKind.SCALE),
}

/** Secondary screens reached from Today or Device; Back returns to the tab that opened them. */
private enum class SubPage(val labelRes: Int) {
    HISTORY(R.string.sub_history),
    PROFILES(R.string.sub_profiles),
    SETTINGS(R.string.sub_settings),
}

@Composable
fun BridgeApp(viewModel: BridgeViewModel = viewModel()) {
    val context = LocalContext.current
    val status by viewModel.status.collectAsStateWithLifecycle()
    val manualLastSyncAt by viewModel.lastSyncAtMillis.collectAsStateWithLifecycle()
    val healthStatus by viewModel.healthStatus.collectAsStateWithLifecycle()
    val measurements by viewModel.measurements.collectAsStateWithLifecycle()
    val count by viewModel.measurementCount.collectAsStateWithLifecycle()
    val pending by viewModel.pendingCount.collectAsStateWithLifecycle()
    val exported by viewModel.exportedCount.collectAsStateWithLifecycle()
    val exportErrors by viewModel.exportErrorCount.collectAsStateWithLifecycle()
    val knownSourceUserIds by viewModel.knownSourceUserIds.collectAsStateWithLifecycle()
    val profileMappings by viewModel.profileMappings.collectAsStateWithLifecycle()
    val profiles by viewModel.activeProfiles.collectAsStateWithLifecycle()
    val allProfiles by viewModel.profiles.collectAsStateWithLifecycle()
    val keyMessage by viewModel.keyMessage.collectAsStateWithLifecycle()
    val klStatus by viewModel.klStatus.collectAsStateWithLifecycle()
    val bleScanDiagnostics by viewModel.bleScanDiagnostics.collectAsStateWithLifecycle()
    val autoBle by viewModel.autoBle.collectAsStateWithLifecycle()
    val autoExportSettings by viewModel.autoExportSettings.collectAsStateWithLifecycle()
    val healthReadback by viewModel.healthReadback.collectAsStateWithLifecycle()
    val hasKl = klStatus.usable
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    var tabName by rememberSaveable { mutableStateOf(Tab.TODAY.name) }
    var subPageName by rememberSaveable { mutableStateOf<String?>(null) }
    var profileKey by rememberSaveable { mutableStateOf<String?>(null) }
    val tab = Tab.valueOf(tabName)
    val subPage = subPageName?.let { SubPage.valueOf(it) }
    val selection = ProfileSelectionLogic.resolve(profileKey, profiles)
    val onSelectProfile: (ProfileSelection) -> Unit = { profileKey = ProfileSelectionLogic.keyOf(it) }
    val scope = rememberCoroutineScope()
    // The KL text lives only in plain remember state: never saved instance state, never the ViewModel.
    var keyInput by remember { mutableStateOf("") }
    var setupCompleted by rememberSaveable { mutableStateOf(SetupWizardStore.isComplete(context) || klStatus.usable) }
    var selectedHistoryRecords by remember { mutableStateOf<List<MeasurementEntity>?>(null) }
    var batteryOptimizationIgnored by remember { mutableStateOf(AutoBleController.batteryOptimizationIgnored(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val bluetoothPermissions = remember {
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) viewModel.startSync()
        else {
            viewModel.reportStatus("Nadaj aplikacji uprawnienie „Urządzenia w pobliżu” w ustawieniach Androida, aby odczytywać wagę.")
            viewModel.reportSyncFailure(pl.local.withingsbridge.sync.SyncFailure.PERMISSION)
        }
    }
    val backgroundPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        val bluetoothGranted = bluetoothPermissions.all { permission ->
            androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (bluetoothGranted) {
            viewModel.setAutoBleEnabled(true)
        } else {
            viewModel.setAutoBleEnabled(false)
            viewModel.reportStatus("Nadaj uprawnienie „Urządzenia w pobliżu”, aby włączyć automatyczne wykrywanie.")
        }
    }
    val healthPermissionLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        viewModel.refreshHealthStatus()
    }
    val healthReadPermissionLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        viewModel.refreshHealthStatus()
    }
    val measurementsCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) viewModel.exportMeasurementsCsv(uri)
    }

    val requestSync = {
        if (!hasKl) {
            viewModel.reportStatus(klStatus.userMessage())
        } else {
            val missing = bluetoothPermissions.filter {
                androidx.core.content.ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) viewModel.startSync() else bluetoothPermissionLauncher.launch(missing.toTypedArray())
        }
    }
    val setAutoBleEnabled: (Boolean) -> Unit = { enabled ->
        if (!enabled) viewModel.setAutoBleEnabled(false)
        else {
            val missing = bluetoothPermissions.filter {
                androidx.core.content.ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) viewModel.setAutoBleEnabled(true)
            else backgroundPermissionLauncher.launch(missing.toTypedArray())
        }
    }

    val finishSetup = {
        SetupWizardStore.markComplete(context)
        setupCompleted = true
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshHealthStatus()
                viewModel.refreshAutoBleStatus()
                batteryOptimizationIgnored = AutoBleController.batteryOptimizationIgnored(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BridgeTheme {
        if (!setupCompleted) {
            SetupWizardScreen(
                klStatus = klStatus,
                keyInput = keyInput,
                keyMessage = keyMessage,
                syncState = syncState,
                healthStatus = healthStatus,
                autoBle = autoBle,
                sourceUserIds = knownSourceUserIds,
                profileMappings = profileMappings,
                profiles = profiles,
                onKeyInput = { keyInput = it; viewModel.clearKeyMessage() },
                onSaveKey = {
                    val chars = KlInput.normalize(keyInput).toCharArray()
                    keyInput = ""
                    viewModel.saveKl(chars)
                },
                onSync = requestSync,
                onMapWppUser = viewModel::mapWppUser,
                onSaveProfile = viewModel::saveProfile,
                onProfileHeight = viewModel::setProfileHeight,
                onProfileConsent = viewModel::setProfileExportConsent,
                onProfileAutoExport = viewModel::setProfileAutoExport,
                onArchiveProfile = viewModel::archiveProfile,
                onHealthPermission = { healthPermissionLauncher.launch(viewModel.healthPermissions) },
                onAutoBleEnabled = setAutoBleEnabled,
                onFinish = finishSetup,
            )
        } else {
            BackHandler(enabled = subPage != null || tab != Tab.TODAY) {
                if (subPage != null) subPageName = null else tabName = Tab.TODAY.name
            }
            Scaffold(
                modifier = Modifier.fillMaxSize()
                    .background(BridgePalette.background)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding(),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    BridgeHeader(
                        title = stringResource(subPage?.labelRes ?: tab.labelRes),
                        onMore = { subPageName = SubPage.SETTINGS.name },
                    )
                },
                bottomBar = {
                    NavigationBar(
                        containerColor = BridgePalette.backgroundLift,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                    ) {
                        Tab.entries.forEach { destination ->
                            val label = stringResource(destination.labelRes)
                            NavigationBarItem(
                                selected = subPage == null && tab == destination,
                                onClick = { subPageName = null; tabName = destination.name },
                                icon = {
                                    BridgeIcon(
                                        destination.icon,
                                        tint = if (tab == destination) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                                label = { Text(label, maxLines = 1) },
                            )
                        }
                    }
                },
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    val lastSyncAt = listOfNotNull(manualLastSyncAt, autoBle.lastSyncMillis).maxOrNull()
                    when (subPage) {
                        SubPage.HISTORY -> HistoryPage(measurements, onSelect = { selectedHistoryRecords = it })
                        SubPage.PROFILES -> ProfilesPage(
                            sourceUserIds = knownSourceUserIds,
                            mappings = profileMappings,
                            profiles = profiles,
                            measurements = measurements,
                            onMap = viewModel::mapWppUser,
                            onSaveProfile = viewModel::saveProfile,
                            onProfileHeight = viewModel::setProfileHeight,
                            onProfileConsent = viewModel::setProfileExportConsent,
                            onProfileAutoExport = viewModel::setProfileAutoExport,
                            onArchiveProfile = viewModel::archiveProfile,
                        )
                        SubPage.SETTINGS -> SettingsPage(
                            klStatus = klStatus,
                            keyMessage = keyMessage,
                            keyInput = keyInput,
                            healthStatus = healthStatus,
                            status = status,
                            bleScanDiagnostics = bleScanDiagnostics,
                            autoBle = autoBle,
                            autoExportSettings = autoExportSettings,
                            healthReadback = healthReadback,
                            batteryOptimizationIgnored = batteryOptimizationIgnored,
                            pendingCount = pending,
                            exportedCount = exported,
                            exportErrorCount = exportErrors,
                            onKeyInput = { keyInput = it; viewModel.clearKeyMessage() },
                            onSaveKey = {
                                val chars = KlInput.normalize(keyInput).toCharArray()
                                keyInput = ""
                                viewModel.saveKl(chars)
                            },
                            onRemoveKey = viewModel::removeKl,
                            onManualSync = requestSync,
                            measurementCount = count,
                            onExportLocalData = { measurementsCsvLauncher.launch("withings-bridge-pomiary.csv") },
                            onDeleteLocalHistory = viewModel::deleteLocalHistory,
                            onHealthPermission = { healthPermissionLauncher.launch(viewModel.healthPermissions) },
                            onHealthReadPermission = { healthReadPermissionLauncher.launch(viewModel.healthReadPermissions) },
                            onExport = { viewModel.exportPending() },
                            onRetry = { viewModel.retryExports() },
                            onAutoBleEnabled = setAutoBleEnabled,
                            onAutoExportEnabled = viewModel::setAutomaticExportEnabled,
                            onExportPolicy = viewModel::setRepeatedWeighInPolicy,
                            onVerifyHealthReadback = viewModel::verifyHealthReadback,
                            onOpenBatterySettings = {
                                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                runCatching { context.startActivity(intent) }.onFailure {
                                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                                }
                            },
                            onCopyDiagnostics = {
                                // Reading the persisted log is disk I/O: do it off the main thread.
                                scope.launch {
                                    val text = viewModel.diagnosticsText()
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Withings Bridge — diagnostyka", text))
                                    viewModel.reportStatus("Skopiowano dziennik diagnostyczny bez klucza KL i pełnych adresów BT.")
                                }
                            },
                        )
                        null -> when (tab) {
                            Tab.TODAY -> TodayPage(
                                measurements = measurements,
                                profiles = profiles,
                                selection = selection,
                                onSelectProfile = onSelectProfile,
                                syncState = syncState,
                                klStatus = klStatus,
                                lastSyncAtMillis = lastSyncAt,
                                pendingExport = pending,
                                onSync = requestSync,
                                onCancel = viewModel::cancelSync,
                                onHistory = { subPageName = SubPage.HISTORY.name },
                                onTrends = { tabName = Tab.TRENDS.name },
                            )
                            Tab.BODY -> BodyPage(measurements, profiles, selection, onSelectProfile)
                            Tab.TRENDS -> TrendsPage(measurements, profiles, selection, onSelectProfile)
                            Tab.DEVICE -> DevicePage(
                                syncState = syncState,
                                klStatus = klStatus,
                                lastSyncAtMillis = lastSyncAt,
                                autoBle = autoBle,
                                healthStatus = healthStatus,
                                pendingExport = pending,
                                onSync = requestSync,
                                onCancel = viewModel::cancelSync,
                                onAutoBleEnabled = setAutoBleEnabled,
                                onProfiles = { subPageName = SubPage.PROFILES.name },
                                onSettings = { subPageName = SubPage.SETTINGS.name },
                            )
                        }
                    }
                }
            }
        }
        selectedHistoryRecords?.let { records ->
            MeasurementGroupDialog(
                records = records,
                onDismiss = { selectedHistoryRecords = null },
                onAssign = { groupRecords, name, export -> viewModel.assignProfiles(groupRecords, name, export) },
            )
        }
    }
}

@Composable
private fun HistoryPage(measurements: List<MeasurementEntity>, onSelect: (List<MeasurementEntity>) -> Unit) {
    if (measurements.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(BridgeSpacing.page), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            BridgeCard(featured = true) {
                Text("Historia pomiarów", style = MaterialTheme.typography.headlineSmall)
                Text("Zapisane odczyty pojawią się tutaj po synchronizacji.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    var filter by remember { mutableStateOf(0) }
    val groups = remember(measurements) { MeasurementHistoryGrouper.group(measurements) }
    val visible = groups.filter { group ->
        val assigned = !group.primary.manualProfile.isNullOrBlank()
        when (filter) {
            1 -> !assigned
            2 -> assigned
            else -> true
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = filter == 0, onClick = { filter = 0 }, label = { Text("Wszystkie") })
            FilterChip(selected = filter == 1, onClick = { filter = 1 }, label = { Text("Do przypisania") })
            FilterChip(selected = filter == 2, onClick = { filter = 2 }, label = { Text("Przypisane") })
        }
        if (visible.isEmpty()) {
            Text("Brak pomiarów w tej kategorii.", modifier = Modifier.padding(vertical = 20.dp))
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(visible, key = { it.key }) { group ->
                val primary = group.primary
                val value = primary.weightKg?.let { "${number(it)} kg" }
                    ?: primary.heartRateBpm?.let { "${number(it)} bpm" } ?: "Brak masy"
                val extraMetrics = historyMetrics(group.records)
                    .filterNot { it.first == "Masa ciała" }
                    .joinToString(" · ") { (label, amount) -> "$label: $amount" }
                val details = buildList {
                    if (extraMetrics.isNotBlank()) add(extraMetrics)
                    add("Health Connect: ${historyExportStatus(group)}")
                    if (group.isCombinedWeighIn) add("Jedno ważenie · ${group.records.size} rekordy źródłowe WPP")
                    add(if (group.records.size > 1) "Dotknij, aby zobaczyć ${group.records.size} źródła" else "Dotknij, aby zobaczyć szczegóły")
                }.joinToString("\n")
                MeasurementRow(
                    title = formatDate(group.measuredAtMillis),
                    subtitle = profileLabel(primary) + if (primary.timestampEstimated) " · czas przybliżony" else "",
                    value = value,
                    detail = details,
                    onClick = { onSelect(group.records) },
                )
            }
        }
    }
}

@Composable
private fun MeasurementGroupDialog(
    records: List<MeasurementEntity>,
    onDismiss: () -> Unit,
    onAssign: (List<MeasurementEntity>, String?, Boolean?) -> Unit,
) {
    val group = remember(records) { MeasurementHistoryGroup(records) }
    val primary = group.primary
    val groupKey = group.key
    var profile by remember(groupKey, primary.manualProfile) { mutableStateOf(primary.manualProfile.orEmpty()) }
    val exportableRecords = records.filter { !it.guest && healthConnectTypeNames(it).isNotEmpty() }
    var exportApprovalChoice by remember(groupKey) { mutableStateOf<Boolean?>(null) }
    val initiallyAllApproved = exportableRecords.isNotEmpty() && exportableRecords.all { it.exportApproved }
    val exportApproved = exportApprovalChoice ?: initiallyAllApproved
    var showWppDetails by remember(groupKey) { mutableStateOf(false) }
    val exportTypes = records.flatMap(::healthConnectTypeNames).distinct()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (group.isCombinedWeighIn) "Szczegóły ważenia" else "Szczegóły pomiaru") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(formatDate(group.measuredAtMillis) + if (records.any { it.timestampEstimated }) " (czas przybliżony)" else "")
                Text(profileLabel(primary))
                if (records.any { it.guest }) Text("WPP oznacza ten pomiar jako niejednoznaczny (attribution=1). Pozostaje lokalnie i nie jest eksportowany do Health Connect.")
                historyMetrics(records).forEach { (label, value) -> MetricLine(label, value) }
                records.forEach { record ->
                    Text("Status eksportu źródła: ${exportStatusLabel(record.exportStatus)}", style = MaterialTheme.typography.bodySmall)
                    if (!record.exportError.isNullOrBlank()) Text(record.exportError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                androidx.compose.material3.HorizontalDivider()
                Text("Przypisanie profilu dla ${records.size} rekordu(ów)", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(profile, { profile = it }, label = { Text("Nazwa profilu") }, singleLine = true)
                Text(
                    if (exportTypes.isEmpty()) "Ta karta nie zawiera obsługiwanych typów Health Connect."
                    else "Jawna zgoda obejmie: ${exportTypes.joinToString() }.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (exportableRecords.map { it.exportApproved }.distinct().size > 1 && exportApprovalChoice == null) {
                    Text("Zgoda jest obecnie ustawiona tylko dla części źródeł. Zapis bez zmiany pola zachowa te zgody osobno.", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = exportApproved,
                        onCheckedChange = { exportApprovalChoice = it },
                        enabled = profile.isNotBlank() && exportableRecords.isNotEmpty(),
                    )
                    Text("Zezwól na eksport wymienionych wartości", style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { showWppDetails = !showWppDetails }) {
                    Text(if (showWppDetails) "Ukryj diagnostykę WPP" else "Pokaż diagnostykę WPP")
                }
                if (showWppDetails) {
                    records.forEachIndexed { index, record ->
                        Text("WPP źródło ${index + 1} · UID=${record.measurementUid ?: "—"}; userIdCnt=${record.validUserIdCount ?: "—"}; users=${record.scaleUserIds.ifBlank { "—" }}; sourceUserId=${record.sourceUserId ?: "—"}; algo=${record.algorithm ?: "—"}", style = MaterialTheme.typography.bodySmall)
                        if (record.rawValues.isNotBlank()) Text("Typy i wartości WPP: ${record.rawValues}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAssign(records, profile.trim().takeIf(String::isNotEmpty), exportApprovalChoice); onDismiss() }) { Text("Zapisz przypisanie") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Zamknij") } },
    )
}

@Composable
private fun MetricLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Medium)
    }
}

private fun historyMetrics(records: List<MeasurementEntity>): List<Pair<String, String>> = records.flatMap { record ->
    buildList {
        record.weightKg?.let { add("Masa ciała" to "${number(it)} kg") }
        record.bodyFatPercent?.let { add("Tkanka tłuszczowa" to "${number(it)}%${if (record.bodyFatPercentDerived) " · obliczono" else ""}") }
        record.fatMassKg?.let { add("Masa tłuszczu" to "${number(it)} kg") }
        record.leanMassKg?.let { add("Masa beztłuszczowa" to "${number(it)} kg${if (record.leanMassDerived) " · obliczono" else ""}") }
        record.muscleMassKg?.let { add("Masa mięśniowa" to "${number(it)} kg") }
        record.boneMassKg?.let { add("Masa kostna" to "${number(it)} kg") }
        record.waterMassKg?.let { add("Masa wody" to "${number(it)} kg") }
        record.heartRateBpm?.let { add("Tętno" to "${number(it)} bpm") }
        record.basalMetabolicKcalPerDay?.let { add("BMR" to "${number(it)} kcal/dzień") }
        record.visceralFatIndex?.let { add("Tłuszcz trzewny" to number(it)) }
        record.vascularAgeYears?.let { add("Wiek naczyniowy" to "${number(it)} lat") }
        record.metabolicAgeYears?.let { add("Wiek metaboliczny" to "${number(it)} lat") }
    }
}.distinctBy { it.first }

private fun healthConnectTypeNames(record: MeasurementEntity): List<String> = buildList {
    if (record.weightKg != null) add("masa ciała")
    // Values calculated by the app are not exported to Health Connect.
    if (record.bodyFatPercent != null && !record.bodyFatPercentDerived) add("procent tkanki tłuszczowej")
    if (record.leanMassKg != null && !record.leanMassDerived) add("masa beztłuszczowa")
    if (record.boneMassKg != null) add("masa kostna")
    if (record.waterMassKg != null) add("masa wody")
    if (record.heartRateBpm != null) add("tętno")
    if (record.basalMetabolicKcalPerDay != null) add("BMR")
}

private fun historyExportStatus(group: MeasurementHistoryGroup): String = group.records
    .groupingBy { exportStatusLabel(it.exportStatus) }
    .eachCount()
    .entries
    .joinToString(" · ") { (status, count) -> if (count == 1) status else "$status ×$count" }

private fun exportStatusLabel(status: String): String = when (status) {
    "WYEKSPORTOWANO" -> "wyeksportowano"
    "OCZEKUJE" -> "oczekuje"
    "BRAK_ZGODY" -> "brak zgody"
    "NIEPRZYPISANY" -> "nieprzypisany"
    "NIEOBSŁUGIWANY" -> "nieobsługiwany"
    "POMINIĘTO_AUTOMATYCZNIE" -> "pominięto automatycznie (można wyeksportować ręcznie)"
    "BŁĄD" -> "błąd"
    else -> status
}

@Composable
internal fun WppProfileMappingCard(
    sourceUserIds: List<Long>,
    mappings: List<pl.local.withingsbridge.data.WppProfileMapping>,
    profiles: List<LocalProfile>,
    onMap: (Long, String, Boolean, Boolean) -> Unit,
    onSaveProfile: (String?, String) -> Unit,
    onProfileConsent: (String, Boolean) -> Unit,
    onProfileAutoExport: (String, Boolean) -> Unit,
    onArchiveProfile: (String) -> Unit,
    profileMeasurementCounts: Map<String, Int> = emptyMap(),
    onProfileHeight: (String, String) -> Unit = { _, _ -> },
) {
    var newProfileName by remember { mutableStateOf("") }
    var editedNames by remember(profiles) { mutableStateOf(profiles.associate { it.name to it.name }) }
    var editedHeights by remember(profiles) { mutableStateOf(profiles.associate { it.name to (it.heightCm?.toString().orEmpty()) }) }
    var targetProfile by remember(profiles) { mutableStateOf(profiles.firstOrNull()?.name.orEmpty()) }
    var applyToExisting by remember { mutableStateOf(false) }
    var pendingMove by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var pendingArchive by remember { mutableStateOf<String?>(null) }
    BridgeCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Profile WPP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("WPP przekazuje numeryczne ID, nie nazwę z wyświetlacza. Mapowania są lokalne dla tego telefonu. ID musi być jednoznaczne; goście pozostają nieprzypisani.", style = MaterialTheme.typography.bodySmall)
            Text("Profile lokalne", fontWeight = FontWeight.Medium)
            profiles.forEach { profile ->
                ProfileCard {
                    if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(profile.name, style = MaterialTheme.typography.titleLarge)
                            StatusBadge("Aktywny", positive = true)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(profile.name, style = MaterialTheme.typography.titleLarge)
                        StatusBadge("Aktywny", positive = true)
                        }
                    }
                    Text(
                        "${profileMeasurementCounts[profile.name] ?: 0} zapisanych pomiarów · " +
                            (mappings.filter { it.localProfile.equals(profile.name, true) }.joinToString { "ID ${it.sourceUserId}" }.ifBlank { "brak mapowania WPP" }),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = editedNames[profile.name] ?: profile.name,
                        onValueChange = { editedNames = editedNames + (profile.name to it) },
                        label = { Text("Nazwa profilu") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if ((editedNames[profile.name] ?: profile.name).trim() != profile.name) {
                        PrimaryButton(
                            "Zapisz nazwę profilu",
                            onClick = { onSaveProfile(profile.name, editedNames[profile.name].orEmpty()) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = editedNames[profile.name].orEmpty().isNotBlank(),
                        )
                    }
                    OutlinedTextField(
                        value = editedHeights[profile.name].orEmpty(),
                        onValueChange = { editedHeights = editedHeights + (profile.name to it.filter(Char::isDigit).take(3)) },
                        label = { Text("Wzrost do obliczenia BMI (cm, opcjonalnie)") },
                        supportingText = { Text("Pozostaw puste, jeśli nie chcesz pokazywać BMI. Zakres 100–250 cm.") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (editedHeights[profile.name].orEmpty() != profile.heightCm?.toString().orEmpty()) {
                        OutlinedButton(
                            onClick = { onProfileHeight(profile.name, editedHeights[profile.name].orEmpty()) },
                            enabled = editedHeights[profile.name].isNullOrBlank() || pl.local.withingsbridge.data.ProfileHeight.parse(editedHeights[profile.name].orEmpty()) != null,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Zapisz wzrost") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(profile.exportConsent, { onProfileConsent(profile.name, it) })
                        Text("Zgoda eksportowa dla ${profile.name}", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = profile.autoExportEnabled,
                            onCheckedChange = { onProfileAutoExport(profile.name, it) },
                            enabled = profile.exportConsent,
                        )
                        Text("Automatyczny eksport profilu", style = MaterialTheme.typography.bodySmall)
                    }
                    if (!profile.exportConsent && profile.autoExportEnabled) {
                        Text("Autoeksport jest wstrzymany do czasu udzielenia zgody profilu.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { pendingArchive = profile.name }, modifier = Modifier.align(Alignment.End)) {
                        Text("Usuń profil z aktywnych")
                    }
                    androidx.compose.material3.HorizontalDivider()
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newProfileName,
                    onValueChange = { newProfileName = it },
                    label = { Text("Nowy profil, np. User 1 lub własna nazwa") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PrimaryButton("Dodaj profil", onClick = { onSaveProfile(null, newProfileName); newProfileName = "" }, enabled = newProfileName.isNotBlank(), modifier = Modifier.fillMaxWidth())
            }
            Text("Wybierz profil docelowy dla ID WPP:", fontWeight = FontWeight.Medium)
            if (profiles.isEmpty()) Text("Dodaj lokalny profil, aby móc przypisywać ID WPP.")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                profiles.forEach { profile ->
                    FilterChip(
                        selected = targetProfile == profile.name,
                        onClick = { targetProfile = profile.name },
                        label = { Text(profile.name) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = applyToExisting, onCheckedChange = { applyToExisting = it })
                Text("Zastosuj też do dotychczasowych nieprzypisanych pomiarów", style = MaterialTheme.typography.bodySmall)
            }
            if (sourceUserIds.isEmpty()) {
                Text("Nie znaleziono rekordu z dokładnie jednym ważnym ID WPP. Ponowna synchronizacja pomoże tylko wtedy, gdy waga nadal przechowuje pomiar; w przeciwnym razie potrzebne będzie nowe ważenie.")
            } else {
                sourceUserIds.forEach { sourceId ->
                    val mappedTo = mappings.firstOrNull { it.sourceUserId == sourceId }?.localProfile
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("ID WPP $sourceId — ${mappedTo?.let { "mapowane na $it" } ?: "bez mapowania"}")
                        Button(
                            onClick = {
                                if (mappedTo != null && !mappedTo.equals(targetProfile, ignoreCase = true)) pendingMove = sourceId to targetProfile
                                else onMap(sourceId, targetProfile, applyToExisting, false)
                            },
                            enabled = targetProfile.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (mappedTo == targetProfile) "Zapisz / zastosuj mapowanie" else if (mappedTo == null) "Mapuj ID na $targetProfile" else "Przenieś ID do $targetProfile") }
                    }
                }
            }
        }
    }
    pendingMove?.let { (id, newProfile) ->
        val oldProfile = mappings.firstOrNull { it.sourceUserId == id }?.localProfile.orEmpty()
        AlertDialog(
            onDismissRequest = { pendingMove = null },
            title = { Text("Przenieść mapowanie ID WPP?") },
            text = { Text("ID $id jest obecnie przypisane do $oldProfile. Przeniesienie przypisze kolejne pomiary do $newProfile. Zapisane wcześniej pomiary i ich zgody pozostaną bez zmian.") },
            confirmButton = {
                TextButton(onClick = { onMap(id, newProfile, applyToExisting, true); pendingMove = null }) { Text("Przenieś ID") }
            },
            dismissButton = { TextButton(onClick = { pendingMove = null }) { Text("Anuluj") } },
        )
    }
    pendingArchive?.let { name ->
        AlertDialog(
            onDismissRequest = { pendingArchive = null },
            title = { Text("Wycofać profil $name?") },
            text = { Text("Profil zniknie z aktywnych wyborów, a jego ID WPP zostaną odłączone. Zapisane pomiary, przypisania historyczne, zgody i statusy eksportu pozostaną w bazie.") },
            confirmButton = { TextButton(onClick = { onArchiveProfile(name); pendingArchive = null }) { Text("Wycofaj profil") } },
            dismissButton = { TextButton(onClick = { pendingArchive = null }) { Text("Anuluj") } },
        )
    }
}

@Composable
private fun SettingsPage(
    klStatus: KlStoreStatus,
    keyMessage: String?,
    keyInput: String,
    healthStatus: String,
    status: String,
    bleScanDiagnostics: pl.local.withingsbridge.ble.BleScanSnapshot,
    autoBle: AutoBleSnapshot,
    autoExportSettings: AutomaticExportSettings,
    healthReadback: Map<String, String>,
    batteryOptimizationIgnored: Boolean,
    pendingCount: Int,
    exportedCount: Int,
    exportErrorCount: Int,
    onKeyInput: (String) -> Unit,
    onSaveKey: () -> Unit,
    onRemoveKey: () -> Unit,
    onManualSync: () -> Unit,
    measurementCount: Int,
    onExportLocalData: () -> Unit,
    onDeleteLocalHistory: () -> Unit,
    onHealthPermission: () -> Unit,
    onHealthReadPermission: () -> Unit,
    onExport: () -> Unit,
    onRetry: () -> Unit,
    onAutoBleEnabled: (Boolean) -> Unit,
    onAutoExportEnabled: (Boolean) -> Unit,
    onExportPolicy: (RepeatedWeighInPolicy, Int) -> Unit,
    onVerifyHealthReadback: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onCopyDiagnostics: () -> Unit,
) {
    val hasKl = klStatus.usable
    var confirmDeleteHistory by rememberSaveable { mutableStateOf(false) }
    var editingKl by rememberSaveable { mutableStateOf(!hasKl) }
    LaunchedEffect(hasKl) { editingKl = !hasKl }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Urządzenie", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${pl.local.withingsbridge.devices.Wbs13ScaleAdapter.descriptor.displayName} · ${pl.local.withingsbridge.devices.Wbs13ScaleAdapter.descriptor.model}")
                Text("Obsługa zweryfikowana: BLE GATT i WPP. Pozostałe modele nie są obecnie deklarowane jako obsługiwane.", style = MaterialTheme.typography.bodySmall)
                Text("Status: $status", style = MaterialTheme.typography.bodySmall)
                Button(onClick = onManualSync, modifier = Modifier.fillMaxWidth()) { Text("Wykryj i synchronizuj") }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Klucz wagi (KL)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (hasKl && !editingKl) {
                    StatusBadge("KL zapisany i zweryfikowany", positive = true)
                    Text("Sekret pozostaje zaszyfrowany. Formularz jest ukryty, dopóki nie wybierzesz zmiany klucza.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SecondaryButton("Zmień klucz KL", onClick = { editingKl = true; onKeyInput("") }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = onRemoveKey, modifier = Modifier.fillMaxWidth()) { Text("Usuń klucz") }
                } else {
                    Text(klStatus.userMessage())
                    SecureKlTextField(
                        value = keyInput,
                        onValueChange = onKeyInput,
                        label = "Dokładnie 32 znaki ASCII",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PrimaryButton("Zapisz klucz", onSaveKey, Modifier.fillMaxWidth(), enabled = KlInput.isValid(keyInput))
                    if (hasKl) OutlinedButton(onClick = onRemoveKey, modifier = Modifier.fillMaxWidth()) { Text("Usuń zapisany klucz") }
                }
                keyMessage?.takeIf { !hasKl || editingKl }?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }
                Text("Klucz jest szyfrowany kluczem AES z Android Keystore. Nie pojawia się w dzienniku ani bazie pomiarów.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Automatyczna synchronizacja w tle", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Włącz nasłuchiwanie BLE", modifier = Modifier.weight(1f))
                    Switch(checked = autoBle.enabled, onCheckedChange = onAutoBleEnabled)
                }
                Text(
                    when {
                        !autoBle.enabled -> "Nasłuchiwanie wyłączone."
                        autoBle.registered -> "Android zaakceptował rejestrację skanu BLE; oczekuję na reklamę WBS13."
                        autoBle.reconciliationPending -> "Sprawdzam systemową rejestrację BLE po uruchomieniu aplikacji…"
                        else -> "Nasłuchiwanie nieaktywne: ${autoBle.message}"
                    },
                    color = if (autoBle.enabled && !autoBle.registered && !autoBle.reconciliationPending) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                )
                if (autoBle.reconciliationPending) Text("Sprawdzam rzeczywistą rejestrację BLE po uruchomieniu aplikacji…", color = MaterialTheme.colorScheme.secondary)
                if (!klStatus.usable) Text("Po wykryciu wagi synchronizacja wymaga zapisanego KL.", color = MaterialTheme.colorScheme.error)
                Text("Ostatnia udana synchronizacja: ${autoBle.lastSyncMillis?.let(::formatDate) ?: "brak"}")
                autoBle.lastError?.takeIf(String::isNotBlank)?.let { Text("Ostatni błąd synchronizacji: $it", color = MaterialTheme.colorScheme.error) }
                Text("Tło: odbiorniki=${autoBle.backgroundReceiverCount}; wyniki=${autoBle.backgroundScanResultCount}; rozpoznane WBS13=${autoBle.backgroundWbs13MatchCount}")
                autoBle.lastBackgroundEvent?.let { Text("Ostatnie zdarzenie BLE: $it", style = MaterialTheme.typography.bodySmall) }
                Text("Czas od rejestracji zaakceptowanej przez system: ${autoBle.activeDurationMillis / 60_000} min ${autoBle.activeDurationMillis / 1_000 % 60} s.", style = MaterialTheme.typography.bodySmall)
                Text("Skan systemowy używa maskowanego prefiksu UUID WPP, bez wiązania z identyfikatorem konkretnej wagi. BALANCED z krótkim raportowaniem jest przez Androida ograniczany w tle do trybu energooszczędnego. Po wykryciu API 31+ przekazuje odczyt do jednorazowej pracy WorkManager.", style = MaterialTheme.typography.bodySmall)
                Text("Android może opóźniać lub zatrzymać pracę. Wymuszone zatrzymanie aplikacji, wyłączony Bluetooth lub ograniczenia systemu uniemożliwiają synchronizację.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Optymalizacja baterii i praca w tle", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(if (batteryOptimizationIgnored) "Optymalizacja baterii: wyłączona dla Withings Bridge." else "Optymalizacja baterii: aktywna lub niedostępna; może opóźniać wykrycie i synchronizację.")
                OutlinedButton(onClick = onOpenBatterySettings, modifier = Modifier.fillMaxWidth()) { Text("Otwórz ustawienia optymalizacji baterii") }
                Text("Jeśli producent telefonu ogranicza aplikacje w tle, ustaw dla Withings Bridge brak ograniczeń baterii. Nazwy menu zależą od wersji Androida i producenta.", style = MaterialTheme.typography.bodySmall)
                Text("Zwolnienie z optymalizacji poprawia szanse działania w tle, ale nie gwarantuje synchronizacji po wymuszonym zatrzymaniu, wyłączeniu Bluetooth ani przy wszystkich ograniczeniach systemu.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Automatyczny eksport do Health Connect", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Włącz automatyczny eksport", modifier = Modifier.weight(1f))
                    Switch(checked = autoExportSettings.enabled, onCheckedChange = onAutoExportEnabled)
                }
                Text("Domyślnie wyłączony. Wymaga zgody eksportowej profilu, osobnej zgody przypisania rekordu, jednoznacznego mapowania WPP i uprawnień Health Connect.", style = MaterialTheme.typography.bodySmall)
                Text("Polityka eksportu kolejnych ważeń", fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = autoExportSettings.policy == RepeatedWeighInPolicy.EVERY_WEIGH_IN,
                        onClick = { onExportPolicy(RepeatedWeighInPolicy.EVERY_WEIGH_IN, autoExportSettings.windowMinutes) },
                        label = { Text("Każde ważenie") },
                    )
                    FilterChip(
                        selected = autoExportSettings.policy == RepeatedWeighInPolicy.LATEST_IN_WINDOW,
                        onClick = { onExportPolicy(RepeatedWeighInPolicy.LATEST_IN_WINDOW, autoExportSettings.windowMinutes) },
                        label = { Text("Najnowsze w oknie") },
                    )
                }
                if (autoExportSettings.policy == RepeatedWeighInPolicy.LATEST_IN_WINDOW) {
                    Text("Czas oczekiwania jest przybliżony; WorkManager może wykonać pracę później.", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15).forEach { minutes ->
                            FilterChip(
                                selected = autoExportSettings.windowMinutes == minutes,
                                onClick = { onExportPolicy(RepeatedWeighInPolicy.LATEST_IN_WINDOW, minutes) },
                                label = { Text("$minutes min") },
                            )
                        }
                    }
                }
                Text("Starsze rekordy pozostają w Room i historii ze statusem „pominięto automatycznie”; przycisk ręcznego eksportu może je ponownie wysłać.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Health Connect", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(healthStatus)
                Text("Oczekujące: $pendingCount · wyeksportowane: $exportedCount · błędy: $exportErrorCount")
                Text("Eksport: masa ciała, procent tkanki tłuszczowej, masa beztłuszczowa, masa kostna, masa wody, BMR i tętno. Pozostałe wartości zostają lokalnie.", style = MaterialTheme.typography.bodySmall)
                Button(onClick = onHealthPermission, modifier = Modifier.fillMaxWidth()) { Text("Nadaj / ponów uprawnienia") }
                OutlinedButton(onClick = onHealthReadPermission, modifier = Modifier.fillMaxWidth()) { Text("Zezwól na diagnostyczny odczyt zwrotny") }
                OutlinedButton(onClick = onVerifyHealthReadback, modifier = Modifier.fillMaxWidth()) { Text("Sprawdź ostatni zapis per typ") }
                healthReadback.forEach { (type, result) -> Text("$type: $result", style = MaterialTheme.typography.bodySmall) }
                OutlinedButton(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text("Eksportuj oczekujące pomiary") }
                OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Ponów eksport błędnych pomiarów") }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Diagnostyka BLE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Wersja aplikacji: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                Text(if (bleScanDiagnostics.scanning) "Skanowanie: aktywne" else "Skanowanie: nieaktywne")
                Text("Wykryte urządzenia: ${bleScanDiagnostics.allDetectedDevices} (unikalne adresy)")
                Text("Rozpoznane WPP/Withings: ${bleScanDiagnostics.recognizedWithingsDevices}; WBS13: ${bleScanDiagnostics.recognizedWbs13Devices}")
                Text(
                    "Callbacki BLE: ${bleScanDiagnostics.callbackCount}; onScanResult=${bleScanDiagnostics.singleResultCallbackCount}; " +
                        "onBatchScanResults=${bleScanDiagnostics.batchCallbackCount} (wyników=${bleScanDiagnostics.batchResultCount}); " +
                        "onScanFailed=${bleScanDiagnostics.scanFailedCallbackCount}; rekordów wyników=${bleScanDiagnostics.scanResultCount}",
                )
                Text("Start: ${bleScanDiagnostics.scanStartedAtMillis?.let(::formatDate) ?: "—"}")
                Text("Koniec: ${bleScanDiagnostics.scanEndedAtMillis?.let(::formatDate) ?: if (bleScanDiagnostics.scanning) "w toku" else "—"}")
                Text(
                    "Czas skanowania: ${bleScanDiagnostics.scanDurationMillis?.let { "%.1f s".format(Locale.ROOT, it / 1000.0) } ?: if (bleScanDiagnostics.scanning) "w toku" else "—"}",
                )
                Text("Ostatni wynik: ${bleScanDiagnostics.lastScanResult}")
                Text("Błąd Android BLE: ${bleScanDiagnostics.androidError ?: "brak"}")
                Text("Filtr: ${bleScanDiagnostics.scanFilterMode}; skan zapasowy: ${if (bleScanDiagnostics.fallbackUsed) "uruchomiony" else "nieuruchomiony"}; zapamiętana WBS13: ${if (bleScanDiagnostics.knownWbs13Configured) "tak" else "nie"}")
                if (bleScanDiagnostics.environment.isNotBlank()) {
                    Text("Bluetooth i uprawnienia: ${bleScanDiagnostics.environment}", style = MaterialTheme.typography.bodySmall)
                }
                if (bleScanDiagnostics.devices.isNotEmpty()) {
                    Text("Ostatnie urządzenia WPP/Withings (szczegóły obcych urządzeń pominięto):", fontWeight = FontWeight.Medium)
                    bleScanDiagnostics.devices.takeLast(12).asReversed().forEach { device ->
                        Text(
                            buildString {
                                append(device.name ?: "(brak nazwy)")
                                append(" • ").append(DiagnosticsRedactor.redactAddress(device.address))
                                append(" • ").append(device.addressType)
                                append(" • ").append(device.rssi).append(" dBm")
                                append(" • ").append(device.kind.name)
                                append(" • ").append(device.detectedAt)
                                append(" • UUID=").append(device.serviceUuids.ifEmpty { listOf("—") }.joinToString(", "))
                                append(" • manufacturer=").append(device.manufacturerIds.ifEmpty { listOf("—") }.joinToString(", "))
                                append(" • service data=").append(device.serviceDataUuids.ifEmpty { listOf("—") }.joinToString(", "))
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Text("Znana waga jest wyszukiwana najpierw po zamaskowanym UUID usługi WPP; po 12 s bez wyniku skaner przechodzi do skanowania bez filtra. Losowy adres BLE nie jest zapamiętywany ani używany do identyfikacji.", style = MaterialTheme.typography.bodySmall)
                Text("Dziennik pomija szczegóły obcych reklam; zapisuje tylko przydatne metadane WPP/Withings. Surowe payloady BLE i KL nie są logowane.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = onCopyDiagnostics, modifier = Modifier.fillMaxWidth()) { Text("Kopiuj dziennik") }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Dane na tym urządzeniu", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Lokalna historia: $measurementCount rekordów. Androidowe kopie zapasowe są wyłączone. Eksport CSV jest wykonywany wyłącznie po wybraniu pliku przez Ciebie; nie zawiera KL.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = onExportLocalData, enabled = measurementCount > 0, modifier = Modifier.fillMaxWidth()) { Text("Eksportuj historię do CSV") }
                OutlinedButton(onClick = { confirmDeleteHistory = true }, enabled = measurementCount > 0, modifier = Modifier.fillMaxWidth()) { Text("Usuń lokalną historię") }
                Text("Usunięcie historii nie usuwa profili, mapowań WPP, KL ani danych wcześniej zapisanych w Health Connect.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("O aplikacji", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Withings Bridge ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                Text("Created by Mateusz “aliense44”")
                Text("Independent open-source project for local synchronization of compatible Withings scales with Android and Health Connect.", style = MaterialTheme.typography.bodySmall)
                Text("Licencja: MIT. Projekt niezależny; nie jest oficjalnym produktem Withings ani nie jest sponsorowany lub zatwierdzony przez Withings.", style = MaterialTheme.typography.bodySmall)
                Text("Prywatność: dane pozostają lokalnie, chyba że samodzielnie eksportujesz je do CSV lub zatwierdzisz eksport w Health Connect.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(8.dp))
    }
    if (confirmDeleteHistory) {
        AlertDialog(
            onDismissRequest = { confirmDeleteHistory = false },
            title = { Text("Usunąć lokalną historię?") },
            text = { Text("Zostanie usuniętych $measurementCount pomiarów z tego telefonu. Profile, mapowania, KL oraz kopie w Health Connect pozostaną. Tej operacji nie można cofnąć.") },
            confirmButton = {
                TextButton(onClick = { confirmDeleteHistory = false; onDeleteLocalHistory() }) { Text("Usuń historię") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteHistory = false }) { Text("Anuluj") } },
        )
    }
}

private fun formatDate(epochMillis: Long): String = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.getDefault())
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(epochMillis))

private fun profileLabel(record: MeasurementEntity): String = when {
    !record.manualProfile.isNullOrBlank() && record.profileAssignmentSource == "WPP_MAP" -> "Profil: ${record.manualProfile} (mapowanie WPP)"
    !record.manualProfile.isNullOrBlank() -> "Profil: ${record.manualProfile} (ręcznie)"
    record.guest -> "WPP attribution=1 — profil niepotwierdzony"
    record.sourceUserId != null -> "WPP ID ${record.sourceUserId} — nieprzypisany"
    record.validUserIdCount != null && record.validUserIdCount > 1 -> "Niejednoznaczne ID WPP — nieprzypisany"
    else -> "Nieprzypisany — brak jednoznacznego ID WPP"
}

private fun number(value: Double): String = String.format(Locale.getDefault(), "%.1f", value)
