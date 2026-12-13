package pl.local.withingsbridge.ui

import androidx.compose.ui.platform.LocalContext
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

private val setupSteps = listOf("Witamy", "Klucz KL", "Urządzenie", "Profile", "Health Connect", "Automatyzacja", "Gotowe")

internal object SetupWizardProgress {
    const val LAST_STEP = 6
    fun next(step: Int): Int = (step + 1).coerceAtMost(LAST_STEP)
    fun previous(step: Int): Int = (step - 1).coerceAtLeast(0)
}

internal object SetupWizardStore {
    private const val PREFERENCES = "bridge_setup"
    private const val COMPLETE = "setup_complete"

    fun isComplete(context: Context): Boolean = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        .getBoolean(COMPLETE, false)

    fun markComplete(context: Context) {
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit().putBoolean(COMPLETE, true).apply()
    }
}

@Composable
internal fun SetupWizardScreen(
    klStatus: KlStoreStatus,
    keyInput: String,
    keyMessage: String?,
    syncState: pl.local.withingsbridge.sync.SyncUiState,
    healthStatus: String,
    autoBle: AutoBleSnapshot,
    sourceUserIds: List<Long>,
    profileMappings: List<WppProfileMapping>,
    profiles: List<LocalProfile>,
    onKeyInput: (String) -> Unit,
    onSaveKey: () -> Unit,
    onSync: () -> Unit,
    onMapWppUser: (Long, String, Boolean, Boolean) -> Unit,
    onSaveProfile: (String?, String) -> Unit,
    onProfileHeight: (String, String) -> Unit,
    onProfileConsent: (String, Boolean) -> Unit,
    onProfileAutoExport: (String, Boolean) -> Unit,
    onArchiveProfile: (String) -> Unit,
    onHealthPermission: () -> Unit,
    onAutoBleEnabled: (Boolean) -> Unit,
    onFinish: () -> Unit,
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var editingKl by rememberSaveable { mutableStateOf(!klStatus.usable) }
    val safeStep = step.coerceIn(0, SetupWizardProgress.LAST_STEP)
    androidx.compose.runtime.LaunchedEffect(klStatus.usable) {
        if (klStatus.usable) editingKl = false
    }

    WizardLayout(
        step = safeStep,
        stepCount = setupSteps.size,
        stepName = setupSteps[safeStep],
        onBack = { step = SetupWizardProgress.previous(safeStep) },
        onSkip = onFinish,
        onNext = {
            if (safeStep == SetupWizardProgress.LAST_STEP) onFinish()
            else step = SetupWizardProgress.next(safeStep)
        },
        nextLabel = if (safeStep == SetupWizardProgress.LAST_STEP) "Otwórz aplikację" else "Dalej",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (safeStep) {
                    0 -> {
                        Text("Pomiary zostają na Twoim telefonie", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("Bridge łączy się lokalnie przez Bluetooth. Health Connect i synchronizacja w tle są opcjonalne.")
                        Text("W tej wersji zweryfikowany jest Withings Body Smart WBS13. Obsługi innych modeli nie zakładamy.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    1 -> {
                        Text("Skonfiguruj klucz KL", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("KL jest lokalnym sekretem WPP potrzebnym do uwierzytelnienia wagi. Jest szyfrowany przez Android Keystore.")
                        if (klStatus.usable && !editingKl) {
                            StatusBadge("KL zapisany i zweryfikowany", positive = true)
                            Text("Sekret pozostaje zaszyfrowany i nie jest ponownie wyświetlany.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            SecondaryButton("Zmień klucz KL", onClick = { editingKl = true; onKeyInput("") }, modifier = Modifier.fillMaxWidth())
                        } else {
                            SecureKlTextField(
                                value = keyInput,
                                onValueChange = onKeyInput,
                                label = "Dokładnie 32 znaki ASCII",
                                modifier = Modifier.fillMaxWidth(),
                            )
                            val validKey = remember(keyInput) {
                                KlInput.isValid(keyInput)
                            }
                            PrimaryButton("Zapisz i zweryfikuj KL", onSaveKey, Modifier.fillMaxWidth(), enabled = validKey)
                            Text(
                                keyMessage ?: klStatus.userMessage(LocalContext.current),
                                color = if (klStatus.usable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text("Aplikacja nie pobiera KL automatycznie i nie prosi o hasło do konta Withings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    2 -> {
                        Text("Dodaj wagę", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("Zweryfikowany adapter: ${pl.local.withingsbridge.devices.Wbs13ScaleAdapter.descriptor.displayName} (${pl.local.withingsbridge.devices.Wbs13ScaleAdapter.descriptor.model}) · BLE GATT · WPP.")
                        Text(stringResource(R.string.wizard_pairing_note), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PairingHelpCard()
                        Button(onClick = onSync, enabled = klStatus.usable, modifier = Modifier.fillMaxWidth()) { Text("Wykryj i sprawdź połączenie") }
                        Text(stringResource(syncState.phase.labelRes()), style = MaterialTheme.typography.titleSmall)
                        syncState.failure.messageRes()?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        Text("Pominięcie tego kroku nie blokuje lokalnej historii ani późniejszego skanowania.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    3 -> {
                        Text("Profile i przypisanie ID WPP", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("Waga udostępnia numeryczne identyfikatory, nie nazwy profili. Mapowanie tworzysz ręcznie; goście pozostają nieprzypisani.")
                        WppProfileMappingCard(
                            sourceUserIds = sourceUserIds,
                            mappings = profileMappings,
                            profiles = profiles,
                            onMap = onMapWppUser,
                            onSaveProfile = onSaveProfile,
                            onProfileHeight = onProfileHeight,
                            onProfileConsent = onProfileConsent,
                            onProfileAutoExport = onProfileAutoExport,
                            onArchiveProfile = onArchiveProfile,
                        )
                    }
                    4 -> {
                        Text("Health Connect (opcjonalnie)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("Możesz przechowywać i analizować dane lokalnie bez Health Connect. Eksport wymaga zgód Androida oraz osobnej zgody profilu.")
                        Text(healthStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = onHealthPermission, modifier = Modifier.fillMaxWidth()) { Text("Skonfiguruj Health Connect") }
                    }
                    5 -> {
                        Text("Synchronizacja w tle (opcjonalnie)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("System Android może opóźniać dostarczenie wykryć BLE. Ustawienia oszczędzania baterii zależą od producenta telefonu.")
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Włącz automatyczne wykrywanie", Modifier.weight(1f))
                            Switch(checked = autoBle.enabled, onCheckedChange = onAutoBleEnabled)
                        }
                        Text(autoBle.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> {
                        Text("Gotowe do użycia", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("Konfigurację możesz później zmienić w sekcji Więcej. Historia lokalna nie wymaga Health Connect.")
                        Text("WPP profile ID przypisz dopiero po odczytaniu ich z wagi. Nie używaj masy ciała do identyfikacji użytkownika.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
        }
    }
}

/** Fixed header/footer, one scrollable step body, and a full-width primary action. */
@Composable
internal fun WizardLayout(
    step: Int,
    stepCount: Int,
    stepName: String,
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
            BridgeLogo(Modifier.size(48.dp), "Logo Withings Bridge")
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Withings Bridge", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Konfiguracja pierwszego uruchomienia", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Krok ${step + 1} z $stepCount · $stepName", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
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
            if (step > 0) SecondaryButton("Wstecz", onBack, Modifier.fillMaxWidth())
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth().height(40.dp)) {
                Text("Pomiń konfigurację", maxLines = 1, softWrap = false)
            }
            PrimaryButton(nextLabel, onNext, Modifier.fillMaxWidth())
        }
    }
}
