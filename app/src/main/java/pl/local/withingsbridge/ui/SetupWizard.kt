package pl.local.withingsbridge.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import pl.local.withingsbridge.security.KlInput
import pl.local.withingsbridge.R
import pl.local.withingsbridge.ble.AutoBleSnapshot
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.WppProfileMapping
import pl.local.withingsbridge.security.KlStoreStatus

import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import pl.local.withingsbridge.AppLanguagePolicy
private val stepNames = listOf(
    R.string.wz_step_language, R.string.wz_step_welcome, R.string.wz_step_kl, R.string.wz_step_scale, R.string.wz_step_profiles,
    R.string.wz_step_health, R.string.wz_step_auto, R.string.wz_step_background, R.string.wz_step_done,
)

internal const val PROJECT_URL = "https://github.com/aliense44/WithingsBridge"

internal object SetupWizardStore {
    private const val PREFERENCES = "bridge_setup"
    private const val COMPLETE = "setup_complete"
    private const val VERIFIED = "setup_verified"

    /** The wizard was left (finished or skipped). Does not mean the setup succeeded; see [isVerified]. */
    fun isComplete(context: Context): Boolean = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        .getBoolean(COMPLETE, false)

    fun markComplete(context: Context) {
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit().putBoolean(COMPLETE, true).apply()
    }

    /** True only when the wizard ended with a verified KL key and a tested scale connection. */
    fun isVerified(context: Context): Boolean = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        .getBoolean(VERIFIED, false)

    fun markVerified(context: Context, verified: Boolean) {
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit().putBoolean(VERIFIED, verified).apply()
    }
}

