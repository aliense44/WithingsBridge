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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import pl.local.withingsbridge.ls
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import pl.local.withingsbridge.ble.AutoBleController
import pl.local.withingsbridge.ble.AutoBleSnapshot
import pl.local.withingsbridge.BuildConfig
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementExportFormat
import pl.local.withingsbridge.data.MeasurementHistoryGroup
import pl.local.withingsbridge.data.MeasurementHistoryGrouper
import pl.local.withingsbridge.health.AutomaticExportSettings
import pl.local.withingsbridge.health.RepeatedWeighInPolicy
import pl.local.withingsbridge.health.ActivityWindowSummary
import pl.local.withingsbridge.health.ActivityPermissionState
import pl.local.withingsbridge.health.ActivityRecordType
import pl.local.withingsbridge.health.ActivitySource
import pl.local.withingsbridge.health.ActivitySourceKind
import pl.local.withingsbridge.health.ActivitySourceMapping
import pl.local.withingsbridge.health.HealthActivityPolicy
import pl.local.withingsbridge.health.staleActivityMappings
import pl.local.withingsbridge.security.KlInput
import pl.local.withingsbridge.security.KlStoreStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class Tab(val labelRes: Int, val icon: BridgeIconKind) {
    TODAY(R.string.nav_today, BridgeIconKind.HOME),
    BODY(R.string.nav_body, BridgeIconKind.BODY),
    HISTORY(R.string.nav_history, BridgeIconKind.HISTORY),
    TRENDS(R.string.nav_trends, BridgeIconKind.ANALYSIS),
    DEVICE(R.string.nav_device, BridgeIconKind.SCALE),
}

/** Secondary screens reached from Today or Device; Back returns to the tab that opened them. */
private enum class SubPage(val labelRes: Int) {
    PROFILES(R.string.sub_profiles),
    SETTINGS(R.string.sub_settings),
}

private data class PendingPortableBackupImport(
    val password: String,
    val mode: ConfigurationImportMode,
    val restoreConfiguration: Boolean,
    val restoreMeasurements: Boolean,
    val restoreKl: Boolean,
)

