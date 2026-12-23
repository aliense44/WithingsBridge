package pl.local.withingsbridge.ui

import android.app.Application
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException
import pl.local.withingsbridge.BuildConfig
import pl.local.withingsbridge.R
import pl.local.withingsbridge.ls
import pl.local.withingsbridge.ble.ScaleBleClient
import pl.local.withingsbridge.ble.AutoBleController
import pl.local.withingsbridge.ble.AutoBleSnapshot
import pl.local.withingsbridge.ble.AutoBleStateStore
import pl.local.withingsbridge.ble.SyncResult
import pl.local.withingsbridge.ble.BleScanSnapshot
import pl.local.withingsbridge.data.BridgeDatabase
import pl.local.withingsbridge.data.Diagnostics
import pl.local.withingsbridge.data.WppCaptureExportResult
import pl.local.withingsbridge.data.WppDiagnosticCaptureStore
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementCsv
import pl.local.withingsbridge.data.MeasurementExportFormat
import pl.local.withingsbridge.data.MeasurementExportRecord
import pl.local.withingsbridge.data.MeasurementJson
import pl.local.withingsbridge.data.MeasurementHistoryGrouper
import pl.local.withingsbridge.data.ProfileHeightTimeline
import pl.local.withingsbridge.data.MeasurementRepository
import pl.local.withingsbridge.data.WppProfileMapping
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.health.HealthConnectBridge
import pl.local.withingsbridge.health.HealthActivityBridge
import pl.local.withingsbridge.health.HealthActivityPreferences
import pl.local.withingsbridge.health.HealthActivityPolicy
import pl.local.withingsbridge.health.ActivityWindowSummary
import pl.local.withingsbridge.health.ActivityWindow
import pl.local.withingsbridge.health.ActivityPermissionNotice
import pl.local.withingsbridge.health.ActivityPermissionState
import pl.local.withingsbridge.health.activityPermissionNotice
import pl.local.withingsbridge.health.unreadActivityPermissionState
import pl.local.withingsbridge.health.ActivitySource
import pl.local.withingsbridge.health.ActivityStepsPolicy
import pl.local.withingsbridge.health.ActivityRecordType
import pl.local.withingsbridge.health.ActivityScanDiagnostics
import pl.local.withingsbridge.health.ActivityScanEnvironment
import pl.local.withingsbridge.health.ActivityScanStage
import pl.local.withingsbridge.health.ActivityScanStatus
import pl.local.withingsbridge.health.activityScanFailure
import pl.local.withingsbridge.health.applyActivityScan
import pl.local.withingsbridge.health.HealthExportPolicy
import pl.local.withingsbridge.health.AutomaticExportSettings
import pl.local.withingsbridge.health.AutomaticExportSettingsStore
import pl.local.withingsbridge.health.AutomaticExportScheduler
import pl.local.withingsbridge.health.RepeatedWeighInPolicy
import pl.local.withingsbridge.security.KlStoreStage
import pl.local.withingsbridge.security.KlStoreStatus
import pl.local.withingsbridge.security.LocalSecretStore
import pl.local.withingsbridge.health.ExportOutcome
import pl.local.withingsbridge.health.HealthExportService
import pl.local.withingsbridge.sync.SyncCoordinator
import pl.local.withingsbridge.sync.SyncFailure
import pl.local.withingsbridge.sync.SyncPhase
import pl.local.withingsbridge.sync.SyncSource
import pl.local.withingsbridge.sync.SyncToken

