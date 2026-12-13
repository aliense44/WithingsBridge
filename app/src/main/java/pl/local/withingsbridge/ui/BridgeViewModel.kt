package pl.local.withingsbridge.ui

import android.app.Application
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.local.withingsbridge.BuildConfig
import pl.local.withingsbridge.R
import pl.local.withingsbridge.ble.ScaleBleClient
import pl.local.withingsbridge.ble.AutoBleController
import pl.local.withingsbridge.ble.AutoBleSnapshot
import pl.local.withingsbridge.ble.AutoBleStateStore
import pl.local.withingsbridge.ble.SyncResult
import pl.local.withingsbridge.ble.BleScanSnapshot
import pl.local.withingsbridge.data.BridgeDatabase
import pl.local.withingsbridge.data.Diagnostics
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementCsv
import pl.local.withingsbridge.data.MeasurementRepository
import pl.local.withingsbridge.data.WppProfileMapping
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.health.HealthConnectBridge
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
    private val repository = MeasurementRepository(BridgeDatabase.get(application))
    private val healthConnect = HealthConnectBridge(application)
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
    val healthPermissions: Set<String> get() = healthConnect.permissions
    val healthReadPermissions: Set<String> get() = healthConnect.readPermissions
    val klStatus = _klStatus.asStateFlow()
    /** Typed, process-wide sync state shared with the automatic paths. */
    val syncState = SyncCoordinator.state

    private val _autoBle = MutableStateFlow(AutoBleStateStore(application).snapshot())
    val autoBle = _autoBle.asStateFlow()
    private val _autoExportSettings = MutableStateFlow(autoExportSettingsStore.read())
    val autoExportSettings = _autoExportSettings.asStateFlow()
    private val _healthReadback = MutableStateFlow<Map<String, String>>(emptyMap())
    val healthReadback = _healthReadback.asStateFlow()

    private val _status = MutableStateFlow("Gotowa do synchronizacji.")
    val status = _status.asStateFlow()
    private val lastSyncPreferences = application.getSharedPreferences("bridge_sync_status", android.content.Context.MODE_PRIVATE)
    private val _lastSyncAtMillis = MutableStateFlow(lastSyncPreferences.getLong("last_success_at", 0L).takeIf { it > 0L })
    val lastSyncAtMillis = _lastSyncAtMillis.asStateFlow()
    private val _healthStatus = MutableStateFlow("Sprawdzam Health Connect…")
    val healthStatus = _healthStatus.asStateFlow()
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
        onFinished = { _, _ ->
            SyncCoordinator.release(token)
            if (manualToken == token) manualToken = null
        },
        onResult = { result ->
            _lastSync.value = result
            val completedAt = System.currentTimeMillis()
            lastSyncPreferences.edit().putLong("last_success_at", completedAt).apply()
            _lastSyncAtMillis.value = completedAt
            if (autoExportSettingsStore.read().enabled) AutomaticExportScheduler.scheduleEnabledProfiles(getApplication<Application>())
        },
    )

    init {
        refreshHealthStatus()
        diagnostics.add("Aplikacja: wersja ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        diagnostics.add("Aplikacja gotowa; klucz KL nie jest wymagany do przeglądania lokalnych pomiarów.")
        viewModelScope.launch {
            _klStatus.value = secretStore.inspectOffMain()
            diagnostics.add(_klStatus.value.diagnosticMessage())
        }
    }

    private var startingSync = false

    fun startSync() {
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
                    _status.value = currentStatus.userMessage()
                    SyncCoordinator.publish(
                        token,
                        SyncPhase.FAILED,
                        if (currentStatus.stage == KlStoreStage.NOT_SAVED) SyncFailure.KL_MISSING else SyncFailure.KL_UNREADABLE,
                    )
                    SyncCoordinator.release(token)
                    manualToken = null
                    return@launch
                }
                // The client reports onFinished (which releases the lease) for every outcome, including early rejection.
                ble?.dispose()
                val client = createClient(token)
                ble = client
                client.startScan()
            } catch (e: Exception) {
                SyncCoordinator.publish(token, SyncPhase.FAILED, SyncFailure.GENERIC)
                SyncCoordinator.release(token)
                manualToken = null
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

    fun saveKl(value: CharArray) {
        viewModelScope.launch {
            try {
                val result = secretStore.saveOffMain(value)
                _klStatus.value = secretStore.inspectOffMain()
                _keyMessage.value = result.userMessage()
                _status.value = if (result.usable) result.userMessage() else _klStatus.value.userMessage()
                diagnostics.add(result.diagnosticMessage())
            } catch (e: Exception) {
                _klStatus.value = runCatching { secretStore.inspectOffMain() }.getOrDefault(_klStatus.value)
                val failure = KlStoreStatus(KlStoreStage.WRITE_FAILED, e.javaClass.simpleName)
                _keyMessage.value = failure.userMessage()
                _status.value = failure.userMessage()
                diagnostics.add(failure.diagnosticMessage())
            } finally {
                value.fill('\u0000')
            }
        }
    }

    fun removeKl() {
        viewModelScope.launch {
            try {
                cancelSync()
                secretStore.removeOffMain()
                _klStatus.value = secretStore.inspectOffMain()
                _keyMessage.value = "Usunięto zapisany KL i jego klucz Android Keystore."
                _status.value = "Klucz usunięty. Wprowadź go ponownie przed synchronizacją."
                diagnostics.add("KL: etap=REMOVED")
            } catch (e: Exception) {
                _klStatus.value = runCatching { secretStore.inspectOffMain() }.getOrDefault(_klStatus.value)
                _keyMessage.value = "Nie udało się usunąć KL (${e.javaClass.simpleName})."
                diagnostics.add("KL: etap=REMOVE_FAILED; wyjątek=${e.javaClass.simpleName}")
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
                    _healthStatus.value = "Dostępny; zapis ${allowed.size}/${healthPermissions.size}, odczyt diagnostyczny ${readAllowed.size}/${healthReadPermissions.size}. Brakujące zgody są raportowane per typ."
                }
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                    _healthStatus.value = "Zaktualizuj lub zainstaluj Health Connect w sklepie Google Play."
                else -> _healthStatus.value = "Health Connect nie jest dostępny na tym urządzeniu."
            }
        }
    }

    fun exportPending() {
        viewModelScope.launch {
            repository.requeueAutomaticallySkipped()
            val pending = repository.pendingForExport()
            if (pending.isEmpty()) {
                _status.value = "Nie ma pomiarów oczekujących na eksport."
                return@launch
            }
            // Same exporter, same mutex and same eligibility re-check as the background worker.
            val outcome = exportService.export(pending)
            if (outcome.exportedValues > 0) diagnostics.add("Health Connect: zapisano ${outcome.exportedValues} obsługiwanych wartości.")
            if (outcome.errors > 0) diagnostics.add("Health Connect: nie udało się wyeksportować ${outcome.errors} pomiarów.")
            if (outcome.waitingForPermissions > 0) diagnostics.add("Health Connect: ${outcome.waitingForPermissions} pomiarów czeka na brakujące uprawnienia.")
            _status.value = exportMessage(outcome)
        }
    }

    private fun exportMessage(outcome: ExportOutcome): String = when {
        outcome.healthConnectUnavailable -> "Health Connect nie jest dostępny. Pomiary pozostały zapisane lokalnie."
        outcome.permissionsUnreadable -> "Nie można odczytać uprawnień Health Connect. Spróbuj ponownie."
        outcome.errors > 0 -> "Eksport zakończony częściowo. Błędne rekordy można ponowić w ustawieniach."
        outcome.waitingForPermissions > 0 -> "Eksport częściowy. Uzupełnij brakujące uprawnienia i ponów eksport; dostępne typy zapisano."
        outcome.exportedValues > 0 -> "Eksport do Health Connect zakończony. Zapisano ${outcome.exportedValues} wartości."
        outcome.ineligible > 0 -> "Pominięto pomiary, które nie są już zatwierdzone do eksportu."
        else -> "Te pomiary nie zawierają typów obsługiwanych przez Health Connect. Zostały zachowane lokalnie."
    }

    fun retryExports() {
        viewModelScope.launch {
            repository.retryFailedExports()
            exportPending()
        }
    }

    fun deleteLocalHistory() {
        viewModelScope.launch {
            repository.deleteLocalHistory()
            diagnostics.add("Dane: użytkownik usunął lokalną historię pomiarów.")
            _status.value = "Usunięto lokalną historię. Profile, mapowania, KL i dane w Health Connect pozostały bez zmian."
        }
    }

    fun exportMeasurementsCsv(uri: Uri) {
        viewModelScope.launch {
            val snapshot = measurements.value
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val csv = MeasurementCsv.encode(snapshot)
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(csv) }
                        ?: error("Nie można otworzyć wybranego pliku.")
                    snapshot.size
                }
            }
            result.onSuccess { rows ->
                diagnostics.add("Dane: wyeksportowano $rows rekordów do pliku CSV.")
                _status.value = "Wyeksportowano $rows rekordów do wybranego pliku CSV."
            }.onFailure { error ->
                diagnostics.add("Dane: eksport CSV nie powiódł się; wyjątek=${error.javaClass.simpleName}.")
                _status.value = "Nie udało się wyeksportować CSV (${error.javaClass.simpleName})."
            }
        }
    }


    fun verifyHealthReadback() {
        viewModelScope.launch {
            if (healthConnect.sdkStatus != HealthConnectClient.SDK_AVAILABLE) {
                _healthReadback.value = mapOf("Health Connect" to "niedostępny")
                return@launch
            }
            val sample = measurements.value.firstOrNull { it.exportStatus == "WYEKSPORTOWANO" }
                ?: measurements.value.firstOrNull()
            if (sample == null) {
                _healthReadback.value = mapOf("Health Connect" to "brak lokalnego pomiaru do sprawdzenia")
                return@launch
            }
            val granted = runCatching { healthConnect.grantedPermissions() }.getOrDefault(emptySet())
            val result = runCatching { healthConnect.readBack(sample, granted) }.getOrElse { error ->
                _healthReadback.value = mapOf("Health Connect" to "błąd: ${error.javaClass.simpleName}")
                diagnostics.add("Health Connect readback: etap=FAILED; wyjątek=${error.javaClass.simpleName}.")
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
            diagnostics.add(if (profile.isNullOrBlank()) "Historia: usunięto przypisanie profilu z ${measurements.size} rekordów." else "Historia: przypisano ${measurements.size} rekordów do profilu ręcznie.")
            _status.value = if (profile.isNullOrBlank()) "Usunięto przypisanie profilu." else "Zapisano przypisanie profilu dla ${measurements.size} rekordów."
        }
    }

    fun mapWppUser(sourceUserId: Long, profile: String, applyToExisting: Boolean, allowMove: Boolean = false) {
        viewModelScope.launch {
            val result = repository.mapSourceUser(sourceUserId, profile, applyToExisting, allowMove)
            when (result.status) {
                pl.local.withingsbridge.data.ProfileMappingStatus.SAVED -> {
                    diagnostics.add("WPP profile mapping: saved=true; existing_records_updated=${result.existingRecordsUpdated}; moved=$allowMove; applied_to_existing=$applyToExisting.")
                    _status.value = if (applyToExisting) {
                        "Zapisano mapowanie i przypisano ${result.existingRecordsUpdated} nieprzypisanych pomiarów."
                    } else "Zapisano mapowanie dla kolejnych pomiarów; historia pozostała bez zmian."
                }
                pl.local.withingsbridge.data.ProfileMappingStatus.MOVE_CONFIRMATION_REQUIRED ->
                    _status.value = "To ID WPP jest już przypisane do innego profilu. Potwierdź przeniesienie."
                pl.local.withingsbridge.data.ProfileMappingStatus.PROFILE_ARCHIVED ->
                    _status.value = "Wybierz aktywny profil lokalny."
            }
        }
    }

    fun saveProfile(oldName: String?, name: String) {
        viewModelScope.launch {
            val result = repository.saveProfile(oldName, name)
            _status.value = when (result) {
                pl.local.withingsbridge.data.ProfileSaveStatus.SAVED -> "Zapisano profil."
                pl.local.withingsbridge.data.ProfileSaveStatus.NAME_ALREADY_EXISTS -> "Profil o tej nazwie już istnieje."
                pl.local.withingsbridge.data.ProfileSaveStatus.PROFILE_NOT_FOUND -> "Profil nie jest już dostępny."
                pl.local.withingsbridge.data.ProfileSaveStatus.INVALID_NAME -> "Wprowadź nazwę profilu."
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
            _status.value = "Wzrost musi być liczbą całkowitą od 100 do 250 cm."
            return
        }
        viewModelScope.launch {
            val saved = repository.setProfileHeight(profile, height)
            _status.value = if (saved) {
                if (height == null) "Usunięto zapisany wzrost profilu." else "Zapisano wzrost profilu. BMI będzie wyliczane dla jego pomiarów."
            } else "Nie udało się zapisać wzrostu profilu."
        }
    }

    fun archiveProfile(profile: String) {
        viewModelScope.launch {
            val archived = repository.archiveProfile(profile)
            _status.value = if (archived) "Profil wycofano z list i mapowań. Historia oraz statusy eksportu zostały zachowane." else "Nie znaleziono profilu."
        }
    }

    suspend fun diagnosticsText(): String = withContext(Dispatchers.IO) { diagnostics.copyableText() }

    override fun onCleared() {
        ble?.dispose()
        manualToken?.let { SyncCoordinator.release(it) }
        manualToken = null
        super.onCleared()
    }
}