@Composable
internal fun SetupWizardScreen(
    klStatus: KlStoreStatus,
    keyInput: String,
    keyMessage: String?,
    status: String,
    syncState: pl.local.withingsbridge.sync.SyncUiState,
    lastSyncAtMillis: Long?,
    healthStatus: String,
    healthPermissionsConfigured: Boolean,
    autoBle: AutoBleSnapshot,
    batteryIgnored: Boolean,
    currentLanguage: String,
    sourceUserIds: List<Long>,
    profileMappings: List<WppProfileMapping>,
    profiles: List<LocalProfile>,
    onLanguageSelected: (String) -> Unit,
    onImportBackup: (String, Boolean) -> Unit,
    onKeyInput: (String) -> Unit,
    onSaveKey: () -> Unit,
    onSync: () -> Unit,
    onMapWppUser: (Long, String, Boolean, Boolean) -> Unit,
    onSaveProfile: (String?, String) -> Unit,
    onProfileHeight: (String, String) -> Unit,
    onProfileDemographics: (String, String, String) -> Unit,
    onProfileConsent: (String, Boolean) -> Unit,
    onProfileAutoExport: (String, Boolean) -> Unit,
    onArchiveProfile: (String) -> Unit,
    onHealthPermission: () -> Unit,
    onAutoBleEnabled: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRecheckBattery: () -> Unit,
    onFinish: (SetupSummary) -> Unit,
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    // Only the sub-screen is remembered. The KL text is never put into saved state.
    var klModeName by rememberSaveable { mutableStateOf(KlMode.OPTIONS.name) }
    val klMode = KlMode.valueOf(klModeName)
    var editingKl by rememberSaveable { mutableStateOf(!klStatus.usable) }
    var showRestoreBackupDialog by rememberSaveable { mutableStateOf(false) }
    var restoreBackupPassword by remember { mutableStateOf("") }
    var restoreBackupKl by rememberSaveable { mutableStateOf(false) }
    val safeStep = step.coerceIn(0, SetupWizardProgress.LAST_STEP)
    val wizardStep = WizardStep.at(safeStep)
    androidx.compose.runtime.LaunchedEffect(klStatus.usable) {
        if (klStatus.usable) editingKl = false
    }

    val scaleTested = syncState.phase == pl.local.withingsbridge.sync.SyncPhase.DONE || lastSyncAtMillis != null
    val summary = SetupSummary(
        klVerified = klStatus.usable,
        scaleTested = klStatus.usable && scaleTested,
        autoSyncOn = autoBle.enabled,
        batteryUnrestricted = batteryIgnored,
    )
    val stepDone = WizardStepCompletion(
        klVerified = klStatus.usable,
        scaleTested = summary.scaleTested,
        profilesConfigured = ProfileSetupProgress.configured(profiles.size, profileMappings.size),
        healthConnectConfigured = healthPermissionsConfigured,
        autoSyncEnabled = autoBle.enabled,
        backgroundUnrestricted = batteryIgnored,
    ).isComplete(wizardStep)

    val goBack = {
        if (wizardStep == WizardStep.KL && klMode != KlMode.OPTIONS) klModeName = KlMode.OPTIONS.name
        else step = SetupWizardProgress.previous(safeStep)
    }
    BackHandler(enabled = safeStep > 0) { goBack() }

    WizardLayout(
        step = safeStep,
        stepCount = SetupWizardProgress.STEP_COUNT,
        stepName = stringResource(stepNames[safeStep]),
        showBack = SetupWizardProgress.showsBackButton(safeStep),
        showNext = SetupWizardProgress.showsNextButton(safeStep),
        showSkipToSummary = SetupWizardProgress.showsSkipToSummary(safeStep),
        onBack = goBack,
        onSkip = { step = SetupWizardProgress.summaryStep() },
        onNext = {
            if (wizardStep == WizardStep.DONE) onFinish(summary)
            else step = SetupWizardProgress.next(safeStep)
        },
        nextLabel = when {
            wizardStep == WizardStep.DONE -> stringResource(R.string.wz_open_app)
            SetupWizardProgress.offersSkipLabel(safeStep, stepDone) -> stringResource(R.string.wz_skip_step)
            else -> stringResource(R.string.wz_next)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (wizardStep) {
                WizardStep.LANGUAGE -> LanguageStep(currentLanguage) { tag ->
                    // Advance first: the saved step survives the activity recreation caused by the locale change.
                    step = WizardStep.WELCOME.index
                    onLanguageSelected(tag)
                }
                WizardStep.WELCOME -> {
                    WizardTitle(stringResource(R.string.wz_welcome_title))
                    Text(stringResource(R.string.wz_welcome_body))
                    Text(stringResource(R.string.wz_welcome_support), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.wz_welcome_steps), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(
                        onClick = { showRestoreBackupDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.wz_restore_backup_button)) }
                    if (status != stringResource(R.string.status_ready)) {
                        Text(
                            status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                WizardStep.KL -> KlStep(
                    klStatus = klStatus, keyInput = keyInput, keyMessage = keyMessage, mode = klMode, editing = editingKl,
                    onMode = { klModeName = it.name }, onEdit = { editingKl = true; onKeyInput("") },
                    onKeyInput = onKeyInput, onSaveKey = onSaveKey,
                )
                WizardStep.SCALE -> {
                    WizardTitle(stringResource(R.string.wz_scale_title))
                    val d = pl.local.withingsbridge.devices.Wbs13ScaleAdapter.descriptor
                    Text(stringResource(R.string.wz_scale_adapter, d.displayName, d.model))
                    Text(stringResource(R.string.wizard_pairing_note), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PairingHelpCard()
                    Button(onClick = onSync, enabled = klStatus.usable && !syncState.isBusy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wz_scale_detect)) }
                    if (!klStatus.usable) Text(stringResource(R.string.wz_scale_needs_kl), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Text(stringResource(syncState.phase.labelRes()), style = MaterialTheme.typography.titleSmall)
                    syncState.failure.messageRes()?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (summary.scaleTested) StatusBadge(stringResource(R.string.wz_scale_tested), positive = true)
                    Text(stringResource(R.string.wz_scale_skip_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                WizardStep.PROFILES -> {
                    WizardTitle(stringResource(R.string.wz_profiles_title))
                    Text(stringResource(R.string.wz_profiles_body))
                    WppProfileMappingCard(
                        sourceUserIds = sourceUserIds,
                        mappings = profileMappings,
                        profiles = profiles,
                        onMap = onMapWppUser,
                        onSaveProfile = onSaveProfile,
                        onProfileHeight = onProfileHeight,
                        onProfileDemographics = onProfileDemographics,
                        onProfileConsent = onProfileConsent,
                        onProfileAutoExport = onProfileAutoExport,
                        onArchiveProfile = onArchiveProfile,
                    )
                }
                WizardStep.HEALTH_CONNECT -> {
                    WizardTitle(stringResource(R.string.wz_health_title))
                    Text(stringResource(R.string.wz_health_body))
                    Text(healthStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = onHealthPermission, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wz_health_setup)) }
                }
                WizardStep.AUTO_SYNC -> {
                    WizardTitle(stringResource(R.string.wz_auto_title))
                    Text(stringResource(R.string.wz_auto_body))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.wz_auto_switch), Modifier.weight(1f))
                        Switch(checked = autoBle.enabled, onCheckedChange = onAutoBleEnabled)
                    }
                    Text(autoBle.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                WizardStep.BACKGROUND -> BackgroundStep(batteryIgnored, onOpenBatterySettings, onRecheckBattery)
                WizardStep.DONE -> SummaryStep(summary, currentLanguage, healthStatus)
            }
        }
    }

    if (showRestoreBackupDialog) {
        AlertDialog(
            onDismissRequest = {
                showRestoreBackupDialog = false
                restoreBackupPassword = ""
                restoreBackupKl = false
            },
            title = { Text(stringResource(R.string.wz_restore_backup_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.wz_restore_backup_body))
                    OutlinedTextField(
                        value = restoreBackupPassword,
                        onValueChange = { restoreBackupPassword = it },
                        label = { Text(stringResource(R.string.set_portable_backup_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = restoreBackupKl, onCheckedChange = { restoreBackupKl = it })
                        Text(stringResource(R.string.wz_restore_backup_kl))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = restoreBackupPassword.length >= 12,
                    onClick = {
                        val password = restoreBackupPassword
                        val includeKl = restoreBackupKl
                        restoreBackupPassword = ""
                        restoreBackupKl = false
                        showRestoreBackupDialog = false
                        onImportBackup(password, includeKl)
                    },
                ) { Text(stringResource(R.string.set_portable_backup_continue)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRestoreBackupDialog = false
                    restoreBackupPassword = ""
                    restoreBackupKl = false
                }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun WizardTitle(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

@Composable
internal fun LanguageStep(current: String, onSelect: (String) -> Unit) {
    WizardTitle(stringResource(R.string.lang_screen_title))
    Text(stringResource(R.string.lang_screen_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
    LanguageButtons(current, onSelect)
}

/** Two large buttons; the language names are shown in their own language and are never translated. */
@Composable
internal fun LanguageButtons(current: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(AppLanguagePolicy.POLISH to R.string.lang_polish, AppLanguagePolicy.ENGLISH to R.string.lang_english).forEach { (tag, label) ->
            if (tag == current) PrimaryButton(stringResource(label), { onSelect(tag) }, Modifier.fillMaxWidth())
            else SecondaryButton(stringResource(label), { onSelect(tag) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun KlStep(
    klStatus: KlStoreStatus,
    keyInput: String,
    keyMessage: String?,
    mode: KlMode,
    editing: Boolean,
    onMode: (KlMode) -> Unit,
    onEdit: () -> Unit,
    onKeyInput: (String) -> Unit,
    onSaveKey: () -> Unit,
) {
    val context = LocalContext.current
    WizardTitle(stringResource(R.string.wz_kl_title))
    Text(stringResource(R.string.wz_kl_intro))
    if (klStatus.usable && !editing) {
        StatusBadge(stringResource(R.string.kl_saved_verified), positive = true)
        Text(stringResource(R.string.wz_kl_hidden), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SecondaryButton(stringResource(R.string.wz_kl_change), onEdit, Modifier.fillMaxWidth())
    } else when (mode) {
        KlMode.OPTIONS -> {
            PrimaryButton(stringResource(R.string.wz_kl_opt_have), { onMode(KlMode.MANUAL) }, Modifier.fillMaxWidth())
            SecondaryButton(stringResource(R.string.wz_kl_opt_fetch), { onMode(KlMode.FETCHER) }, Modifier.fillMaxWidth())
            SecondaryButton(stringResource(R.string.wz_kl_opt_what), { onMode(KlMode.EXPLAIN) }, Modifier.fillMaxWidth())
            Text(keyMessage ?: klStatus.userMessage(context), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        KlMode.MANUAL -> {
            Text(stringResource(R.string.wz_kl_paste_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SecureKlTextField(
                value = keyInput,
                onValueChange = onKeyInput,
                label = stringResource(R.string.kl_input_label),
                modifier = Modifier.fillMaxWidth(),
            )
            val validKey = remember(keyInput) { KlInput.isValid(keyInput) }
            PrimaryButton(stringResource(R.string.wz_kl_save_verify), onSaveKey, Modifier.fillMaxWidth(), enabled = validKey)
            Text(
                keyMessage ?: klStatus.userMessage(context),
                color = if (klStatus.usable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = { onKeyInput(""); onMode(KlMode.OPTIONS) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wz_kl_back_options)) }
        }
        KlMode.FETCHER -> {
            val uriHandler = LocalUriHandler.current
            Text(stringResource(R.string.wz_fetch_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.wz_fetch_warn), color = BridgePalette.teal, style = MaterialTheme.typography.bodySmall)
            listOf(R.string.wz_fetch_1, R.string.wz_fetch_2, R.string.wz_fetch_3, R.string.wz_fetch_4, R.string.wz_fetch_5, R.string.wz_fetch_6)
                .forEachIndexed { i, res -> Text("${i + 1}. " + stringResource(res)) }
            Text(stringResource(R.string.wz_fetch_mfa), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SecondaryButton(stringResource(R.string.wz_open_project), { runCatching { uriHandler.openUri(PROJECT_URL) } }, Modifier.fillMaxWidth())
            PrimaryButton(stringResource(R.string.wz_kl_opt_have), { onMode(KlMode.MANUAL) }, Modifier.fillMaxWidth())
            TextButton(onClick = { onMode(KlMode.OPTIONS) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wz_kl_back_options)) }
        }
        KlMode.EXPLAIN -> {
            Text(stringResource(R.string.wz_kl_what_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.wz_kl_what_1))
            Text(stringResource(R.string.wz_kl_what_2))
            Text(stringResource(R.string.wz_kl_what_3))
            Text(stringResource(R.string.wz_kl_no_login), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { onMode(KlMode.OPTIONS) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wz_kl_back_options)) }
        }
    }
}

@Composable
private fun BackgroundStep(batteryIgnored: Boolean, onOpen: () -> Unit, onRecheck: () -> Unit) {
    WizardTitle(stringResource(R.string.wz_bg_title))
    Text(stringResource(R.string.wz_bg_body))
    StatusBadge(stringResource(if (batteryIgnored) R.string.wz_bg_status_ok else R.string.wz_bg_status_no), positive = batteryIgnored)
    PrimaryButton(stringResource(R.string.wz_bg_open), onOpen, Modifier.fillMaxWidth())
    SecondaryButton(stringResource(R.string.wz_bg_recheck), onRecheck, Modifier.fillMaxWidth())
    if (BackgroundGuidance.isSamsung(android.os.Build.MANUFACTURER)) {
        BridgeCard {
            Text(stringResource(R.string.wz_bg_samsung_title), style = MaterialTheme.typography.titleMedium)
            Text("1. " + stringResource(R.string.wz_bg_samsung_1))
            Text("2. " + stringResource(R.string.wz_bg_samsung_2))
            Text(stringResource(R.string.wz_bg_samsung_3), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        Text(stringResource(R.string.wz_bg_generic), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(stringResource(R.string.wz_bg_optional), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SummaryStep(summary: SetupSummary, language: String, healthStatus: String) {
    WizardTitle(stringResource(R.string.wz_done_title))
    if (summary.setupVerified) {
        StatusBadge(stringResource(R.string.wz_done_ok), positive = true)
    } else {
        val klText = stringResource(R.string.wz_missing_kl)
        val scaleText = stringResource(R.string.wz_missing_scale)
        val missing = summary.missing.joinToString(", ") { if (it == SetupSummary.Missing.KL) klText else scaleText }
        Text(stringResource(R.string.wz_done_incomplete, missing), color = BridgePalette.teal)
    }
    val on = stringResource(R.string.wz_val_on)
    val off = stringResource(R.string.wz_val_off)
    val rows = listOf(
        R.string.wz_sum_language to stringResource(if (language == AppLanguagePolicy.POLISH) R.string.lang_name_pl else R.string.lang_name_en),
        R.string.wz_sum_kl to stringResource(if (summary.klVerified) R.string.wz_val_kl_ok else R.string.wz_val_kl_no),
        R.string.wz_sum_scale to stringResource(if (summary.scaleTested) R.string.wz_val_scale_ok else R.string.wz_val_scale_no),
        R.string.wz_sum_health to healthStatus,
        R.string.wz_sum_auto to if (summary.autoSyncOn) on else off,
        R.string.wz_sum_battery to stringResource(if (summary.batteryUnrestricted) R.string.wz_val_battery_ok else R.string.wz_val_battery_no),
    )
    rows.forEach { (label, value) ->
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value)
        }
    }
    Text(stringResource(R.string.wz_done_later), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Fixed header/footer, one scrollable step body, and a full-width primary action. */
@Composable
internal fun WizardLayout(
    step: Int,
    stepCount: Int,
    stepName: String,
    showBack: Boolean,
    showNext: Boolean,
    showSkipToSummary: Boolean,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onNext: () -> Unit,
    nextLabel: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize()
            .background(BridgePalette.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BridgeLogo(Modifier.size(48.dp), stringResource(R.string.cd_logo))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Withings Bridge", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.wz_header_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.wz_step_of, step + 1, stepCount, stepName), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(stepCount) { index ->
                    Surface(
                        modifier = Modifier.weight(1f).height(4.dp),
                        shape = CircleShape,
                        color = if (index <= step) BridgePalette.cyan else BridgePalette.outline.copy(alpha = .55f),
                    ) {}
                }
            }
        }
        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth().border(1.dp, BridgePalette.outline.copy(alpha = .65f), RoundedCornerShape(26.dp)),
            shape = RoundedCornerShape(26.dp),
            color = BridgePalette.surface,
        ) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (showNext) PrimaryButton(nextLabel, onNext, Modifier.fillMaxWidth())
            if (showBack) SecondaryButton(stringResource(R.string.wz_back), onBack, Modifier.fillMaxWidth())
            if (showSkipToSummary) {
                TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth().height(40.dp)) {
                    Text(stringResource(R.string.wz_skip_setup), maxLines = 1)
                }
            }
        }
    }
}