class BridgeViewModel private constructor(
    application: Application,
    private val secretStore: LocalSecretStore,
    @Suppress("UNUSED_PARAMETER") marker: Unit,
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, LocalSecretStore(application), Unit)
    internal constructor(application: Application, secretStore: LocalSecretStore) : this(application, secretStore, Unit)

    private val diagnostics = Diagnostics(application)
    private val wppCaptureStore = WppDiagnosticCaptureStore(application)
    private val _wppCaptureEnabled = MutableStateFlow(wppCaptureStore.isEnabled)
    val wppCaptureEnabled = _wppCaptureEnabled.asStateFlow()
    // Archive metadata is read asynchronously; never touch AtomicFile on the main thread.
    private val _wppCaptureAvailable = MutableStateFlow(false)
    val wppCaptureAvailable = _wppCaptureAvailable.asStateFlow()
    private val repository = MeasurementRepository(BridgeDatabase.get(application))
    private val configurationBackup = ConfigurationBackupStore(application, BridgeDatabase.get(application))
    private val portableBackup = PortableBackupStore(application, BridgeDatabase.get(application), configurationBackup, secretStore)
    private val _configurationImportVersion = MutableStateFlow(0)
    val configurationImportVersion = _configurationImportVersion.asStateFlow()
    private val healthConnect = HealthConnectBridge(application)
    private val healthActivity = HealthActivityBridge(application)
    private val healthActivityPreferences = HealthActivityPreferences(application)
    private val autoExportSettingsStore = AutomaticExportSettingsStore(application)
    private val exportService = HealthExportService(application)
    // Keystore access can block; start from a neutral placeholder and refresh off the main thread in init.
    private val _klStatus = MutableStateFlow(KlStoreStatus(KlStoreStage.NOT_SAVED))

    val measurements = repository.measurements.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val latest = repository.latest.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val measurementCount = repository.count.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val pendingCount = repository.pendingCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val exportedCount = repository.exportedCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val exportErrorCount = repository.exportErrorCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val knownSourceUserIds = repository.knownSourceUserIds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val profileMappings = repository.profileMappings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<WppProfileMapping>())
    val profiles = repository.profiles.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<LocalProfile>())
    val activeProfiles = repository.activeProfiles.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<LocalProfile>())
    val heightHistory = repository.heightHistory.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<pl.local.withingsbridge.data.ProfileHeightChange>())
    val healthPermissions: Set<String> get() = healthConnect.permissions
    val healthReadPermissions: Set<String> get() = healthConnect.readPermissions
    /** Optional base activity request only; history is never bundled into this normal request set. */
    val activityPermissions: Set<String> get() = HealthActivityPolicy.basePermissions
    val activityHistoryPermissions: Set<String> get() = setOf(HealthActivityPolicy.PERMISSION_HISTORY)
    val klStatus = _klStatus.asStateFlow()
    /** Typed, process-wide sync state shared with the automatic paths. */
    val syncState = SyncCoordinator.state

    private val autoBleStateStore = AutoBleStateStore(application)
    private val _autoBle = MutableStateFlow(autoBleStateStore.snapshot())
    val autoBle = _autoBle.asStateFlow()
    private val _autoExportSettings = MutableStateFlow(autoExportSettingsStore.read())
    val autoExportSettings = _autoExportSettings.asStateFlow()
    private val _healthReadback = MutableStateFlow<Map<String, String>>(emptyMap())
    val healthReadback = _healthReadback.asStateFlow()
    private val _activityPermissionState = MutableStateFlow(ActivityPermissionState())
    internal val activityPermissionState = _activityPermissionState.asStateFlow()
    private val _activitySummary = MutableStateFlow<ActivityWindowSummary?>(null)
    internal val activitySummary = _activitySummary.asStateFlow()
    private val _activitySummaryProfile = MutableStateFlow<String?>(null)
    internal val activitySummaryProfile = _activitySummaryProfile.asStateFlow()
    private val _activityMessage = MutableStateFlow<String?>(null)
    internal val activityMessage = _activityMessage.asStateFlow()
    private val _activityLoading = MutableStateFlow(false)
    internal val activityLoading = _activityLoading.asStateFlow()
    private val _activitySources = MutableStateFlow<List<ActivitySource>>(emptyList())
    internal val activitySources = _activitySources.asStateFlow()
    private val _activitySourcesScanned = MutableStateFlow(false)
    internal val activitySourcesScanned = _activitySourcesScanned.asStateFlow()
    private val _activityScannedTypes = MutableStateFlow<Set<ActivityRecordType>>(emptySet())
    internal val activityScannedTypes = _activityScannedTypes.asStateFlow()
    private val _activityMappings = MutableStateFlow(healthActivityPreferences.mappings())
    internal val activityMappings = _activityMappings.asStateFlow()
    private val _activityLegacyProfile = MutableStateFlow(healthActivityPreferences.legacyDeviceProfile())
    internal val activityLegacyProfile = _activityLegacyProfile.asStateFlow()
    private val _activityLastSourceScanAtMillis = MutableStateFlow(healthActivityPreferences.lastSourceScanMillis())
    internal val activityLastSourceScanAtMillis = _activityLastSourceScanAtMillis.asStateFlow()
    private val _activitySourceLoading = MutableStateFlow(false)
    internal val activitySourceLoading = _activitySourceLoading.asStateFlow()
    private val _activitySourceMessage = MutableStateFlow<String?>(null)
    internal val activitySourceMessage = _activitySourceMessage.asStateFlow()
    private val _todaySteps = MutableStateFlow(ActivityStepsUiState())
    internal val todaySteps = _todaySteps.asStateFlow()
    private val _trendSteps = MutableStateFlow(ActivityStepsUiState())
    internal val trendSteps = _trendSteps.asStateFlow()
    private var todayStepsJob: Job? = null
    private var trendStepsJob: Job? = null
    // One lightweight aggregate discovery per process is enough to recover persisted STEPS mappings after restart.
    private var stepSourceDiscoveryAttempted = false
    private var stepDiscoveredSources = emptyList<ActivitySource>()
    private val stepSourceDiscoveryMutex = Mutex()

    private val _status = MutableStateFlow(getApplication<Application>().ls(R.string.status_ready))
    val status = _status.asStateFlow()
    private val lastSyncPreferences = application.getSharedPreferences("bridge_sync_status", android.content.Context.MODE_PRIVATE)
    private val _lastSyncAtMillis = MutableStateFlow(lastSyncPreferences.getLong("last_success_at", 0L).takeIf { it > 0L })
    val lastSyncAtMillis = _lastSyncAtMillis.asStateFlow()
    private val _healthStatus = MutableStateFlow(application.ls(R.string.hc_status_checking))
    val healthStatus = _healthStatus.asStateFlow()
    private val _healthPermissionsConfigured = MutableStateFlow(false)
    val healthPermissionsConfigured = _healthPermissionsConfigured.asStateFlow()
    private val _lastSync = MutableStateFlow<SyncResult?>(null)
    val lastSync = _lastSync.asStateFlow()
    private val _bleScanDiagnostics = MutableStateFlow(BleScanSnapshot())
    internal val bleScanDiagnostics = _bleScanDiagnostics.asStateFlow()
    private val _keyMessage = MutableStateFlow<String?>(null)
    val keyMessage = _keyMessage.asStateFlow()

    /**
     * One client per manual session. Its callbacks capture that session's token, so a late callback from a previous
     * (disposed) client can neither publish over nor release a newer session.
     */
    private var ble: ScaleBleClient? = null
    private var manualToken: SyncToken? = null

    private fun createClient(token: SyncToken) = ScaleBleClient(
        getApplication<Application>(),
        secretStore,
        repository,
        diagnostics,
        onStatus = { _status.value = it },
        onScanDiagnostics = { _bleScanDiagnostics.value = it },
        onPhase = { phase, failure -> SyncCoordinator.publish(token, phase, failure) },
        onWppCaptureStored = { refreshWppCaptureAvailability() },
        onFinished = { _, _ ->
            SyncCoordinator.release(token)
            if (manualToken == token) {
                manualToken = null
                // The receiver may have paused the system scan when it noticed this active session. Re-register only
                // after the lease is released, so monitoring resumes without opening a second GATT connection.
                AutoBleController.refresh(getApplication<Application>())
            }
        },
        onResult = { result ->
            _lastSync.value = result
            val completedAt = System.currentTimeMillis()
            // Same definition as AutoBleStateStore.recordSyncSuccess: completed BLE read and local save, not HC export.
            lastSyncPreferences.edit().putLong("last_success_at", completedAt).apply()
            _lastSyncAtMillis.value = completedAt
            // Manual and automatic reads share the same post-success guard against delayed scan deliveries.
            AutoBleStateStore(getApplication<Application>()).recordSyncSuccess()
            if (autoExportSettingsStore.read().enabled) AutomaticExportScheduler.scheduleEnabledProfiles(getApplication<Application>())
        },
    )

    init {
        refreshWppCaptureAvailability()
        viewModelScope.launch {
            autoBleStateStore.lastSyncChanges().collect { millis ->
                // The worker writes the same definition to SharedPreferences; mirror it into the UI state immediately.
                _autoBle.value = _autoBle.value.copy(lastSyncMillis = millis)
            }
        }
        refreshHealthStatus()
        refreshActivityPermissionState()
        diagnostics.add("App: version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        diagnostics.add("App ready; the KL key is not required to browse local measurements.")
        viewModelScope.launch {
            _klStatus.value = secretStore.inspectOffMain()
            diagnostics.add(_klStatus.value.diagnosticMessage())
        }
    }

    private var startingSync = false

    fun startSync(origin: String = "unspecified") {
        diagnostics.add("BLE manual: start requested; origin=$origin.")
        if (startingSync) return
        val token = SyncCoordinator.tryAcquire(SyncSource.MANUAL)
        if (token == null) {
            // Never overwrites the running session's state; the refusal is reported as a separate status message.
            SyncCoordinator.publishRefused(SyncSource.MANUAL)
            _status.value = getApplication<Application>().getString(R.string.sync_fail_other_session)
            return
        }
        manualToken = token
        startingSync = true
        viewModelScope.launch {
            try {
                val currentStatus = secretStore.inspectOffMain()
                _klStatus.value = currentStatus
                if (!currentStatus.usable) {
                    _status.value = currentStatus.userMessage(getApplication())
                    SyncCoordinator.publish(
                        token,
                        SyncPhase.FAILED,
                        if (currentStatus.stage == KlStoreStage.NOT_SAVED) SyncFailure.KL_MISSING else SyncFailure.KL_UNREADABLE,
                    )
                    SyncCoordinator.release(token)
                    manualToken = null
                    AutoBleController.refresh(getApplication<Application>())
                    return@launch
                }
                // The client reports onFinished (which releases the lease) for every outcome, including early rejection.
                ble?.dispose()
                // A system PendingIntent scan may still be registered. Stop it while the manual lease is held so the
                // manual scan and GATT connect never compete with a second BLE scanner; refresh() restores it on exit.
                AutoBleController.disableScanOnly(getApplication())
                diagnostics.add("BLE manual: paused the background PendingIntent scan before opening the manual session.")
                val client = createClient(token)
                ble = client
                client.startScan()
            } catch (e: Exception) {
                SyncCoordinator.publish(token, SyncPhase.FAILED, SyncFailure.GENERIC)
                SyncCoordinator.release(token)
                manualToken = null
                AutoBleController.refresh(getApplication<Application>())
            } finally {
                startingSync = false
            }
        }
    }

    /** Surfaces a failure that happened before a session could start (for example a denied permission). */
    fun reportSyncFailure(failure: SyncFailure) {
        // Accepted only while no session owns the lease, so it cannot overwrite a running session.
        SyncCoordinator.publishWithoutSession(SyncSource.MANUAL, SyncPhase.FAILED, failure)
    }

    fun cancelSync() {
        val token = manualToken
        ble?.stop()
        if (token != null) {
            SyncCoordinator.publish(token, SyncPhase.IDLE)
            SyncCoordinator.release(token)
            manualToken = null
        }
    }

    fun refreshAutoBleStatus() {
        _autoBle.value = AutoBleController.refresh(getApplication())
    }

    fun setAutoBleEnabled(enabled: Boolean) {
        _autoBle.value = if (enabled) AutoBleController.enable(getApplication()) else AutoBleController.disable(getApplication())
        diagnostics.add("BLE background: enabled=$enabled; registered=${_autoBle.value.registered}.")
        _status.value = _autoBle.value.message
    }

    fun setAutomaticExportEnabled(enabled: Boolean) {
        autoExportSettingsStore.setEnabled(enabled)
        _autoExportSettings.value = autoExportSettingsStore.read()
        if (enabled) AutomaticExportScheduler.scheduleEnabledProfiles(getApplication<Application>())
    }

    fun setRepeatedWeighInPolicy(policy: RepeatedWeighInPolicy, windowMinutes: Int) {
        autoExportSettingsStore.setPolicy(policy, windowMinutes)
        _autoExportSettings.value = autoExportSettingsStore.read()
        if (_autoExportSettings.value.enabled) AutomaticExportScheduler.scheduleEnabledProfiles(getApplication<Application>())
    }

    fun reportStatus(message: String) { _status.value = message }

    /** Status text is stored already localized, so it is reset to the localized idle text when the language changes. */
    fun onLanguageChanged() { _status.value = getApplication<Application>().ls(R.string.status_ready) }

    fun saveKl(value: CharArray) {
        viewModelScope.launch {
            try {
                val result = secretStore.saveOffMain(value)
                _klStatus.value = secretStore.inspectOffMain()
                _keyMessage.value = result.userMessage(getApplication())
                _status.value = if (result.usable) result.userMessage(getApplication()) else _klStatus.value.userMessage(getApplication())
                diagnostics.add(result.diagnosticMessage())
            } catch (e: Exception) {
                _klStatus.value = runCatching { secretStore.inspectOffMain() }.getOrDefault(_klStatus.value)
                val failure = KlStoreStatus(KlStoreStage.WRITE_FAILED, e.javaClass.simpleName)
                _keyMessage.value = failure.userMessage(getApplication())
                _status.value = failure.userMessage(getApplication())
                diagnostics.add(failure.diagnosticMessage())
            } finally {
                value.fill('\u0000')
            }
        }
    }

    suspend fun readKlForDisplay(): String? = withContext(Dispatchers.IO) {
        val chars = runCatching { secretStore.read() }.getOrNull() ?: return@withContext null
        try { String(chars) } finally { chars.fill('\u0000') }
    }

    fun removeKl() {
        viewModelScope.launch {
            try {
                cancelSync()
                secretStore.removeOffMain()
                _klStatus.value = secretStore.inspectOffMain()
                _keyMessage.value = getApplication<Application>().ls(R.string.vm_kl_removed)
                _status.value = getApplication<Application>().ls(R.string.vm_kl_removed_status)
                diagnostics.add("KL: etap=REMOVED")
            } catch (e: Exception) {
                _klStatus.value = runCatching { secretStore.inspectOffMain() }.getOrDefault(_klStatus.value)
                _keyMessage.value = getApplication<Application>().ls(R.string.vm_kl_remove_failed, e.javaClass.simpleName)
                diagnostics.add("KL: stage=REMOVE_FAILED; exception=${e.javaClass.simpleName}")
            }
        }
    }

    fun clearKeyMessage() { _keyMessage.value = null }

    fun refreshHealthStatus() {
        viewModelScope.launch {
            when (healthConnect.sdkStatus) {
                HealthConnectClient.SDK_AVAILABLE -> {
                    val granted = runCatching { healthConnect.grantedPermissions() }.getOrDefault(emptySet())
                    val allowed = granted.intersect(healthPermissions)
                    val readAllowed = granted.intersect(healthReadPermissions)
                    _healthPermissionsConfigured.value = HealthConnectProgress.writeAccessGranted(granted, healthPermissions)
                    _healthStatus.value = getApplication<Application>().ls(R.string.hc_status_available, allowed.size, healthPermissions.size, readAllowed.size, healthReadPermissions.size)
                }
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                    _healthPermissionsConfigured.value = false
                    _healthStatus.value = getApplication<Application>().ls(R.string.hc_status_update)
                }
                else -> {
                    _healthPermissionsConfigured.value = false
                    _healthStatus.value = getApplication<Application>().ls(R.string.hc_status_unavailable)
                }
            }
        }
    }

    fun exportPending() {
        viewModelScope.launch {
            repository.requeueAutomaticallySkipped()
            val pending = repository.pendingForExport()
            if (pending.isEmpty()) {
                _status.value = getApplication<Application>().ls(R.string.vm_export_nothing)
                return@launch
            }
            // Same exporter, same mutex and same eligibility re-check as the background worker.
            val outcome = exportService.export(pending, verifyReadback = true)
            if (outcome.exportedValues > 0) diagnostics.add("Health Connect: saved ${outcome.exportedValues} supported values.")
            if (outcome.errors > 0) diagnostics.add("Health Connect: failed to export ${outcome.errors} measurements.")
            if (outcome.waitingForPermissions > 0) diagnostics.add("Health Connect: ${outcome.waitingForPermissions} measurements are waiting for missing permissions.")
            diagnostics.add(
                "Health Connect manual: analyzed=${outcome.analyzedMeasurements}; params=${outcome.parametersDetected}; " +
                    "prepared=${outcome.recordsPrepared}; saved=${outcome.exportedValues}; " +
                    "skipped_missing_permission=${outcome.recordsSkippedByPermission}; " +
                    "missing_types=${outcome.missingPermissionTypes.sorted().joinToString(",").ifEmpty { "none" }}; " +
                    "invalid_values=${outcome.invalidRecordTypes.sorted().joinToString(",").ifEmpty { "none" }}; " +
                    "readback=${outcome.readbackConfirmed}/${outcome.readbackSampled}" +
                    (if (outcome.readbackUnavailable) "; readback_unavailable=true." else "."),
            )
            _status.value = exportMessage(outcome)
        }
    }

    private fun exportMessage(outcome: ExportOutcome): String = when {
        outcome.healthConnectUnavailable -> getApplication<Application>().ls(R.string.vm_export_hc_unavailable)
        outcome.permissionsUnreadable -> getApplication<Application>().ls(R.string.vm_export_perm_unreadable)
        outcome.errors > 0 -> getApplication<Application>().ls(R.string.vm_export_partial_errors)
        outcome.waitingForPermissions > 0 -> getApplication<Application>().ls(R.string.vm_export_partial_perms)
        outcome.readbackUnavailable -> getApplication<Application>().ls(R.string.vm_export_readback_unavailable, outcome.exportedValues)
        outcome.readbackSampled > 0 -> getApplication<Application>().ls(
            R.string.vm_export_readback,
            outcome.exportedValues,
            outcome.readbackConfirmed,
            outcome.readbackSampled,
        )
        outcome.exportedValues > 0 -> getApplication<Application>().ls(R.string.vm_export_done, outcome.exportedValues)
        outcome.ineligible > 0 -> getApplication<Application>().ls(R.string.vm_export_skipped)
        else -> getApplication<Application>().ls(R.string.vm_export_unsupported)
    }

    fun retryExports() {
        viewModelScope.launch {
            repository.retryFailedExports()
            exportPending()
        }
    }

    /**
     * Explicit, idempotent backfill for measurements exported by an older record mapping. Only rows written by an
     * older mapping generation are requeued; the subsequent export uses stable ids, so already written records are
     * updated rather than duplicated.
     */
    fun exportHistorical() {
        viewModelScope.launch {
            val queued = repository.requeueHistoricalExports()
            diagnostics.add("Health Connect historical backfill: queued=$queued.")
            if (queued == 0) {
                _status.value = getApplication<Application>().ls(R.string.vm_export_historical_none)
                return@launch
            }
            exportPending()
        }
    }

    fun deleteLocalHistory() {
        viewModelScope.launch {
            repository.deleteLocalHistory()
            diagnostics.add("Data: the user deleted the local measurement history.")
            _status.value = getApplication<Application>().ls(R.string.vm_history_deleted)
        }
    }

    fun deleteMeasurements(measurements: List<MeasurementEntity>) {
        viewModelScope.launch {
            val deleted = repository.deleteMeasurements(pl.local.withingsbridge.data.MeasurementDeletion.idsFor(measurements))
            diagnostics.add("Data: the user deleted $deleted local measurement records from history.")
            _status.value = getApplication<Application>().ls(R.string.vm_measurement_deleted, deleted)
        }
    }

    internal fun exportPortableBackup(uri: Uri, password: CharArray, includeKl: Boolean) {
        viewModelScope.launch {
            try {
                val summary = portableBackup.export(uri, password, includeKl)
                diagnostics.add(
                    "Backup: encrypted full backup exported; measurements=${summary.measurements}; " +
                        "deleted_markers=${summary.deletedMeasurementMarkers}; profiles=${summary.profiles}; kl_included=${summary.includesKl}."
                )
                _status.value = getApplication<Application>().ls(R.string.vm_portable_backup_export_done)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                diagnostics.add("Backup: export failed; exception=${e.javaClass.simpleName}.")
                _status.value = getApplication<Application>().ls(R.string.vm_portable_backup_failed, e.javaClass.simpleName)
            } finally {
                password.fill('\u0000')
            }
        }
    }

    internal fun importPortableBackup(
        uri: Uri,
        password: CharArray,
        mode: ConfigurationImportMode,
        restoreConfiguration: Boolean,
        restoreMeasurements: Boolean,
        restoreKl: Boolean,
    ) {
        viewModelScope.launch {
            try {
                val summary = portableBackup.import(
                    uri = uri,
                    password = password,
                    mode = mode,
                    restoreConfiguration = restoreConfiguration,
                    restoreMeasurements = restoreMeasurements,
                    restoreKl = restoreKl,
                )
                summary.configuration?.let {
                    _configurationImportVersion.value += 1
                    _activityMappings.value = healthActivityPreferences.mappings()
                    _activityLegacyProfile.value = healthActivityPreferences.legacyDeviceProfile()
                    _autoExportSettings.value = autoExportSettingsStore.read()
                    if (_autoExportSettings.value.enabled) {
                        AutomaticExportScheduler.scheduleEnabledProfiles(getApplication<Application>())
                    }
                }
                if (summary.klRestored) _klStatus.value = secretStore.inspectOffMain()
                diagnostics.add(
                    "Backup: encrypted backup restored; measurements_added=${summary.measurementsAdded}; " +
                        "measurements_in_backup=${summary.measurementsInBackup}; kl_restored=${summary.klRestored}."
                )
                _status.value = getApplication<Application>().ls(
                    R.string.vm_portable_backup_import_done,
                    summary.measurementsAdded,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                diagnostics.add("Backup: import failed; exception=${e.javaClass.simpleName}.")
                _status.value = getApplication<Application>().ls(R.string.vm_portable_backup_failed, e.javaClass.simpleName)
            } finally {
                password.fill('\u0000')
            }
        }
    }

    internal fun importConfiguration(uri: Uri, mode: ConfigurationImportMode) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val content = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Could not open the selected configuration backup.")
                    configurationBackup.importBackup(content, mode)
                }
            }
            result.onSuccess { summary ->
                _configurationImportVersion.value += 1
                _activityMappings.value = healthActivityPreferences.mappings()
                _activityLegacyProfile.value = healthActivityPreferences.legacyDeviceProfile()
                _autoExportSettings.value = autoExportSettingsStore.read()
                if (_autoExportSettings.value.enabled) {
                    AutomaticExportScheduler.scheduleEnabledProfiles(getApplication<Application>())
                }
                diagnostics.add("Data: configuration ${mode.name.lowercase()} completed; profiles=${summary.profiles}; WPP mappings=${summary.wppMappings}; height changes=${summary.heightChanges}; activity mappings=${summary.activityMappings}; measurements and KL untouched.")
                _status.value = getApplication<Application>().ls(
                    R.string.vm_config_import_done,
                    summary.profiles,
                    summary.wppMappings,
                    summary.activityMappings,
                )
            }.onFailure { error ->
                diagnostics.add("Data: configuration import failed; exception=${error.javaClass.simpleName}.")
                _status.value = getApplication<Application>().ls(R.string.vm_config_import_failed, error.javaClass.simpleName)
            }
        }
    }

    fun importMeasurementData(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val content = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: error("Could not open the selected measurement file.")
                    val records = if (content.trimStart().startsWith("{")) {
                        MeasurementJson.decode(content)
                    } else {
                        MeasurementCsv.decode(content)
                    }
                    repository.importMeasurements(records)
                }
            }
            result.onSuccess { inserted ->
                diagnostics.add("Data: imported portable measurement rows; inserted=$inserted; local-only records.")
                _status.value = getApplication<Application>().ls(R.string.vm_measurement_import_done, inserted)
            }.onFailure { error ->
                diagnostics.add("Data: measurement import failed; exception=${error.javaClass.simpleName}.")
                _status.value = getApplication<Application>().ls(R.string.vm_measurement_import_failed, error.javaClass.simpleName)
            }
        }
    }

    internal fun exportMeasurementData(uri: Uri, format: MeasurementExportFormat, profileName: String?) {
        viewModelScope.launch {
            val selectedRecords = measurements.value.filter { record ->
                profileName.isNullOrBlank() || record.manualProfile.equals(profileName, ignoreCase = true)
            }
            val profileSnapshot = profiles.value
            val heightSnapshot = heightHistory.value
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val exportRows = MeasurementHistoryGrouper.group(selectedRecords).map { group ->
                        val assignedProfile = group.primary.manualProfile
                        val profile = assignedProfile?.let { name ->
                            profileSnapshot.firstOrNull { it.name.equals(name, ignoreCase = true) }
                        }
                        val profileHeights = if (assignedProfile == null) emptyList() else {
                            heightSnapshot.filter { it.profileName.equals(assignedProfile, ignoreCase = true) }
                        }
                        val details = MeasurementDetails.rows(group.records) { atMillis ->
                            ProfileHeightTimeline.heightAt(profileHeights, profile?.heightCm, atMillis)
                        }.associateBy { it.metric }
                        fun value(metric: DetailMetric): Double? = details[metric]?.value
                        fun source(metric: DetailMetric): String? = details[metric]?.source?.name?.lowercase()

                        MeasurementExportRecord(
                            measuredAtUtc = java.time.Instant.ofEpochMilli(group.measuredAtMillis).toString(),
                            timestampEstimated = group.records.any { it.timestampEstimated },
                            profile = assignedProfile,
                            weightKg = value(DetailMetric.WEIGHT),
                            fatMassKg = value(DetailMetric.FAT_MASS),
                            bodyFatPercent = value(DetailMetric.BODY_FAT),
                            bodyFatPercentSource = source(DetailMetric.BODY_FAT),
                            leanMassKg = value(DetailMetric.LEAN),
                            leanMassSource = source(DetailMetric.LEAN),
                            muscleMassKg = value(DetailMetric.MUSCLE),
                            boneMassKg = value(DetailMetric.BONE),
                            waterMassKg = value(DetailMetric.WATER),
                            bmi = value(DetailMetric.BMI),
                            bmiSource = source(DetailMetric.BMI),
                            visceralFatIndex = value(DetailMetric.VISCERAL_FAT),
                            vascularAgeYears = value(DetailMetric.VASCULAR_AGE),
                            bmrKcalPerDay = value(DetailMetric.BMR),
                            metabolicAgeYears = value(DetailMetric.METABOLIC_AGE),
                            heartRateBpm = value(DetailMetric.HEART_RATE),
                        )
                    }
                    val content = when (format) {
                        MeasurementExportFormat.CSV -> MeasurementCsv.encode(exportRows)
                        MeasurementExportFormat.JSON -> MeasurementJson.encode(exportRows)
                    }
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(content)
                    } ?: error(getApplication<Application>().ls(R.string.vm_csv_cannot_open))
                    exportRows.size
                }
            }
            result.onSuccess { rows ->
                diagnostics.add("Data: exported $rows measurement groups as ${format.name}; no protocol or sync metadata included.")
                _status.value = getApplication<Application>().ls(R.string.vm_measurement_export_done, rows, format.name)
            }.onFailure { error ->
                diagnostics.add("Data: measurement export failed; exception=${error.javaClass.simpleName}.")
                _status.value = getApplication<Application>().ls(R.string.vm_measurement_export_failed, error.javaClass.simpleName)
            }
        }
    }


    /** Refreshes activity permission state used to offer per-type and just-in-time history access. */
    fun refreshActivityPermissionState() {
        viewModelScope.launch {
            _activityPermissionState.value = activityPermissionStateForDiagnostics()
        }
    }

    /**
     * Reads the permission state and journals a failed read instead of silently substituting an empty set.
     * Cancellation is rethrown so a cancelled screen load is never reported as a permission failure.
     */
    private suspend fun activityPermissionStateForDiagnostics(): ActivityPermissionState = try {
        healthActivity.permissionState { failure ->
            ActivityScanDiagnostics.lines(failure).forEach(diagnostics::add)
        }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        ActivityScanDiagnostics.lines(
            activityScanFailure(
                stage = ActivityScanStage.PERMISSIONS,
                method = "HealthActivityBridge.permissionState",
                recordType = null,
                error = error,
                environment = ActivityScanEnvironment(),
            ),
        ).forEach(diagnostics::add)
        unreadActivityPermissionState()
    }

    /** Refreshes only source types whose read permission is granted, preserving unscanned sources and mappings. */
    fun refreshActivitySources() {
        if (healthActivity.sdkStatus != HealthConnectClient.SDK_AVAILABLE) {
            _activitySourceMessage.value = getApplication<Application>().ls(R.string.activity_status_unavailable)
            return
        }
        viewModelScope.launch {
            _activitySourceLoading.value = true
            try {
                val permissionState = activityPermissionStateForDiagnostics()
                _activityPermissionState.value = permissionState
                val scannedTypes = HealthActivityPolicy.readableRecordTypes(permissionState.granted)
                if (scannedTypes.isEmpty()) {
                    _activitySourceMessage.value = getApplication<Application>().ls(
                        activityPermissionMessageRes(activityPermissionNotice(permissionState)),
                    )
                    return@launch
                }
                val scan = healthActivity.discoverSources(scannedTypes)
                val outcome = applyActivityScan(previous = _activitySources.value, scan = scan)
                _activitySources.value = outcome.sources
                _activitySourcesScanned.value = true
                _activityScannedTypes.value = scan.successfullyScannedTypes
                val scannedAt = System.currentTimeMillis()
                healthActivityPreferences.setLastSourceScanMillis(scannedAt)
                _activityLastSourceScanAtMillis.value = scannedAt
                scan.failures.forEach { failure ->
                    ActivityScanDiagnostics.lines(failure).forEach(diagnostics::add)
                }
                val failedStep = scan.failures.firstOrNull()?.exceptionClass?.substringAfterLast('.') ?: "?"
                _activitySourceMessage.value = when (outcome.status) {
                    ActivityScanStatus.FULL_SUCCESS -> getApplication<Application>().ls(
                        R.string.activity_sources_loaded,
                        _activitySources.value.size,
                    )
                    ActivityScanStatus.PARTIAL_TYPES -> getApplication<Application>().ls(
                        R.string.activity_sources_loaded_partial,
                        _activitySources.value.size,
                    )
                    ActivityScanStatus.PARTIAL_WITH_ERROR -> getApplication<Application>().ls(
                        R.string.activity_sources_partial_error,
                        _activitySources.value.size,
                        failedStep,
                    )
                    ActivityScanStatus.TOTAL_FAILURE -> getApplication<Application>().ls(
                        R.string.activity_sources_error,
                        failedStep,
                    )
                    ActivityScanStatus.NOTHING_AVAILABLE -> getApplication<Application>().ls(R.string.activity_sources_none)
                }
                diagnostics.add(
                    "Health Connect activity: source scan completed; status=${outcome.status.name}; " +
                        "selected_types=${scannedTypes.size}; read_types=${scan.successfullyScannedTypes.size}; " +
                        "sources=${_activitySources.value.size}; failed_steps=${scan.failures.size}; " +
                        "no activity values logged.",
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (e: Exception) {
                _activitySourceMessage.value = getApplication<Application>().ls(R.string.activity_sources_error, e.javaClass.simpleName)
                diagnostics.add("Health Connect activity: source scan failed; exception=${e.javaClass.simpleName}.")
            } finally {
                _activitySourceLoading.value = false
            }
        }
    }

    /** Stores exactly one explicit source/type choice; an invalid or archived profile clears rather than guesses. */
    internal fun setActivitySourceProfile(sourceKey: String, recordType: ActivityRecordType, profileName: String?) {
        val resolved = HealthActivityPolicy.mappedProfile(profileName, activeProfiles.value)
        healthActivityPreferences.assignMapping(sourceKey, recordType, resolved)
        _activityMappings.value = healthActivityPreferences.mappings()
        _activitySummary.value = null
        _activitySummaryProfile.value = null
        _activityMessage.value = getApplication<Application>().ls(R.string.activity_mapping_changed)
        diagnostics.add("Health Connect activity: source mapping changed; measurements and exports untouched.")
    }

    fun clearActivityMappings() {
        healthActivityPreferences.clearMappings()
        _activityMappings.value = emptyList()
        _activitySummary.value = null
        _activitySummaryProfile.value = null
        _activityMessage.value = getApplication<Application>().ls(R.string.activity_mappings_cleared)
        diagnostics.add("Health Connect activity: all source mappings cleared; measurements and exports untouched.")
    }

    fun clearActivityLegacyProfile() {
        healthActivityPreferences.clearLegacyDeviceProfile()
        _activityLegacyProfile.value = null
        diagnostics.add("Health Connect activity: legacy device-wide choice dismissed; it was never applied globally.")
    }

    /** Reads only the selected profile's explicitly mapped sources, or the unassigned source view. */
    fun readActivitySummary(days: Int, selectedProfileName: String?) {
        val window = ActivityWindow.fromDays(days)
        if (healthActivity.sdkStatus != HealthConnectClient.SDK_AVAILABLE) {
            _activityMessage.value = getApplication<Application>().ls(R.string.activity_status_unavailable)
            return
        }
        viewModelScope.launch {
            _activityLoading.value = true
            _activitySummary.value = null
            _activitySummaryProfile.value = null
            try {
                val active = activeProfiles.value
                val sources = _activitySources.value
                if (sources.isEmpty()) {
                    _activitySummary.value = null
                    _activityMessage.value = getApplication<Application>().ls(R.string.activity_status_refresh_sources)
                    return@launch
                }
                val selectedProfile = selectedProfileName?.let { HealthActivityPolicy.mappedProfile(it, active) }
                if (selectedProfileName != null && selectedProfile == null) {
                    _activitySummary.value = null
                    _activityMessage.value = getApplication<Application>().ls(R.string.activity_status_profile_unavailable)
                    return@launch
                }
                val sourceByKey = sources.associateBy { it.key }
                val mappings = _activityMappings.value
                val activeAssignments = mappings.mapNotNull { mapping ->
                    val source = sourceByKey[mapping.sourceKey] ?: return@mapNotNull null
                    val mapped = HealthActivityPolicy.mappedProfile(mapping.profileName, active) ?: return@mapNotNull null
                    if (mapping.recordType !in source.recordTypes || source.filterablePackage == null) return@mapNotNull null
                    Triple(mapping.sourceKey, mapping.recordType, mapped)
                }
                val stepPackages = mutableSetOf<String>()
                val exercisePackages = mutableSetOf<String>()
                if (selectedProfile != null) {
                    activeAssignments.filter { it.third == selectedProfile }.forEach { (key, type, _) ->
                        val packageName = sourceByKey[key]?.filterablePackage ?: return@forEach
                        if (type == ActivityRecordType.STEPS) stepPackages += packageName else exercisePackages += packageName
                    }
                } else {
                    val assigned = activeAssignments.mapTo(mutableSetOf()) { (key, type, _) -> key to type }
                    sources.forEach { source ->
                        val packageName = source.filterablePackage ?: return@forEach
                        source.recordTypes.forEach { type ->
                            if ((source.key to type) !in assigned) {
                                if (type == ActivityRecordType.STEPS) stepPackages += packageName else exercisePackages += packageName
                            }
                        }
                    }
                }
                if (stepPackages.isEmpty() && exercisePackages.isEmpty()) {
                    _activitySummary.value = null
                    _activityMessage.value = getApplication<Application>().ls(
                        if (selectedProfile == null) R.string.activity_status_no_unassigned else R.string.activity_status_no_source,
                    )
                    return@launch
                }
                val permissionState = activityPermissionStateForDiagnostics()
                _activityPermissionState.value = permissionState
                val permittedSteps = if (permissionState.stepsGranted) stepPackages else emptySet()
                val permittedExercise = if (permissionState.exerciseGranted) exercisePackages else emptySet()
                if (permittedSteps.isEmpty() && permittedExercise.isEmpty()) {
                    _activitySummary.value = null
                    _activityMessage.value = getApplication<Application>().ls(
                        activityPermissionMessageRes(activityPermissionNotice(permissionState)),
                    )
                    return@launch
                }
                val readTypes = buildSet {
                    if (permittedSteps.isNotEmpty()) add(ActivityRecordType.STEPS)
                    if (permittedExercise.isNotEmpty()) add(ActivityRecordType.EXERCISE_SESSION)
                }
                if (!HealthActivityPolicy.windowReadable(window, permissionState.historyFeatureAvailable)) {
                    _activitySummary.value = null
                    _activityMessage.value = getApplication<Application>().ls(R.string.activity_status_history_unavailable)
                    return@launch
                }
                if (HealthActivityPolicy.historyPermissionRequired(
                        window,
                        readTypes,
                        permissionState.historyFeatureAvailable,
                    ) && !permissionState.historyGranted
                ) {
                    _activitySummary.value = null
                    _activityMessage.value = getApplication<Application>().ls(R.string.activity_status_history_permission)
                    return@launch
                }
                _activitySummary.value = healthActivity.readSummary(window, permittedSteps, permittedExercise)
                _activitySummaryProfile.value = selectedProfile
                _activityMessage.value = getApplication<Application>().ls(R.string.activity_status_loaded)
            } catch (e: Exception) {
                _activityMessage.value = getApplication<Application>().ls(R.string.activity_status_error, e.javaClass.simpleName)
                diagnostics.add("Health Connect activity: read failed; exception=${e.javaClass.simpleName}.")
            } finally {
                _activityLoading.value = false
            }
        }
    }

    /** Prefer an explicit Settings scan; otherwise reuse the private STEPS-only discovery without changing Settings. */
    private fun availableStepSources(): List<ActivitySource> {
        val configured = _activitySources.value.filter { ActivityRecordType.STEPS in it.recordTypes }
        return configured.ifEmpty { stepDiscoveredSources.filter { ActivityRecordType.STEPS in it.recordTypes } }
    }

    /**
     * Discovers STEPS sources from aggregates when the session has no source metadata yet, so a persisted mapping
     * remains usable after restart without reading all step records. Failures stay local to this optional context.
     */
    private suspend fun ensureStepSourcesDiscovered() = stepSourceDiscoveryMutex.withLock {
        if (stepSourceDiscoveryAttempted || availableStepSources().isNotEmpty()) return@withLock
        val scan = healthActivity.discoverSources(setOf(ActivityRecordType.STEPS))
        val outcome = applyActivityScan(previous = stepDiscoveredSources, scan = scan)
        stepDiscoveredSources = outcome.sources.filter { ActivityRecordType.STEPS in it.recordTypes }
        scan.failures.forEach { failure ->
            ActivityScanDiagnostics.lines(failure).forEach(diagnostics::add)
        }
        if (ActivityRecordType.STEPS in scan.successfullyScannedTypes && stepDiscoveredSources.isNotEmpty()) {
            stepSourceDiscoveryAttempted = true
        }
    }

    /**
     * Reads today's steps for exactly the selected profile's explicit STEPS source, or shows each unassigned source
     * separately. One aggregate request per source keeps writers isolated; no value is inferred from a name or device.
     */
    fun refreshTodaySteps(selectedProfileName: String?) {
        if (healthActivity.sdkStatus != HealthConnectClient.SDK_AVAILABLE) {
            _todaySteps.value = ActivityStepsUiState(status = ActivityStepsStatus.UNAVAILABLE)
            return
        }
        todayStepsJob?.cancel()
        todayStepsJob = viewModelScope.launch {
            _todaySteps.value = ActivityStepsUiState(status = ActivityStepsStatus.LOADING)
            try {
                val permissionState = activityPermissionStateForDiagnostics()
                _activityPermissionState.value = permissionState
                if (permissionState.grantedReadFailed) {
                    _todaySteps.value = ActivityStepsUiState(status = ActivityStepsStatus.PERMISSION_READ_FAILED)
                    return@launch
                }
                if (!permissionState.stepsGranted) {
                    _todaySteps.value = ActivityStepsUiState(status = ActivityStepsStatus.NO_PERMISSION)
                    return@launch
                }
                ensureStepSourcesDiscovered()
                val selected = ActivityStepsPolicy.selectSources(
                    sources = availableStepSources(),
                    mappings = _activityMappings.value,
                    profiles = activeProfiles.value,
                    profileName = selectedProfileName,
                )
                if (selected.isEmpty()) {
                    _todaySteps.value = ActivityStepsUiState(status = ActivityStepsStatus.NO_SOURCE)
                    return@launch
                }
                val nowMillis = System.currentTimeMillis()
                val zone = java.time.ZoneId.systemDefault()
                val (startMillis, endMillis) = ActivityStepsPolicy.localDayRangeToNow(nowMillis, zone)
                val results = selected.map { source ->
                    try {
                        ActivityStepSourceState(
                            source = source,
                            todaySteps = healthActivity.readStepTotal(source.packageName, startMillis, endMillis),
                            readAtMillis = nowMillis,
                        )
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Exception) {
                        diagnostics.add("Health Connect steps: today read failed for one selected source; exception=${error.javaClass.simpleName}.")
                        ActivityStepSourceState(
                            source = source,
                            readFailed = true,
                            readAtMillis = nowMillis,
                        )
                    }
                }
                _todaySteps.value = ActivityStepsUiState(
                    status = if (results.all { it.readFailed }) ActivityStepsStatus.ERROR else ActivityStepsStatus.CONTENT,
                    sources = results,
                    readAtMillis = nowMillis,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _todaySteps.value = ActivityStepsUiState(
                    status = ActivityStepsStatus.ERROR,
                    message = error.javaClass.simpleName,
                )
                diagnostics.add("Health Connect steps: today read failed; exception=${error.javaClass.simpleName}.")
            }
        }
    }

    /** Reads daily totals for the steps chart. The 90-day window keeps the existing history-permission rule. */
    fun refreshTrendSteps(selectedProfileName: String?, days: Int) {
        val window = ActivityWindow.fromDays(days.coerceIn(1, 90))
        if (healthActivity.sdkStatus != HealthConnectClient.SDK_AVAILABLE) {
            _trendSteps.value = ActivityStepsUiState(status = ActivityStepsStatus.UNAVAILABLE)
            return
        }
        trendStepsJob?.cancel()
        trendStepsJob = viewModelScope.launch {
            _trendSteps.value = ActivityStepsUiState(status = ActivityStepsStatus.LOADING)
            try {
                val permissionState = activityPermissionStateForDiagnostics()
                _activityPermissionState.value = permissionState
                if (permissionState.grantedReadFailed) {
                    _trendSteps.value = ActivityStepsUiState(status = ActivityStepsStatus.PERMISSION_READ_FAILED)
                    return@launch
                }
                if (!permissionState.stepsGranted) {
                    _trendSteps.value = ActivityStepsUiState(status = ActivityStepsStatus.NO_PERMISSION)
                    return@launch
                }
                ensureStepSourcesDiscovered()
                val selected = ActivityStepsPolicy.selectSources(
                    sources = availableStepSources(),
                    mappings = _activityMappings.value,
                    profiles = activeProfiles.value,
                    profileName = selectedProfileName,
                )
                if (selected.isEmpty()) {
                    _trendSteps.value = ActivityStepsUiState(status = ActivityStepsStatus.NO_SOURCE)
                    return@launch
                }
                if (window.needsHistoryPermission && !permissionState.historyFeatureAvailable) {
                    _trendSteps.value = ActivityStepsUiState(status = ActivityStepsStatus.HISTORY_UNAVAILABLE)
                    return@launch
                }
                if (window.needsHistoryPermission && !permissionState.historyGranted) {
                    _trendSteps.value = ActivityStepsUiState(status = ActivityStepsStatus.HISTORY_PERMISSION)
                    return@launch
                }
                val nowMillis = System.currentTimeMillis()
                val zone = java.time.ZoneId.systemDefault()
                val today = ActivityStepsPolicy.localToday(nowMillis, zone)
                val (startDate, endDateExclusive) = ActivityStepsPolicy.lastDaysRange(today, days.coerceIn(1, 90))
                val results = selected.map { source ->
                    try {
                        val read = healthActivity.readStepDays(
                            packageName = source.packageName,
                            startDate = startDate,
                            endMillis = nowMillis,
                            zone = zone,
                        )
                        ActivityStepSourceState(
                            source = source,
                            days = ActivityStepsPolicy.fillDays(read, startDate, endDateExclusive),
                            readAtMillis = nowMillis,
                        )
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Exception) {
                        diagnostics.add("Health Connect steps: daily read failed for one selected source; exception=${error.javaClass.simpleName}.")
                        ActivityStepSourceState(
                            source = source,
                            days = ActivityStepsPolicy.fillDays(emptyList(), startDate, endDateExclusive),
                            readFailed = true,
                            readAtMillis = nowMillis,
                        )
                    }
                }
                _trendSteps.value = ActivityStepsUiState(
                    status = if (results.all { it.readFailed }) ActivityStepsStatus.ERROR else ActivityStepsStatus.CONTENT,
                    sources = results,
                    readAtMillis = nowMillis,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _trendSteps.value = ActivityStepsUiState(
                    status = ActivityStepsStatus.ERROR,
                    message = error.javaClass.simpleName,
                )
                diagnostics.add("Health Connect steps: daily read failed; exception=${error.javaClass.simpleName}.")
            }
        }
    }

    fun verifyHealthReadback() {
        viewModelScope.launch {
            if (healthConnect.sdkStatus != HealthConnectClient.SDK_AVAILABLE) {
                _healthReadback.value = mapOf("Health Connect" to "unavailable")
                return@launch
            }
            val sample = measurements.value.firstOrNull { it.exportStatus == "WYEKSPORTOWANO" }
                ?: measurements.value.firstOrNull()
            if (sample == null) {
                _healthReadback.value = mapOf("Health Connect" to "no local measurement to check")
                return@launch
            }
            val granted = runCatching { healthConnect.grantedPermissions() }.getOrDefault(emptySet())
            val result = runCatching { healthConnect.readBack(sample, granted) }.getOrElse { error ->
                _healthReadback.value = mapOf("Health Connect" to "error: ${error.javaClass.simpleName}")
                diagnostics.add("Health Connect readback: stage=FAILED; exception=${error.javaClass.simpleName}.")
                return@launch
            }
            _healthReadback.value = result.byType
            result.byType.forEach { (type, status) -> diagnostics.add("Health Connect readback: $type=$status.") }
        }
    }

    fun assignProfile(measurement: MeasurementEntity, profile: String?, exportApproved: Boolean) {
        assignProfiles(listOf(measurement), profile, exportApproved)
    }

    fun assignProfiles(measurements: List<MeasurementEntity>, profile: String?, exportApproved: Boolean?) {
        viewModelScope.launch {
            repository.assignProfiles(measurements.map { it.id }, profile, exportApproved)
            diagnostics.add(if (profile.isNullOrBlank()) "History: removed the profile assignment from ${measurements.size} records." else "History: assigned ${measurements.size} records to the profile manually.")
            _status.value = if (profile.isNullOrBlank()) getApplication<Application>().ls(R.string.vm_assign_removed) else getApplication<Application>().ls(R.string.vm_assign_saved, measurements.size)
        }
    }

    fun mapWppUser(sourceUserId: Long, profile: String, applyToExisting: Boolean, allowMove: Boolean = false) {
        viewModelScope.launch {
            val result = repository.mapSourceUser(sourceUserId, profile, applyToExisting, allowMove)
            when (result.status) {
                pl.local.withingsbridge.data.ProfileMappingStatus.SAVED -> {
                    diagnostics.add("WPP profile mapping: saved=true; existing_records_updated=${result.existingRecordsUpdated}; moved=$allowMove; applied_to_existing=$applyToExisting.")
                    _status.value = if (applyToExisting) {
                        getApplication<Application>().ls(R.string.vm_map_saved_applied, result.existingRecordsUpdated)
                    } else getApplication<Application>().ls(R.string.vm_map_saved_future)
                }
                pl.local.withingsbridge.data.ProfileMappingStatus.MOVE_CONFIRMATION_REQUIRED ->
                    _status.value = getApplication<Application>().ls(R.string.vm_map_conflict)
                pl.local.withingsbridge.data.ProfileMappingStatus.PROFILE_ARCHIVED ->
                    _status.value = getApplication<Application>().ls(R.string.vm_map_pick_profile)
            }
        }
    }

    fun saveProfile(oldName: String?, name: String) {
        viewModelScope.launch {
            val result = repository.saveProfile(oldName, name)
            _status.value = when (result) {
                pl.local.withingsbridge.data.ProfileSaveStatus.SAVED -> getApplication<Application>().ls(R.string.vm_profile_saved)
                pl.local.withingsbridge.data.ProfileSaveStatus.NAME_ALREADY_EXISTS -> getApplication<Application>().ls(R.string.vm_profile_exists)
                pl.local.withingsbridge.data.ProfileSaveStatus.PROFILE_NOT_FOUND -> getApplication<Application>().ls(R.string.vm_profile_gone)
                pl.local.withingsbridge.data.ProfileSaveStatus.INVALID_NAME -> getApplication<Application>().ls(R.string.vm_profile_enter_name)
            }
            if (result == pl.local.withingsbridge.data.ProfileSaveStatus.SAVED && oldName != null) {
                healthActivityPreferences.renameProfile(oldName, name.trim())
                _activityMappings.value = healthActivityPreferences.mappings()
                _activityLegacyProfile.value = healthActivityPreferences.legacyDeviceProfile()
            }
        }
    }

    fun setProfileExportConsent(profile: String, consent: Boolean) {
        viewModelScope.launch {
            repository.setProfileExportOptions(profile, consent = consent, automatic = null)
            diagnostics.add("Profile export consent: updated=$consent.")
            if (_autoExportSettings.value.enabled && consent) AutomaticExportScheduler.scheduleEnabledProfiles(getApplication<Application>())
        }
    }

    fun setProfileAutoExport(profile: String, autoEnabled: Boolean) {
        viewModelScope.launch {
            repository.setProfileExportOptions(profile, consent = null, automatic = autoEnabled)
            diagnostics.add("Profile automatic export: updated=$autoEnabled.")
            if (_autoExportSettings.value.enabled && autoEnabled) AutomaticExportScheduler.scheduleEnabledProfiles(getApplication<Application>())
        }
    }

    fun setProfileHeight(profile: String, heightText: String) {
        val height = if (heightText.isBlank()) null else pl.local.withingsbridge.data.ProfileHeight.parse(heightText)
        if (heightText.isNotBlank() && height == null) {
            _status.value = getApplication<Application>().ls(R.string.vm_height_invalid)
            return
        }
        viewModelScope.launch {
            val saved = repository.setProfileHeight(profile, height)
            _status.value = if (saved) {
                if (height == null) getApplication<Application>().ls(R.string.vm_height_removed) else getApplication<Application>().ls(R.string.vm_height_saved)
            } else getApplication<Application>().ls(R.string.vm_height_failed)
        }
    }

    fun setProfileDemographics(profile: String, dateOfBirth: String, biologicalSex: String) {
        viewModelScope.launch {
            val saved = repository.setProfileDemographics(profile, dateOfBirth, biologicalSex)
            _status.value = getApplication<Application>().ls(
                if (saved) R.string.vm_demographics_saved else R.string.vm_demographics_invalid,
            )
        }
    }

    fun archiveProfile(profile: String) {
        viewModelScope.launch {
            val archived = repository.archiveProfile(profile)
            _status.value = if (archived) getApplication<Application>().ls(R.string.vm_profile_archived) else getApplication<Application>().ls(R.string.vm_profile_not_found)
        }
    }

    fun setWppCaptureEnabled(enabled: Boolean) {
        wppCaptureStore.setEnabled(enabled)
        _wppCaptureEnabled.value = enabled
        diagnostics.add("WPP diagnostic capture: user opt-in changed; enabled=$enabled.")
    }

    suspend fun exportWppCapture(uri: Uri, password: CharArray): WppCaptureExportResult = try {
        withContext(Dispatchers.IO) {
            val result = wppCaptureStore.exportEncrypted(uri, password)
            _wppCaptureAvailable.value = runCatching { wppCaptureStore.hasCapture }.getOrDefault(false)
            diagnostics.add("WPP diagnostic capture: explicit export completed; result=${result.name}.")
            result
        }
    } finally {
        password.fill('\u0000')
    }

    fun refreshWppCaptureAvailability() {
        viewModelScope.launch(Dispatchers.IO) {
            _wppCaptureAvailable.value = runCatching { wppCaptureStore.hasCapture }.getOrDefault(false)
        }
    }

    suspend fun diagnosticsText(): String = withContext(Dispatchers.IO) { diagnostics.copyableText() }

    suspend fun clearDiagnostics() = withContext(Dispatchers.IO) {
        // Only the diagnostic journal is cleared; measurements, Health Connect data and BLE configuration are untouched.
        diagnostics.clearAndAwait(Diagnostics.CLEARED_MARKER)
    }

    override fun onCleared() {
        ble?.dispose()
        manualToken?.let { SyncCoordinator.release(it) }
        manualToken = null
        super.onCleared()
    }
}

/**
 * The permission notice decides the message; a failed permission read must never reuse the text that tells the user
 * permissions are missing. Kept as a pure function so the mapping can be tested without the Android framework.
 */
internal fun activityPermissionMessageRes(notice: ActivityPermissionNotice): Int = when (notice) {
    ActivityPermissionNotice.PERMISSION_READ_FAILED -> R.string.activity_status_permission_read_failed
    ActivityPermissionNotice.PERMISSION_MISSING -> R.string.activity_status_permission
}