@Composable
fun BridgeApp(viewModel: BridgeViewModel = viewModel()) {
    val context = LocalContext.current
    val status by viewModel.status.collectAsStateWithLifecycle()
    val configurationImportVersion by viewModel.configurationImportVersion.collectAsStateWithLifecycle()
    val manualLastSyncAt by viewModel.lastSyncAtMillis.collectAsStateWithLifecycle()
    val healthStatus by viewModel.healthStatus.collectAsStateWithLifecycle()
    val healthPermissionsConfigured by viewModel.healthPermissionsConfigured.collectAsStateWithLifecycle()
    val measurements by viewModel.measurements.collectAsStateWithLifecycle()
    val count by viewModel.measurementCount.collectAsStateWithLifecycle()
    val pending by viewModel.pendingCount.collectAsStateWithLifecycle()
    val exported by viewModel.exportedCount.collectAsStateWithLifecycle()
    val exportErrors by viewModel.exportErrorCount.collectAsStateWithLifecycle()
    val knownSourceUserIds by viewModel.knownSourceUserIds.collectAsStateWithLifecycle()
    val profileMappings by viewModel.profileMappings.collectAsStateWithLifecycle()
    val profiles by viewModel.activeProfiles.collectAsStateWithLifecycle()
    val heightHistory by viewModel.heightHistory.collectAsStateWithLifecycle()
    val allProfiles by viewModel.profiles.collectAsStateWithLifecycle()
    val profilePreferences = remember(context) { ProfilePreferences(context) }
    var defaultProfileMode by remember { mutableStateOf(profilePreferences.defaultMode()) }
    var pinnedProfile by remember { mutableStateOf(profilePreferences.pinnedProfile()) }
    var lastUsedProfile by remember { mutableStateOf(profilePreferences.lastUsedProfile()) }
    val orderedProfiles = remember(profiles, pinnedProfile) { ProfilePreferenceLogic.order(profiles, pinnedProfile) }
    val keyMessage by viewModel.keyMessage.collectAsStateWithLifecycle()
    val klStatus by viewModel.klStatus.collectAsStateWithLifecycle()
    val bleScanDiagnostics by viewModel.bleScanDiagnostics.collectAsStateWithLifecycle()
    val wppCaptureEnabled by viewModel.wppCaptureEnabled.collectAsStateWithLifecycle()
    val wppCaptureAvailable by viewModel.wppCaptureAvailable.collectAsStateWithLifecycle()
    val autoBle by viewModel.autoBle.collectAsStateWithLifecycle()
    val autoExportSettings by viewModel.autoExportSettings.collectAsStateWithLifecycle()
    val healthReadback by viewModel.healthReadback.collectAsStateWithLifecycle()
    val activitySummary by viewModel.activitySummary.collectAsStateWithLifecycle()
    val activitySummaryProfile by viewModel.activitySummaryProfile.collectAsStateWithLifecycle()
    val activityMessage by viewModel.activityMessage.collectAsStateWithLifecycle()
    val activityLoading by viewModel.activityLoading.collectAsStateWithLifecycle()
    val activitySources by viewModel.activitySources.collectAsStateWithLifecycle()
    val activitySourcesScanned by viewModel.activitySourcesScanned.collectAsStateWithLifecycle()
    val activityScannedTypes by viewModel.activityScannedTypes.collectAsStateWithLifecycle()
    val activityMappings by viewModel.activityMappings.collectAsStateWithLifecycle()
    val activityLegacyProfile by viewModel.activityLegacyProfile.collectAsStateWithLifecycle()
    val activityLastSourceScanAtMillis by viewModel.activityLastSourceScanAtMillis.collectAsStateWithLifecycle()
    val activitySourceLoading by viewModel.activitySourceLoading.collectAsStateWithLifecycle()
    val activitySourceMessage by viewModel.activitySourceMessage.collectAsStateWithLifecycle()
    val activityPermissionState by viewModel.activityPermissionState.collectAsStateWithLifecycle()
    val todaySteps by viewModel.todaySteps.collectAsStateWithLifecycle()
    val trendSteps by viewModel.trendSteps.collectAsStateWithLifecycle()
    val hasKl = klStatus.usable
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    var tabName by rememberSaveable { mutableStateOf(Tab.TODAY.name) }
    var subPageName by rememberSaveable { mutableStateOf<String?>(null) }
    var profileKey by rememberSaveable { mutableStateOf<String?>(null) }
    val tab = Tab.valueOf(tabName)
    val subPage = subPageName?.let { SubPage.valueOf(it) }
    val selection = ProfileSelectionLogic.resolve(profileKey, orderedProfiles)
    val onSelectProfile: (ProfileSelection) -> Unit = { selected ->
        profileKey = ProfileSelectionLogic.keyOf(selected)
        if (selected is ProfileSelection.Named) {
            lastUsedProfile = selected.name
            profilePreferences.setLastUsedProfile(selected.name)
        }
    }
    LaunchedEffect(profiles, defaultProfileMode, lastUsedProfile, pinnedProfile) {
        if (profileKey == null && profiles.isNotEmpty()) {
            profileKey = ProfilePreferenceLogic.initialKey(defaultProfileMode, lastUsedProfile, pinnedProfile, profiles)
        }
    }
    LaunchedEffect(configurationImportVersion) {
        if (configurationImportVersion > 0) {
            defaultProfileMode = profilePreferences.defaultMode()
            pinnedProfile = profilePreferences.pinnedProfile()
            lastUsedProfile = profilePreferences.lastUsedProfile()
            profileKey = null
        }
    }
    val scope = rememberCoroutineScope()
    // The KL text lives only in plain remember state: never saved instance state, never the ViewModel.
    var keyInput by remember { mutableStateOf("") }
    // Installs that already work (usable KL key, language never chosen) predate the wizard: do not interrupt them.
    var setupCompleted by rememberSaveable {
        val legacyUser = klStatus.usable && !pl.local.withingsbridge.AppLanguage.storage(context).chosen
        if (legacyUser && !SetupWizardStore.isComplete(context)) SetupWizardStore.markComplete(context)
        mutableStateOf(SetupWizardStore.isComplete(context))
    }
    val currentLanguage = pl.local.withingsbridge.AppLanguage.current(context)
    val onLanguageSelected: (String) -> Unit = { tag ->
        viewModel.onLanguageChanged()
        pl.local.withingsbridge.AppLanguage.set(context, tag)
    }
    val openBatterySettings: () -> Unit = {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
            Unit
        }
        Unit
    }
    var openGroupKey by rememberSaveable { mutableStateOf<String?>(null) }
    var batteryOptimizationIgnored by remember { mutableStateOf(AutoBleController.batteryOptimizationIgnored(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val bluetoothPermissions = remember {
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) viewModel.startSync("permission_result")
        else {
            viewModel.reportStatus(context.ls(R.string.perm_nearby_to_read))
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
            viewModel.reportStatus(context.ls(R.string.perm_nearby_to_auto))
        }
    }
    val healthPermissionLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        viewModel.refreshHealthStatus()
    }
    val healthReadPermissionLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        viewModel.refreshHealthStatus()
    }
    val activityPermissionLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        viewModel.refreshHealthStatus()
        viewModel.refreshActivityPermissionState()
    }
    var requestedMeasurementExportProfile by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPortableExport by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var pendingPortableImport by remember { mutableStateOf<PendingPortableBackupImport?>(null) }
    // This short-lived value exists only while the user is moving from the password dialog to the SAF picker.
    var pendingWppCapturePassword by remember { mutableStateOf<String?>(null) }
    var legacyConfigurationImportMode by remember { mutableStateOf<ConfigurationImportMode?>(null) }
    val measurementsCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MeasurementExportFormat.CSV.mimeType)) { uri ->
        if (uri != null) viewModel.exportMeasurementData(uri, MeasurementExportFormat.CSV, requestedMeasurementExportProfile)
    }
    val measurementsJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MeasurementExportFormat.JSON.mimeType)) { uri ->
        if (uri != null) viewModel.exportMeasurementData(uri, MeasurementExportFormat.JSON, requestedMeasurementExportProfile)
    }
    val measurementImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importMeasurementData(uri)
    }
    val legacyConfigurationImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val mode = legacyConfigurationImportMode
        legacyConfigurationImportMode = null
        if (uri != null && mode != null) viewModel.importConfiguration(uri, mode)
    }
    val portableBackupExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val pending = pendingPortableExport
        pendingPortableExport = null
        if (uri != null && pending != null) {
            viewModel.exportPortableBackup(uri, pending.first.toCharArray(), pending.second)
        }
    }
    val portableBackupImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val pending = pendingPortableImport
        pendingPortableImport = null
        if (uri != null && pending != null) {
            viewModel.importPortableBackup(
                uri = uri,
                password = pending.password.toCharArray(),
                mode = pending.mode,
                restoreConfiguration = pending.restoreConfiguration,
                restoreMeasurements = pending.restoreMeasurements,
                restoreKl = pending.restoreKl,
            )
        }
    }

    val wppCaptureExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val password = pendingWppCapturePassword
        pendingWppCapturePassword = null
        if (uri != null && password != null) {
            scope.launch {
                val result = viewModel.exportWppCapture(uri, password.toCharArray())
                val messageRes = when (result) {
                    pl.local.withingsbridge.data.WppCaptureExportResult.EXPORTED -> R.string.set_wpp_capture_exported
                    pl.local.withingsbridge.data.WppCaptureExportResult.NO_CAPTURE -> R.string.set_wpp_capture_no_capture
                    pl.local.withingsbridge.data.WppCaptureExportResult.PASSWORD_TOO_SHORT -> R.string.set_wpp_capture_password_too_short
                    pl.local.withingsbridge.data.WppCaptureExportResult.KEY_MISSING -> R.string.set_wpp_capture_key_missing
                    pl.local.withingsbridge.data.WppCaptureExportResult.KEY_UNAVAILABLE -> R.string.set_wpp_capture_key_unavailable
                    pl.local.withingsbridge.data.WppCaptureExportResult.ARCHIVE_CORRUPT -> R.string.set_wpp_capture_archive_corrupt
                    pl.local.withingsbridge.data.WppCaptureExportResult.EXPORT_FAILED -> R.string.set_wpp_capture_export_failed
                }
                viewModel.reportStatus(context.ls(messageRes))
            }
        }
    }

    val requestSync = {
        if (!hasKl) {
            viewModel.reportStatus(klStatus.userMessage(context))
        } else {
            val missing = bluetoothPermissions.filter {
                androidx.core.content.ContextCompat.checkSelfPermission(context, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) viewModel.startSync("sync_action") else bluetoothPermissionLauncher.launch(missing.toTypedArray())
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

    val finishSetup: (SetupSummary) -> Unit = { summary ->
        SetupWizardStore.markComplete(context)
        SetupWizardStore.markVerified(context, summary.setupVerified)
        setupCompleted = true
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshHealthStatus()
                viewModel.refreshAutoBleStatus()
                viewModel.refreshWppCaptureAvailability()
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
                status = status,
                syncState = syncState,
                lastSyncAtMillis = listOfNotNull(manualLastSyncAt, autoBle.lastSyncMillis).maxOrNull(),
                healthStatus = healthStatus,
                healthPermissionsConfigured = healthPermissionsConfigured,
                autoBle = autoBle,
                batteryIgnored = batteryOptimizationIgnored,
                currentLanguage = currentLanguage,
                onLanguageSelected = onLanguageSelected,
                onImportBackup = { password, restoreKl ->
                    pendingPortableImport = PendingPortableBackupImport(
                        password = password,
                        mode = ConfigurationImportMode.RESTORE,
                        restoreConfiguration = true,
                        restoreMeasurements = true,
                        restoreKl = restoreKl,
                    )
                    portableBackupImportLauncher.launch(arrayOf("*/*"))
                },
                onOpenBatterySettings = openBatterySettings,
                onRecheckBattery = { batteryOptimizationIgnored = AutoBleController.batteryOptimizationIgnored(context) },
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
                onProfileDemographics = viewModel::setProfileDemographics,
                onProfileConsent = viewModel::setProfileExportConsent,
                onProfileAutoExport = viewModel::setProfileAutoExport,
                onArchiveProfile = viewModel::archiveProfile,
                onHealthPermission = { healthPermissionLauncher.launch(viewModel.healthPermissions) },
                onAutoBleEnabled = setAutoBleEnabled,
                onFinish = finishSetup,
            )
        } else {
            BackHandler(enabled = subPage != null || tab != Tab.TODAY || openGroupKey != null) {
                when {
                    subPage != null -> subPageName = null
                    tab == Tab.HISTORY && openGroupKey != null -> openGroupKey = null
                    else -> tabName = Tab.TODAY.name
                }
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
                                onClick = { subPageName = null; if (destination != Tab.HISTORY) openGroupKey = null; tabName = destination.name },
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
                        SubPage.PROFILES -> ProfilesPage(
                            sourceUserIds = knownSourceUserIds,
                            mappings = profileMappings,
                            profiles = profiles,
                            measurements = measurements,
                            onMap = viewModel::mapWppUser,
                            onSaveProfile = viewModel::saveProfile,
                            onProfileHeight = viewModel::setProfileHeight,
                            onProfileDemographics = viewModel::setProfileDemographics,
                            onProfileConsent = viewModel::setProfileExportConsent,
                            onProfileAutoExport = viewModel::setProfileAutoExport,
                            onArchiveProfile = viewModel::archiveProfile,
                            defaultProfileMode = defaultProfileMode ?: ProfilePreferenceLogic.LAST_USED,
                            pinnedProfile = pinnedProfile,
                            onDefaultProfileMode = { mode ->
                                defaultProfileMode = mode
                                profilePreferences.setDefaultMode(mode)
                            },
                            onPinnedProfile = { name ->
                                pinnedProfile = name
                                profilePreferences.setPinnedProfile(name)
                            },
                        )
                        SubPage.SETTINGS -> SettingsPage(
                            klStatus = klStatus,
                            keyMessage = keyMessage,
                            keyInput = keyInput,
                            healthStatus = healthStatus,
                            status = status,
                            bleScanDiagnostics = bleScanDiagnostics,
                            wppCaptureEnabled = wppCaptureEnabled,
                            wppCaptureAvailable = wppCaptureAvailable,
                            onWppCaptureEnabled = viewModel::setWppCaptureEnabled,
                            onExportWppCapture = { password ->
                                pendingWppCapturePassword = password
                                wppCaptureExportLauncher.launch("withings-bridge-wpp-capture.wppx")
                            },
                            onCreatePortableBackup = { password, includeKl ->
                                pendingPortableExport = password to includeKl
                                portableBackupExportLauncher.launch("withings-bridge-backup.wbbak")
                            },
                            onImportPortableBackup = { password, mode, restoreConfiguration, restoreMeasurements, restoreKl ->
                                pendingPortableImport = PendingPortableBackupImport(
                                    password, mode, restoreConfiguration, restoreMeasurements, restoreKl,
                                )
                                portableBackupImportLauncher.launch(arrayOf("*/*"))
                            },
                            onImportMeasurements = {
                                measurementImportLauncher.launch(arrayOf("text/csv", "application/json", "text/comma-separated-values"))
                            },
                            onImportLegacyConfiguration = { mode ->
                                legacyConfigurationImportMode = mode
                                legacyConfigurationImportLauncher.launch(arrayOf("application/json", "text/plain"))
                            },
                            autoBle = autoBle,
                            autoExportSettings = autoExportSettings,
                            healthReadback = healthReadback,
                            activitySummary = activitySummary,
                            activitySummaryProfile = activitySummaryProfile,
                            activityMessage = activityMessage,
                            activityLoading = activityLoading,
                            activitySources = activitySources,
                            activitySourcesScanned = activitySourcesScanned,
                            activityScannedTypes = activityScannedTypes,
                            activityMappings = activityMappings,
                            activityLegacyProfile = activityLegacyProfile,
                            activityLastSourceScanAtMillis = activityLastSourceScanAtMillis,
                            activitySourceLoading = activitySourceLoading,
                            activitySourceMessage = activitySourceMessage,
                            activityPermissionState = activityPermissionState,
                            activityProfiles = profiles,
                            exportProfiles = allProfiles,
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
                            onReadKl = viewModel::readKlForDisplay,
                            onCopyKl = {
                                scope.launch {
                                    val value = viewModel.readKlForDisplay()
                                    if (value != null) {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText(context.ls(R.string.kl_clip_label), value))
                                        viewModel.reportStatus(context.ls(R.string.set_kl_copied))
                                    }
                                }
                            },
                            onManualSync = requestSync,
                            measurementCount = count,
                            onExportLocalData = { format, profileName ->
                                requestedMeasurementExportProfile = profileName
                                when (format) {
                                    MeasurementExportFormat.CSV -> measurementsCsvLauncher.launch("withings-bridge-pomiary.csv")
                                    MeasurementExportFormat.JSON -> measurementsJsonLauncher.launch("withings-bridge-pomiary.json")
                                }
                            },
                            onDeleteLocalHistory = viewModel::deleteLocalHistory,
                            onHealthPermission = { healthPermissionLauncher.launch(viewModel.healthPermissions) },
                            onHealthReadPermission = { healthReadPermissionLauncher.launch(viewModel.healthReadPermissions) },
                            onActivityPermission = { activityPermissionLauncher.launch(viewModel.activityPermissions) },
                            onActivityHistoryPermission = { activityPermissionLauncher.launch(viewModel.activityHistoryPermissions) },
                            onActivityRefreshSources = viewModel::refreshActivitySources,
                            onActivityLoad = viewModel::readActivitySummary,
                            onActivitySourceProfile = viewModel::setActivitySourceProfile,
                            onActivityClearMappings = viewModel::clearActivityMappings,
                            onActivityClearLegacy = viewModel::clearActivityLegacyProfile,
                            onExport = { viewModel.exportPending() },
                            onRetry = { viewModel.retryExports() },
                            onExportHistorical = viewModel::exportHistorical,
                            onAutoBleEnabled = setAutoBleEnabled,
                            onAutoExportEnabled = viewModel::setAutomaticExportEnabled,
                            onExportPolicy = viewModel::setRepeatedWeighInPolicy,
                            onVerifyHealthReadback = viewModel::verifyHealthReadback,
                            onOpenBatterySettings = openBatterySettings,
                            currentLanguage = currentLanguage,
                            onLanguageSelected = onLanguageSelected,
                            onCopyDiagnostics = {
                                // Reading the persisted log is disk I/O: do it off the main thread.
                                scope.launch {
                                    val text = viewModel.diagnosticsText()
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText(context.ls(R.string.diag_clip_label), text))
                                    viewModel.reportStatus(context.ls(R.string.set_log_copied))
                                }
                            },
                            onShowDiagnostics = viewModel::diagnosticsText,
                            onClearDiagnostics = {
                                viewModel.clearDiagnostics()
                                viewModel.reportStatus(context.ls(R.string.set_log_cleared))
                            },
                        )
                        null -> when (tab) {
                            Tab.TODAY -> TodayPage(
                                measurements = measurements,
                                profiles = orderedProfiles,
                                selection = selection,
                                onSelectProfile = onSelectProfile,
                                syncState = syncState,
                                klStatus = klStatus,
                                lastSyncAtMillis = lastSyncAt,
                                pendingExport = pending,
                                stepsState = todaySteps,
                                onRefreshSteps = {
                                    viewModel.refreshTodaySteps((selection as? ProfileSelection.Named)?.name)
                                },
                                onSync = requestSync,
                                onCancel = viewModel::cancelSync,
                                onHistory = { tabName = Tab.HISTORY.name; openGroupKey = null },
                                onTrends = { tabName = Tab.TRENDS.name },
                                onOpenBody = { tabName = Tab.BODY.name; openGroupKey = null },
                            )
                            Tab.BODY -> BodyPage(measurements, orderedProfiles, selection, onSelectProfile, heightHistory)
                            Tab.HISTORY -> {
                                val groups = remember(measurements) { MeasurementHistoryGrouper.group(measurements) }
                                val openGroup = HistoryLogic.find(groups, openGroupKey)
                                if (openGroup != null) {
                                    MeasurementDetailPage(
                                        group = openGroup,
                                        profiles = allProfiles,
                                        onBack = { openGroupKey = null },
                                        onAssign = { groupRecords, name, export -> viewModel.assignProfiles(groupRecords, name, export) },
                                        onDelete = { records ->
                                            viewModel.deleteMeasurements(records)
                                            openGroupKey = null
                                        },
                                        heightHistory = heightHistory,
                                    )
                                } else {
                                    HistoryPage(measurements, profiles) { openGroupKey = it.key }
                                }
                            }
                            Tab.TRENDS -> TrendsPage(
                                measurements = measurements,
                                profiles = orderedProfiles,
                                selection = selection,
                                onSelectProfile = onSelectProfile,
                                heightHistory = heightHistory,
                                stepsState = trendSteps,
                                onRefreshSteps = { days ->
                                    viewModel.refreshTrendSteps((selection as? ProfileSelection.Named)?.name, days)
                                },
                            )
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
    }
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
    onProfileDemographics: (String, String, String) -> Unit = { _, _, _ -> },
) {
    var newProfileName by remember { mutableStateOf("") }
    var editedNames by remember(profiles) { mutableStateOf(profiles.associate { it.name to it.name }) }
    var editedHeights by remember(profiles) { mutableStateOf(profiles.associate { it.name to (it.heightCm?.toString().orEmpty()) }) }
    var editedDatesOfBirth by remember(profiles) { mutableStateOf(profiles.associate { it.name to it.dateOfBirth.orEmpty() }) }
    var editedSexes by remember(profiles) { mutableStateOf(profiles.associate { it.name to it.biologicalSex.orEmpty() }) }
    var targetProfile by remember(profiles) { mutableStateOf(profiles.firstOrNull()?.name.orEmpty()) }
    var applyToExisting by remember { mutableStateOf(false) }
    var pendingMove by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var pendingArchive by remember { mutableStateOf<String?>(null) }
    BridgeCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.prof_wpp_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.prof_wpp_body), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.prof_local_title), fontWeight = FontWeight.Medium)
            profiles.forEach { profile ->
                ProfileCard {
                    if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(profile.name, style = MaterialTheme.typography.titleLarge)
                            StatusBadge(stringResource(R.string.prof_active), positive = true)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(profile.name, style = MaterialTheme.typography.titleLarge)
                        StatusBadge(stringResource(R.string.prof_active), positive = true)
                        }
                    }
                    Text(
                        stringResource(R.string.prof_counts, profileMeasurementCounts[profile.name] ?: 0) + " · " +
                            (mappings.filter { it.localProfile.equals(profile.name, true) }.joinToString { "ID ${it.sourceUserId}" }.ifBlank { stringResource(R.string.prof_no_mapping) }),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = editedNames[profile.name] ?: profile.name,
                        onValueChange = { editedNames = editedNames + (profile.name to it) },
                        label = { Text(stringResource(R.string.prof_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if ((editedNames[profile.name] ?: profile.name).trim() != profile.name) {
                        PrimaryButton(
                            stringResource(R.string.prof_save_name),
                            onClick = { onSaveProfile(profile.name, editedNames[profile.name].orEmpty()) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = editedNames[profile.name].orEmpty().isNotBlank(),
                        )
                    }
                    OutlinedTextField(
                        value = editedHeights[profile.name].orEmpty(),
                        onValueChange = { editedHeights = editedHeights + (profile.name to it.filter(Char::isDigit).take(3)) },
                        label = { Text(stringResource(R.string.prof_height_label)) },
                        supportingText = { Text(stringResource(R.string.prof_height_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (editedHeights[profile.name].orEmpty() != profile.heightCm?.toString().orEmpty()) {
                        OutlinedButton(
                            onClick = { onProfileHeight(profile.name, editedHeights[profile.name].orEmpty()) },
                            enabled = editedHeights[profile.name].isNullOrBlank() || pl.local.withingsbridge.data.ProfileHeight.parse(editedHeights[profile.name].orEmpty()) != null,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.prof_save_height)) }
                    }
                    if (profile.dateOfBirth.isNullOrBlank() || profile.biologicalSex.isNullOrBlank()) {
                        Text(
                            stringResource(R.string.prof_demographics_optional),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ProfileDateOfBirthField(
                        value = editedDatesOfBirth[profile.name].orEmpty(),
                        onValueChange = { editedDatesOfBirth = editedDatesOfBirth + (profile.name to it) },
                        onClear = { editedDatesOfBirth = editedDatesOfBirth + (profile.name to "") },
                    )
                    Text(stringResource(R.string.prof_sex_label), style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pl.local.withingsbridge.data.BiologicalSex.entries.forEach { sex ->
                            FilterChip(
                                selected = editedSexes[profile.name].equals(sex.storageValue, ignoreCase = true),
                                onClick = {
                                    editedSexes = editedSexes + (profile.name to if (editedSexes[profile.name].equals(sex.storageValue, true)) "" else sex.storageValue)
                                },
                                label = {
                                    Text(
                                        stringResource(
                                            if (sex == pl.local.withingsbridge.data.BiologicalSex.FEMALE) R.string.prof_sex_female else R.string.prof_sex_male,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                    val editedDob = editedDatesOfBirth[profile.name].orEmpty()
                    val dobValid = editedDob.isBlank() || pl.local.withingsbridge.data.ProfileAge.parseDateOfBirth(editedDob) != null
                    val demographicsChanged = editedDob != profile.dateOfBirth.orEmpty() ||
                        !editedSexes[profile.name].orEmpty().equals(profile.biologicalSex.orEmpty(), ignoreCase = true)
                    if (demographicsChanged) {
                        OutlinedButton(
                            onClick = {
                                onProfileDemographics(
                                    profile.name,
                                    editedDatesOfBirth[profile.name].orEmpty(),
                                    editedSexes[profile.name].orEmpty(),
                                )
                            },
                            enabled = dobValid,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.prof_save_demographics)) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(profile.exportConsent, { onProfileConsent(profile.name, it) })
                        Text(stringResource(R.string.prof_consent_for, profile.name), style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = profile.autoExportEnabled,
                            onCheckedChange = { onProfileAutoExport(profile.name, it) },
                            enabled = profile.exportConsent,
                        )
                        Text(stringResource(R.string.prof_auto_export), style = MaterialTheme.typography.bodySmall)
                    }
                    if (!profile.exportConsent && profile.autoExportEnabled) {
                        Text(stringResource(R.string.prof_auto_export_paused), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { pendingArchive = profile.name }, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(R.string.prof_archive))
                    }
                    androidx.compose.material3.HorizontalDivider()
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newProfileName,
                    onValueChange = { newProfileName = it },
                    label = { Text(stringResource(R.string.prof_new_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PrimaryButton(stringResource(R.string.prof_add), onClick = { onSaveProfile(null, newProfileName); newProfileName = "" }, enabled = newProfileName.isNotBlank(), modifier = Modifier.fillMaxWidth())
            }
            Text(stringResource(R.string.prof_pick_target), fontWeight = FontWeight.Medium)
            if (profiles.isEmpty()) Text(stringResource(R.string.prof_add_first))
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
                Text(stringResource(R.string.prof_apply_existing), style = MaterialTheme.typography.bodySmall)
            }
            if (sourceUserIds.isEmpty()) {
                Text(stringResource(R.string.prof_no_unique_id))
            } else {
                sourceUserIds.forEach { sourceId ->
                    val mappedTo = mappings.firstOrNull { it.sourceUserId == sourceId }?.localProfile
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(if (mappedTo != null) stringResource(R.string.prof_id_mapped, sourceId, mappedTo) else stringResource(R.string.prof_id_unmapped, sourceId))
                        Button(
                            onClick = {
                                if (mappedTo != null && !mappedTo.equals(targetProfile, ignoreCase = true)) pendingMove = sourceId to targetProfile
                                else onMap(sourceId, targetProfile, applyToExisting, false)
                            },
                            enabled = targetProfile.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (mappedTo == targetProfile) stringResource(R.string.prof_apply_mapping) else if (mappedTo == null) stringResource(R.string.prof_map_to, targetProfile) else stringResource(R.string.prof_move_to, targetProfile)) }
                    }
                }
            }
        }
    }
    pendingMove?.let { (id, newProfile) ->
        val oldProfile = mappings.firstOrNull { it.sourceUserId == id }?.localProfile.orEmpty()
        AlertDialog(
            onDismissRequest = { pendingMove = null },
            title = { Text(stringResource(R.string.prof_move_title)) },
            text = { Text(stringResource(R.string.prof_move_body, id, oldProfile, newProfile)) },
            confirmButton = {
                TextButton(onClick = { onMap(id, newProfile, applyToExisting, true); pendingMove = null }) { Text(stringResource(R.string.prof_move_confirm)) }
            },
            dismissButton = { TextButton(onClick = { pendingMove = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    pendingArchive?.let { name ->
        AlertDialog(
            onDismissRequest = { pendingArchive = null },
            title = { Text(stringResource(R.string.prof_archive_title, name)) },
            text = { Text(stringResource(R.string.prof_archive_body)) },
            confirmButton = { TextButton(onClick = { onArchiveProfile(name); pendingArchive = null }) { Text(stringResource(R.string.prof_archive_confirm)) } },
            dismissButton = { TextButton(onClick = { pendingArchive = null }) { Text(stringResource(R.string.cancel)) } },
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
    wppCaptureEnabled: Boolean,
    wppCaptureAvailable: Boolean,
    onWppCaptureEnabled: (Boolean) -> Unit,
    onExportWppCapture: (String) -> Unit,
    onCreatePortableBackup: (String, Boolean) -> Unit,
    onImportPortableBackup: (String, ConfigurationImportMode, Boolean, Boolean, Boolean) -> Unit,
    autoBle: AutoBleSnapshot,
    autoExportSettings: AutomaticExportSettings,
    healthReadback: Map<String, String>,
    activitySummary: ActivityWindowSummary?,
    activitySummaryProfile: String?,
    activityMessage: String?,
    activityLoading: Boolean,
    activitySources: List<ActivitySource>,
    activitySourcesScanned: Boolean,
    activityScannedTypes: Set<ActivityRecordType>,
    activityMappings: List<ActivitySourceMapping>,
    activityLegacyProfile: String?,
    activityLastSourceScanAtMillis: Long?,
    activitySourceLoading: Boolean,
    activitySourceMessage: String?,
    activityPermissionState: ActivityPermissionState,
    activityProfiles: List<LocalProfile>,
    exportProfiles: List<LocalProfile>,
    batteryOptimizationIgnored: Boolean,
    pendingCount: Int,
    exportedCount: Int,
    exportErrorCount: Int,
    onKeyInput: (String) -> Unit,
    onSaveKey: () -> Unit,
    onRemoveKey: () -> Unit,
    onReadKl: suspend () -> String?,
    onCopyKl: () -> Unit,
    onManualSync: () -> Unit,
    measurementCount: Int,
    onExportLocalData: (MeasurementExportFormat, String?) -> Unit,
    onImportMeasurements: () -> Unit,
    onImportLegacyConfiguration: (ConfigurationImportMode) -> Unit,
    onDeleteLocalHistory: () -> Unit,
    onHealthPermission: () -> Unit,
    onHealthReadPermission: () -> Unit,
    onActivityPermission: () -> Unit,
    onActivityHistoryPermission: () -> Unit,
    onActivityRefreshSources: () -> Unit,
    onActivityLoad: (Int, String?) -> Unit,
    onActivitySourceProfile: (String, ActivityRecordType, String?) -> Unit,
    onActivityClearMappings: () -> Unit,
    onActivityClearLegacy: () -> Unit,
    onExport: () -> Unit,
    onRetry: () -> Unit,
    onExportHistorical: () -> Unit,
    onAutoBleEnabled: (Boolean) -> Unit,
    onAutoExportEnabled: (Boolean) -> Unit,
    onExportPolicy: (RepeatedWeighInPolicy, Int) -> Unit,
    onVerifyHealthReadback: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    currentLanguage: String,
    onLanguageSelected: (String) -> Unit,
    onCopyDiagnostics: () -> Unit,
    onShowDiagnostics: suspend () -> String,
    onClearDiagnostics: suspend () -> Unit,
) {
    val hasKl = klStatus.usable
    val diagnosticsScope = rememberCoroutineScope()
    var confirmDeleteHistory by rememberSaveable { mutableStateOf(false) }
    var confirmDeleteHistoryFinal by rememberSaveable { mutableStateOf(false) }
    var confirmClearDiagnostics by rememberSaveable { mutableStateOf(false) }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }
    var diagnosticsText by remember { mutableStateOf<String?>(null) }
    var loadingDiagnostics by remember { mutableStateOf(false) }
    var editingKl by rememberSaveable { mutableStateOf(!hasKl) }
    var revealedKl by remember { mutableStateOf<String?>(null) }
    var showMeasurementExportDialog by rememberSaveable { mutableStateOf(false) }
    var showLegacyConfigurationImportDialog by rememberSaveable { mutableStateOf(false) }
    var exportFormatName by rememberSaveable { mutableStateOf(MeasurementExportFormat.CSV.name) }
    var exportProfileName by rememberSaveable { mutableStateOf("") }
    var exportProfileMenuExpanded by remember { mutableStateOf(false) }
    var showWppExportPasswordDialog by rememberSaveable { mutableStateOf(false) }
    var wppExportPassword by remember { mutableStateOf("") }
    var showPortableBackupExportDialog by rememberSaveable { mutableStateOf(false) }
    var portableExportPassword by remember { mutableStateOf("") }
    var portableExportIncludeKl by rememberSaveable { mutableStateOf(false) }
    var showPortableBackupImportDialog by rememberSaveable { mutableStateOf(false) }
    var portableImportPassword by remember { mutableStateOf("") }
    var portableRestoreConfiguration by rememberSaveable { mutableStateOf(true) }
    var portableRestoreMeasurements by rememberSaveable { mutableStateOf(true) }
    var portableRestoreKl by rememberSaveable { mutableStateOf(false) }
    var portableImportModeName by rememberSaveable { mutableStateOf(ConfigurationImportMode.RESTORE.name) }
    LaunchedEffect(hasKl) { editingKl = !hasKl }
    LaunchedEffect(showDiagnostics) {
        if (showDiagnostics && diagnosticsText == null && !loadingDiagnostics) {
            loadingDiagnostics = true
            try {
                diagnosticsText = onShowDiagnostics()
            } finally {
                loadingDiagnostics = false
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.set_language_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.set_language_body), style = MaterialTheme.typography.bodySmall)
                LanguageButtons(currentLanguage, onLanguageSelected)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.set_device), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${pl.local.withingsbridge.devices.Wbs13ScaleAdapter.descriptor.displayName} · ${pl.local.withingsbridge.devices.Wbs13ScaleAdapter.descriptor.model}")
                Text(stringResource(R.string.set_device_body), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.set_status_line, status), style = MaterialTheme.typography.bodySmall)
                Button(onClick = onManualSync, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_detect_sync)) }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.set_kl_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (hasKl && !editingKl) {
                    StatusBadge(stringResource(R.string.kl_saved_verified), positive = true)
                    if (revealedKl == null) {
                        SecondaryButton(stringResource(R.string.set_kl_show), onClick = {
                            diagnosticsScope.launch { revealedKl = onReadKl() }
                        }, modifier = Modifier.fillMaxWidth())
                    } else {
                        Text(revealedKl!!, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyLarge)
                        SecondaryButton(stringResource(R.string.set_kl_hide), onClick = { revealedKl = null }, modifier = Modifier.fillMaxWidth())
                    }
                    OutlinedButton(onClick = onCopyKl, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_kl_copy)) }
                    Text(stringResource(R.string.set_kl_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    SecondaryButton(stringResource(R.string.set_kl_change), onClick = { editingKl = true; onKeyInput(""); revealedKl = null }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { revealedKl = null; onRemoveKey() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_kl_remove_short)) }
                } else {
                    Text(klStatus.userMessage(LocalContext.current))
                    SecureKlTextField(
                        value = keyInput,
                        onValueChange = onKeyInput,
                        label = stringResource(R.string.kl_input_label),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PrimaryButton(stringResource(R.string.set_kl_save), onSaveKey, Modifier.fillMaxWidth(), enabled = KlInput.isValid(keyInput))
                    if (hasKl) OutlinedButton(onClick = { revealedKl = null; onRemoveKey() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_kl_remove)) }
                }
                keyMessage?.takeIf { !hasKl || editingKl }?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }
                Text(stringResource(R.string.set_kl_protected), style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.set_auto_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.set_auto_switch), modifier = Modifier.weight(1f))
                    Switch(checked = autoBle.enabled, onCheckedChange = onAutoBleEnabled)
                }
                Text(
                    when {
                        !autoBle.enabled -> stringResource(R.string.set_auto_off)
                        autoBle.registered -> stringResource(R.string.set_auto_registered)
                        autoBle.reconciliationPending -> stringResource(R.string.set_auto_checking)
                        else -> stringResource(R.string.set_auto_inactive, autoBle.message)
                    },
                    color = if (autoBle.enabled && !autoBle.registered && !autoBle.reconciliationPending) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                )
                if (autoBle.reconciliationPending) Text(stringResource(R.string.set_auto_checking_real), color = MaterialTheme.colorScheme.secondary)
                if (!klStatus.usable) Text(stringResource(R.string.set_auto_needs_kl), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.set_auto_last_sync, autoBle.lastSyncMillis?.let(::formatDate) ?: stringResource(R.string.value_none_word)))
                autoBle.lastError?.takeIf(String::isNotBlank)?.let { Text(stringResource(R.string.set_auto_last_error, it), color = MaterialTheme.colorScheme.error) }
                Text(stringResource(R.string.set_auto_bg_counts, autoBle.backgroundReceiverCount, autoBle.backgroundScanResultCount, autoBle.backgroundWbs13MatchCount))
                autoBle.lastBackgroundEvent?.let { Text(stringResource(R.string.set_auto_last_event, it), style = MaterialTheme.typography.bodySmall) }
                Text(stringResource(R.string.set_auto_active_for, autoBle.activeDurationMillis / 60_000, autoBle.activeDurationMillis / 1_000 % 60), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.set_auto_explain), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.set_auto_limits), style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.set_battery_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(if (batteryOptimizationIgnored) stringResource(R.string.set_battery_off) else stringResource(R.string.set_battery_on))
                OutlinedButton(onClick = onOpenBatterySettings, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_battery_open)) }
                Text(stringResource(R.string.set_battery_hint), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.set_battery_note), style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.set_export_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.set_export_auto), modifier = Modifier.weight(1f))
                    Switch(checked = autoExportSettings.enabled, onCheckedChange = onAutoExportEnabled)
                }
                Text(stringResource(R.string.set_export_auto_hint), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.set_export_policy), fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = autoExportSettings.policy == RepeatedWeighInPolicy.EVERY_WEIGH_IN,
                        onClick = { onExportPolicy(RepeatedWeighInPolicy.EVERY_WEIGH_IN, autoExportSettings.windowMinutes) },
                        label = { Text(stringResource(R.string.set_export_every)) },
                    )
                    FilterChip(
                        selected = autoExportSettings.policy == RepeatedWeighInPolicy.LATEST_IN_WINDOW,
                        onClick = { onExportPolicy(RepeatedWeighInPolicy.LATEST_IN_WINDOW, autoExportSettings.windowMinutes) },
                        label = { Text(stringResource(R.string.set_export_latest)) },
                    )
                }
                if (autoExportSettings.policy == RepeatedWeighInPolicy.LATEST_IN_WINDOW) {
                    Text(stringResource(R.string.set_export_window_note), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15).forEach { minutes ->
                            FilterChip(
                                selected = autoExportSettings.windowMinutes == minutes,
                                onClick = { onExportPolicy(RepeatedWeighInPolicy.LATEST_IN_WINDOW, minutes) },
                                label = { Text(stringResource(R.string.minutes_short, minutes)) },
                            )
                        }
                    }
                }
                Text(stringResource(R.string.set_export_older), style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Health Connect", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(healthStatus)
                Text(stringResource(R.string.set_export_counts, pendingCount, exportedCount, exportErrorCount))
                Text(stringResource(R.string.set_export_types), style = MaterialTheme.typography.bodySmall)
                Button(onClick = onHealthPermission, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_export_perms)) }
                OutlinedButton(onClick = onHealthReadPermission, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_export_readback)) }
                OutlinedButton(onClick = onVerifyHealthReadback, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_export_check_last)) }
                healthReadback.forEach { (type, result) -> Text("$type: $result", style = MaterialTheme.typography.bodySmall) }
                OutlinedButton(onClick = onExport, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_export_pending)) }
                OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_export_retry)) }
                OutlinedButton(onClick = onExportHistorical, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_export_historical)) }
                Text(stringResource(R.string.set_export_historical_hint), style = MaterialTheme.typography.bodySmall)
            }
        }
        ActivityContextCard(
            summary = activitySummary,
            summaryProfile = activitySummaryProfile,
            message = activityMessage,
            loading = activityLoading,
            sources = activitySources,
            sourcesScanned = activitySourcesScanned,
            scannedTypes = activityScannedTypes,
            mappings = activityMappings,
            legacyProfile = activityLegacyProfile,
            lastSourceScanAtMillis = activityLastSourceScanAtMillis,
            sourceLoading = activitySourceLoading,
            sourceMessage = activitySourceMessage,
            permissionState = activityPermissionState,
            profiles = activityProfiles,
            onPermission = onActivityPermission,
            onHistoryPermission = onActivityHistoryPermission,
            onRefreshSources = onActivityRefreshSources,
            onLoad = onActivityLoad,
            onSourceProfile = onActivitySourceProfile,
            onClearMappings = onActivityClearMappings,
            onClearLegacy = onActivityClearLegacy,
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.set_diag_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(R.string.set_wpp_capture_title), fontWeight = FontWeight.Medium)
                        Text(stringResource(R.string.set_wpp_capture_body), style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = wppCaptureEnabled, onCheckedChange = onWppCaptureEnabled)
                }
                Text(
                    stringResource(if (wppCaptureAvailable) R.string.set_wpp_capture_available else R.string.set_wpp_capture_empty),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(
                    onClick = { showWppExportPasswordDialog = true },
                    enabled = wppCaptureAvailable,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.set_wpp_capture_export)) }
                Text(stringResource(R.string.set_diag_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE))
                Text(if (bleScanDiagnostics.scanning) stringResource(R.string.set_diag_scanning_on) else stringResource(R.string.set_diag_scanning_off))
                Text(stringResource(R.string.set_diag_devices, bleScanDiagnostics.allDetectedDevices))
                Text(stringResource(R.string.set_diag_recognized, bleScanDiagnostics.recognizedWithingsDevices, bleScanDiagnostics.recognizedWbs13Devices))
                Text(
                    stringResource(
                        R.string.set_diag_callbacks,
                        bleScanDiagnostics.callbackCount, bleScanDiagnostics.singleResultCallbackCount,
                        bleScanDiagnostics.batchCallbackCount, bleScanDiagnostics.batchResultCount,
                        bleScanDiagnostics.scanFailedCallbackCount, bleScanDiagnostics.scanResultCount,
                    ),
                )
                val inProgress = stringResource(R.string.set_diag_in_progress)
                Text(stringResource(R.string.set_diag_start, bleScanDiagnostics.scanStartedAtMillis?.let(::formatDate) ?: "—"))
                Text(stringResource(R.string.set_diag_end, bleScanDiagnostics.scanEndedAtMillis?.let(::formatDate) ?: if (bleScanDiagnostics.scanning) inProgress else "—"))
                Text(
                    stringResource(
                        R.string.set_diag_duration,
                        bleScanDiagnostics.scanDurationMillis?.let { "%.1f s".format(Locale.ROOT, it / 1000.0) } ?: if (bleScanDiagnostics.scanning) inProgress else "—",
                    ),
                )
                Text(stringResource(R.string.set_diag_last_result, bleScanDiagnostics.lastScanResult))
                Text(stringResource(R.string.set_diag_android_error, bleScanDiagnostics.androidError ?: stringResource(R.string.value_none_word)))
                Text(
                    stringResource(
                        R.string.set_diag_filter,
                        bleScanDiagnostics.scanFilterMode,
                        stringResource(if (bleScanDiagnostics.fallbackUsed) R.string.state_started else R.string.state_not_started),
                        stringResource(if (bleScanDiagnostics.knownWbs13Configured) R.string.yes else R.string.no),
                    ),
                )
                if (bleScanDiagnostics.environment.isNotBlank()) {
                    Text(stringResource(R.string.set_diag_environment, bleScanDiagnostics.environment), style = MaterialTheme.typography.bodySmall)
                }
                if (bleScanDiagnostics.devices.isNotEmpty()) {
                    Text(stringResource(R.string.set_diag_recent), fontWeight = FontWeight.Medium)
                    bleScanDiagnostics.devices.takeLast(12).asReversed().forEach { device ->
                        Text(
                            buildString {
                                append(device.name ?: stringResource(R.string.set_diag_no_name))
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
                Text(stringResource(R.string.set_diag_known_note), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.set_diag_log_note), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = onCopyDiagnostics, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_diag_copy)) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            showDiagnostics = true
                            diagnosticsText = null
                            loadingDiagnostics = true
                            diagnosticsScope.launch {
                                diagnosticsText = onShowDiagnostics()
                                loadingDiagnostics = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.set_diag_show)) }
                    OutlinedButton(onClick = { confirmClearDiagnostics = true }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.set_diag_delete))
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.set_data_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.set_data_body, measurementCount), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.set_portable_backup_description), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { showPortableBackupExportDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.set_portable_backup_create))
                }
                OutlinedButton(onClick = { showPortableBackupImportDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.set_portable_backup_restore))
                }
                OutlinedButton(onClick = { showMeasurementExportDialog = true }, enabled = measurementCount > 0, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_data_export_button)) }
                OutlinedButton(onClick = onImportMeasurements, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_data_import_button)) }
                Text(stringResource(R.string.set_config_legacy_import_body), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { showLegacyConfigurationImportDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.set_config_legacy_import_button))
                }
                OutlinedButton(onClick = { confirmDeleteHistory = true }, enabled = measurementCount > 0, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_data_delete)) }
                Text(stringResource(R.string.set_data_delete_note), style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.set_about), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Withings Bridge ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                Text(stringResource(R.string.set_about_author))
                Text(stringResource(R.string.set_about_desc), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.set_about_license), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.set_about_privacy), style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(8.dp))
    }
    if (showMeasurementExportDialog) {
        val selectedExportProfile = exportProfiles.firstOrNull { it.name == exportProfileName }
        val selectedFormat = MeasurementExportFormat.valueOf(exportFormatName)
        AlertDialog(
            onDismissRequest = { showMeasurementExportDialog = false },
            title = { Text(stringResource(R.string.set_data_export_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.set_data_export_format))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = selectedFormat == MeasurementExportFormat.CSV,
                            onClick = { exportFormatName = MeasurementExportFormat.CSV.name },
                            label = { Text(stringResource(R.string.set_data_export_csv_option)) },
                        )
                        FilterChip(
                            selected = selectedFormat == MeasurementExportFormat.JSON,
                            onClick = { exportFormatName = MeasurementExportFormat.JSON.name },
                            label = { Text(stringResource(R.string.set_data_export_json_option)) },
                        )
                    }
                    Text(stringResource(R.string.set_data_export_profile))
                    Box {
                        OutlinedButton(
                            onClick = { exportProfileMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(selectedExportProfile?.name ?: stringResource(R.string.set_data_export_all_profiles))
                        }
                        DropdownMenu(
                            expanded = exportProfileMenuExpanded,
                            onDismissRequest = { exportProfileMenuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.set_data_export_all_profiles)) },
                                onClick = {
                                    exportProfileName = ""
                                    exportProfileMenuExpanded = false
                                },
                            )
                            exportProfiles.forEach { profile ->
                                DropdownMenuItem(
                                    text = { Text(profile.name) },
                                    onClick = {
                                        exportProfileName = profile.name
                                        exportProfileMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    Text(stringResource(R.string.set_data_export_hint), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onExportLocalData(selectedFormat, exportProfileName.takeIf(String::isNotBlank))
                    showMeasurementExportDialog = false
                }) {
                    Text(stringResource(R.string.set_data_export_create))
                }
            },
            dismissButton = {
                TextButton(onClick = { showMeasurementExportDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showLegacyConfigurationImportDialog) {
        AlertDialog(
            onDismissRequest = { showLegacyConfigurationImportDialog = false },
            title = { Text(stringResource(R.string.set_config_import_mode_title)) },
            text = { Text(stringResource(R.string.set_config_import_mode_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showLegacyConfigurationImportDialog = false
                    onImportLegacyConfiguration(ConfigurationImportMode.RESTORE)
                }) { Text(stringResource(R.string.set_config_restore)) }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        showLegacyConfigurationImportDialog = false
                        onImportLegacyConfiguration(ConfigurationImportMode.MERGE)
                    }) { Text(stringResource(R.string.set_config_merge)) }
                    TextButton(onClick = { showLegacyConfigurationImportDialog = false }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }
    if (showPortableBackupExportDialog) {
        AlertDialog(
            onDismissRequest = {
                showPortableBackupExportDialog = false
                portableExportPassword = ""
                portableExportIncludeKl = false
            },
            title = { Text(stringResource(R.string.set_portable_backup_create_title)) },
            text = {
                Column(
                    Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.set_portable_backup_create_body))
                    OutlinedTextField(
                        value = portableExportPassword,
                        onValueChange = { portableExportPassword = it },
                        label = { Text(stringResource(R.string.set_portable_backup_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (hasKl) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = portableExportIncludeKl,
                                onCheckedChange = { portableExportIncludeKl = it },
                            )
                            Text(stringResource(R.string.set_portable_backup_include_kl))
                        }
                    } else {
                        Text(
                            stringResource(R.string.set_portable_backup_kl_unavailable),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = portableExportPassword.length >= 12,
                    onClick = {
                        val password = portableExportPassword
                        val includeKl = portableExportIncludeKl
                        portableExportPassword = ""
                        portableExportIncludeKl = false
                        showPortableBackupExportDialog = false
                        onCreatePortableBackup(password, includeKl)
                    },
                ) { Text(stringResource(R.string.set_portable_backup_continue)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPortableBackupExportDialog = false
                    portableExportPassword = ""
                    portableExportIncludeKl = false
                }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showPortableBackupImportDialog) {
        val selectedImportMode = ConfigurationImportMode.valueOf(portableImportModeName)
        AlertDialog(
            onDismissRequest = {
                showPortableBackupImportDialog = false
                portableImportPassword = ""
                portableRestoreConfiguration = true
                portableRestoreMeasurements = true
                portableRestoreKl = false
                portableImportModeName = ConfigurationImportMode.RESTORE.name
            },
            title = { Text(stringResource(R.string.set_portable_backup_restore_title)) },
            text = {
                Column(
                    Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.set_portable_backup_restore_body))
                    OutlinedTextField(
                        value = portableImportPassword,
                        onValueChange = { portableImportPassword = it },
                        label = { Text(stringResource(R.string.set_portable_backup_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = portableRestoreConfiguration,
                            onCheckedChange = { portableRestoreConfiguration = it },
                        )
                        Text(stringResource(R.string.set_portable_backup_restore_configuration))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = portableRestoreMeasurements,
                            onCheckedChange = { portableRestoreMeasurements = it },
                        )
                        Text(stringResource(R.string.set_portable_backup_restore_measurements))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = portableRestoreKl,
                            onCheckedChange = { portableRestoreKl = it },
                        )
                        Text(stringResource(R.string.set_portable_backup_restore_kl))
                    }
                    Text(stringResource(R.string.set_portable_backup_mode), fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = selectedImportMode == ConfigurationImportMode.RESTORE,
                            onClick = { portableImportModeName = ConfigurationImportMode.RESTORE.name },
                            label = { Text(stringResource(R.string.set_portable_backup_mode_restore)) },
                        )
                        FilterChip(
                            selected = selectedImportMode == ConfigurationImportMode.MERGE,
                            onClick = { portableImportModeName = ConfigurationImportMode.MERGE.name },
                            label = { Text(stringResource(R.string.set_portable_backup_mode_merge)) },
                        )
                    }
                    Text(
                        stringResource(R.string.set_portable_backup_restore_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selectedImportMode == ConfigurationImportMode.RESTORE) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = portableImportPassword.length >= 12 &&
                        (portableRestoreConfiguration || portableRestoreMeasurements || portableRestoreKl),
                    onClick = {
                        val password = portableImportPassword
                        val restoreConfiguration = portableRestoreConfiguration
                        val restoreMeasurements = portableRestoreMeasurements
                        val restoreKl = portableRestoreKl
                        val mode = selectedImportMode
                        portableImportPassword = ""
                        portableRestoreConfiguration = true
                        portableRestoreMeasurements = true
                        portableRestoreKl = false
                        portableImportModeName = ConfigurationImportMode.RESTORE.name
                        showPortableBackupImportDialog = false
                        onImportPortableBackup(
                            password,
                            mode,
                            restoreConfiguration,
                            restoreMeasurements,
                            restoreKl,
                        )
                    },
                ) { Text(stringResource(R.string.set_portable_backup_continue)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPortableBackupImportDialog = false
                    portableImportPassword = ""
                    portableRestoreConfiguration = true
                    portableRestoreMeasurements = true
                    portableRestoreKl = false
                    portableImportModeName = ConfigurationImportMode.RESTORE.name
                }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showWppExportPasswordDialog) {
        AlertDialog(
            onDismissRequest = {
                showWppExportPasswordDialog = false
                wppExportPassword = ""
            },
            title = { Text(stringResource(R.string.set_wpp_capture_password_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.set_wpp_capture_password_body))
                    OutlinedTextField(
                        value = wppExportPassword,
                        onValueChange = { wppExportPassword = it },
                        label = { Text(stringResource(R.string.set_wpp_capture_password_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = wppExportPassword.length >= 12,
                    onClick = {
                        val password = wppExportPassword
                        wppExportPassword = ""
                        showWppExportPasswordDialog = false
                        onExportWppCapture(password)
                    },
                ) { Text(stringResource(R.string.set_wpp_capture_password_continue)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showWppExportPasswordDialog = false
                    wppExportPassword = ""
                }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (confirmClearDiagnostics) {
        AlertDialog(
            onDismissRequest = { confirmClearDiagnostics = false },
            title = { Text(stringResource(R.string.set_diag_delete_title)) },
            text = { Text(stringResource(R.string.set_diag_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearDiagnostics = false
                    diagnosticsScope.launch {
                        onClearDiagnostics()
                        if (showDiagnostics) {
                            loadingDiagnostics = true
                            diagnosticsText = onShowDiagnostics()
                            loadingDiagnostics = false
                        }
                    }
                }) { Text(stringResource(R.string.set_diag_delete_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmClearDiagnostics = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (showDiagnostics) {
        DiagnosticsLogDialog(
            text = diagnosticsText,
            loading = loadingDiagnostics,
            onDismiss = { showDiagnostics = false },
        )
    }
    if (confirmDeleteHistory) {
        AlertDialog(
            onDismissRequest = { confirmDeleteHistory = false },
            title = { Text(stringResource(R.string.set_delete_title)) },
            text = { Text(stringResource(R.string.set_delete_body, measurementCount)) },
            confirmButton = {
                TextButton(onClick = { confirmDeleteHistory = false; confirmDeleteHistoryFinal = true }) { Text(stringResource(R.string.set_delete_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteHistory = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmDeleteHistoryFinal) {
        AlertDialog(
            onDismissRequest = { confirmDeleteHistoryFinal = false },
            title = { Text(stringResource(R.string.set_delete_final_title)) },
            text = { Text(stringResource(R.string.set_delete_final_body, measurementCount)) },
            confirmButton = {
                TextButton(onClick = { confirmDeleteHistoryFinal = false; onDeleteLocalHistory() }) {
                    Text(stringResource(R.string.set_delete_final_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteHistoryFinal = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun ActivityContextCard(
    summary: ActivityWindowSummary?,
    summaryProfile: String?,
    message: String?,
    loading: Boolean,
    sources: List<ActivitySource>,
    sourcesScanned: Boolean,
    scannedTypes: Set<ActivityRecordType>,
    mappings: List<ActivitySourceMapping>,
    legacyProfile: String?,
    lastSourceScanAtMillis: Long?,
    sourceLoading: Boolean,
    sourceMessage: String?,
    permissionState: ActivityPermissionState,
    profiles: List<LocalProfile>,
    onPermission: () -> Unit,
    onHistoryPermission: () -> Unit,
    onRefreshSources: () -> Unit,
    onLoad: (Int, String?) -> Unit,
    onSourceProfile: (String, ActivityRecordType, String?) -> Unit,
    onClearMappings: () -> Unit,
    onClearLegacy: () -> Unit,
) {
    var selectedDays by rememberSaveable { mutableStateOf(30) }
    var selectedViewProfile by rememberSaveable { mutableStateOf("") }
    var confirmClearMappings by remember { mutableStateOf(false) }
    val sourceByKey = remember(sources) { sources.associateBy { it.key } }
    val currentMappings = mappings.filter { mapping ->
        sourceByKey[mapping.sourceKey]?.recordTypes?.contains(mapping.recordType) == true
    }
    val staleMappings = staleActivityMappings(mappings, sources, scannedTypes, sourcesScanned)
    val stepDuplicateRisk = HealthActivityPolicy.hasPotentialCrossProfileStepDuplicates(currentMappings, profiles)
    val staleGroups = staleMappings.groupBy { it.sourceKey }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.activity_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.activity_body), style = MaterialTheme.typography.bodySmall)
            Button(onClick = onPermission, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.activity_permissions)) }

            Text(stringResource(R.string.activity_sources_title), fontWeight = FontWeight.Medium)
            Text(stringResource(R.string.activity_sources_body), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.activity_sources_mixed_hint), style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = onRefreshSources,
                enabled = !sourceLoading,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.activity_sources_refresh)) }
            Text(
                stringResource(
                    R.string.activity_sources_last_scan,
                    lastSourceScanAtMillis?.let(::formatDate) ?: stringResource(R.string.activity_sources_never),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            sourceMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            legacyProfile?.let { profile ->
                Text(stringResource(R.string.activity_legacy_pending, profile), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.activity_legacy_not_applied), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onClearLegacy) { Text(stringResource(R.string.activity_legacy_dismiss)) }
            }
            if (legacyProfile != null) {
                Text(stringResource(R.string.activity_legacy_confirm_hint), style = MaterialTheme.typography.bodySmall)
            }
            if (stepDuplicateRisk) {
                Text(stringResource(R.string.activity_step_duplicate_warning), style = MaterialTheme.typography.bodySmall)
            }

            if (sources.isEmpty()) {
                Text(
                    stringResource(if (sourcesScanned) R.string.activity_sources_none else R.string.activity_sources_not_scanned),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            sources.forEach { source ->
                val sourceMappings = mappings.filter { it.sourceKey == source.key }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(activitySourceTitle(source), fontWeight = FontWeight.Medium)
                    activitySourceDeviceDetail(source)?.let { detail ->
                        Text(detail, style = MaterialTheme.typography.bodySmall)
                    }
                    source.recordTypes.sortedBy { it.ordinal }.forEach { recordType ->
                        val storedProfile = sourceMappings.firstOrNull { it.recordType == recordType }?.profileName
                        val resolvedProfile = HealthActivityPolicy.mappedProfile(storedProfile, profiles)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(activityRecordTypeLabel(recordType), modifier = Modifier.weight(1f))
                            ActivityMappingSelector(
                                sourceKey = source.key,
                                recordType = recordType,
                                assignedProfile = resolvedProfile,
                                profiles = profiles,
                                enabled = source.filterablePackage != null,
                                onSelect = { profile -> onSourceProfile(source.key, recordType, profile) },
                            )
                        }
                        if (storedProfile != null && resolvedProfile == null) {
                            Text(stringResource(R.string.activity_mapping_unresolved), style = MaterialTheme.typography.bodySmall)
                        }
                        if (source.filterablePackage == null) {
                            Text(stringResource(R.string.activity_source_unavailable), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            staleGroups.forEach { (sourceKey, stale) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.activity_source_stale), fontWeight = FontWeight.Medium)
                    Text(sourceKey, style = MaterialTheme.typography.bodySmall)
                    stale.sortedBy { it.recordType.ordinal }.forEach { mapping ->
                        val resolvedProfile = HealthActivityPolicy.mappedProfile(mapping.profileName, profiles)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(activityRecordTypeLabel(mapping.recordType), modifier = Modifier.weight(1f))
                            ActivityMappingSelector(
                                sourceKey = mapping.sourceKey,
                                recordType = mapping.recordType,
                                assignedProfile = resolvedProfile,
                                profiles = profiles,
                                enabled = true,
                                onSelect = { profile -> onSourceProfile(mapping.sourceKey, mapping.recordType, profile) },
                            )
                        }
                        Text(stringResource(R.string.activity_source_stale_hint), style = MaterialTheme.typography.bodySmall)
                        if (resolvedProfile == null) {
                            Text(stringResource(R.string.activity_mapping_unresolved), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            Text(stringResource(R.string.activity_mapping_hint), style = MaterialTheme.typography.bodySmall)
            if (mappings.isNotEmpty()) {
                OutlinedButton(onClick = { confirmClearMappings = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.activity_mappings_clear))
                }
            }

            Text(stringResource(R.string.activity_summary_title), fontWeight = FontWeight.Medium)
            Text(stringResource(R.string.activity_summary_profile_hint), style = MaterialTheme.typography.bodySmall)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedViewProfile.isBlank(),
                    onClick = { selectedViewProfile = "" },
                    label = { Text(stringResource(R.string.activity_unassigned_activity)) },
                )
                profiles.forEach { profile ->
                    FilterChip(
                        selected = selectedViewProfile.equals(profile.name, ignoreCase = true),
                        onClick = { selectedViewProfile = profile.name },
                        label = { Text(profile.name) },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7, 30, 90).forEach { days ->
                    FilterChip(
                        selected = selectedDays == days,
                        onClick = { selectedDays = days },
                        label = { Text(stringResource(R.string.activity_window_days, days)) },
                    )
                }
            }
            if (selectedDays == 90 && permissionState.hasAnyActivityPermission && !permissionState.historyGranted) {
                if (permissionState.historyFeatureAvailable) {
                    Text(stringResource(R.string.activity_history_permission_explanation), style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onHistoryPermission, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.activity_history_permission_action))
                    }
                } else {
                    Text(stringResource(R.string.activity_history_feature_unavailable), style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedButton(
                onClick = { onLoad(selectedDays, selectedViewProfile.takeIf(String::isNotBlank)) },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.activity_load)) }
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            summary?.takeIf {
                it.windowDays == selectedDays && (summaryProfile ?: "").equals(selectedViewProfile, ignoreCase = true)
            }?.let { value ->
                if (ActivityRecordType.STEPS in value.includedRecordTypes) {
                    Text(
                        stringResource(R.string.activity_steps, value.totalSteps, value.averageStepsPerDay, value.activeDays),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (ActivityRecordType.EXERCISE_SESSION in value.includedRecordTypes) {
                    Text(
                        stringResource(R.string.activity_sessions, value.exerciseSessions, value.workoutMinutes),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (value.includedRecordTypes.size < ActivityRecordType.entries.size) {
                    Text(stringResource(R.string.activity_summary_partial), style = MaterialTheme.typography.bodySmall)
                }
                Text(stringResource(R.string.activity_moderate_unavailable), style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.activity_priority_note), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.activity_observational), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirmClearMappings) {
        AlertDialog(
            onDismissRequest = { confirmClearMappings = false },
            title = { Text(stringResource(R.string.activity_mappings_clear_title)) },
            text = { Text(stringResource(R.string.activity_mappings_clear_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearMappings = false
                    onClearMappings()
                }) { Text(stringResource(R.string.activity_mappings_clear_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearMappings = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun ActivityMappingSelector(
    sourceKey: String,
    recordType: ActivityRecordType,
    assignedProfile: String?,
    profiles: List<LocalProfile>,
    enabled: Boolean,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember(sourceKey, recordType) { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) {
            Text(assignedProfile ?: stringResource(R.string.activity_unassigned))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.activity_unassigned)) },
                onClick = {
                    expanded = false
                    onSelect(null)
                },
            )
            profiles.forEach { profile ->
                DropdownMenuItem(
                    text = { Text(profile.name) },
                    onClick = {
                        expanded = false
                        onSelect(profile.name)
                    },
                )
            }
        }
    }
}

@Composable
private fun activitySourceTitle(source: ActivitySource): String {
    if (source.identity.kind == ActivitySourceKind.UNKNOWN) return stringResource(R.string.activity_source_unknown)
    if (source.identity.kind == ActivitySourceKind.LEGACY_ON_DEVICE) return stringResource(R.string.activity_source_legacy)
    if (source.identity.kind == ActivitySourceKind.DEVICE_PROVIDER) {
        source.identity.displayName?.takeIf(String::isNotBlank)?.let { return it }
    }
    source.installedLabel?.takeIf(String::isNotBlank)?.let { return it }
    activitySourceDeviceName(source)?.let { return it }
    return source.identity.packageName.ifBlank { stringResource(R.string.activity_source_unknown) }
}

@Composable
private fun activitySourceDeviceDetail(source: ActivitySource): String? {
    if (source.identity.kind == ActivitySourceKind.UNKNOWN) return null
    if (source.mixedDeviceMetadata) return stringResource(R.string.activity_source_mixed_device)
    if (source.isCurrentDevice) return stringResource(R.string.activity_source_current_device)
    val device = activitySourceDeviceName(source)
    return when {
        device != null && source.installedLabel != null -> stringResource(R.string.activity_source_device, device)
        (device == null || source.deviceMetadataIncomplete) && source.identity.kind == ActivitySourceKind.APP_ORIGIN ->
            stringResource(R.string.activity_source_no_device)
        else -> null
    }
}

private fun activitySourceDeviceName(source: ActivitySource): String? = listOfNotNull(
    source.identity.manufacturer?.trim()?.takeIf(String::isNotEmpty),
    source.identity.model?.trim()?.takeIf(String::isNotEmpty),
).distinct().joinToString(" ").takeIf(String::isNotEmpty)

@Composable
private fun activityRecordTypeLabel(recordType: ActivityRecordType): String = stringResource(
    when (recordType) {
        ActivityRecordType.STEPS -> R.string.activity_record_steps
        ActivityRecordType.EXERCISE_SESSION -> R.string.activity_record_exercise
    },
)

@Composable
private fun DiagnosticsLogDialog(
    text: String?,
    loading: Boolean,
    onDismiss: () -> Unit,
) {
    val lines = remember(text) { text?.lines().orEmpty() }
    val listState = rememberLazyListState()
    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex)
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.set_diag_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (loading) {
                    Text(stringResource(R.string.set_diag_loading), style = MaterialTheme.typography.bodyMedium)
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(lines) { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.set_diag_close))
                }
            }
        }
    }
}

private fun formatDate(epochMillis: Long): String = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.getDefault())
    .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(epochMillis))
