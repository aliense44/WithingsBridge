package pl.local.withingsbridge.ui

import java.math.BigDecimal
import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pl.local.withingsbridge.AppLanguage
import pl.local.withingsbridge.AppLanguagePolicy
import pl.local.withingsbridge.data.BiologicalSex
import pl.local.withingsbridge.data.ProfileAge
import pl.local.withingsbridge.data.BridgeDatabase
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.ProfileHeightChange
import pl.local.withingsbridge.data.WppProfileMapping
import pl.local.withingsbridge.health.ActivityRecordType
import pl.local.withingsbridge.health.ActivitySourceMapping
import pl.local.withingsbridge.health.AutomaticExportSettingsStore
import pl.local.withingsbridge.health.HealthActivityPreferences

internal enum class ConfigurationImportMode {
    RESTORE,
    MERGE,
}

internal data class ConfigurationImportSummary(
    val profiles: Int,
    val wppMappings: Int,
    val heightChanges: Int,
    val activityMappings: Int,
)

internal class ConfigurationImportCommit(
    val summary: ConfigurationImportSummary,
    private val postCommit: suspend () -> Unit,
) {
    suspend fun applyPostCommit() = withContext(NonCancellable) { postCommit() }
}

internal class ConfigurationBackupStore(
    context: Context,
    private val database: BridgeDatabase,
) {
    private val appContext = context.applicationContext
    private val activityPreferences = HealthActivityPreferences(appContext)
    private val automaticExport = AutomaticExportSettingsStore(appContext)
    private val profilePreferences = ProfilePreferences(appContext)

    suspend fun export(): String = withContext(Dispatchers.IO) {
        database.withTransaction { exportInTransaction() }
    }

    /** Reads the Room-backed parts of a backup while the caller owns the database snapshot transaction. */
    suspend fun exportInTransaction(): String {
        val profiles = database.localProfiles().getAll()
        val activeProfileNames = profiles.filterNot(LocalProfile::archived)
            .mapTo(mutableSetOf()) { it.name.lowercase() }
        // Archived-profile activity/WPP assignments are intentionally inactive; omit them from portable backups
        // so strict validation never treats an application's own export as malformed.
        val wppMappings = database.profileMappings().getAll()
            .filter { it.localProfile.lowercase() in activeProfileNames }
        val heights = database.localProfiles().getAllHeightHistory()
        val activityMappings = activityPreferences.mappings()
            .filter { it.profileName.lowercase() in activeProfileNames }
        val auto = automaticExport.read()
        val language = AppLanguage.storage(appContext)

        val root = JSONObject()
            .put("schema_version", SCHEMA_VERSION)
            .put("data_type", DATA_TYPE)
            .put("profiles", JSONArray().apply {
                profiles.forEach { profile ->
                    put(JSONObject()
                        .put("name", profile.name)
                        .put("export_consent", profile.exportConsent)
                        .put("auto_export_enabled", profile.autoExportEnabled)
                        .put("archived", profile.archived)
                        .putNullable("height_cm", profile.heightCm)
                        .putNullable("date_of_birth", profile.dateOfBirth)
                        .putNullable("biological_sex", profile.biologicalSex)
                        .put("created_at_millis", profile.createdAtMillis))
                }
            })
            .put("wpp_mappings", JSONArray().apply {
                wppMappings.forEach { mapping ->
                    put(JSONObject()
                        .put("source_user_id", mapping.sourceUserId)
                        .put("local_profile", mapping.localProfile)
                        .put("created_at_millis", mapping.createdAtMillis))
                }
            })
            .put("height_history", JSONArray().apply {
                heights.forEach { change ->
                    put(JSONObject()
                        .put("profile_name", change.profileName)
                        .put("effective_from_millis", change.effectiveFromMillis)
                        .putNullable("height_cm", change.heightCm)
                        .put("event_id", change.eventId))
                }
            })
            .put("activity_mappings", JSONArray().apply {
                activityMappings.forEach { mapping ->
                    put(JSONObject()
                        .put("source_key", mapping.sourceKey)
                        .put("record_type", mapping.recordType.name)
                        .put("profile_name", mapping.profileName))
                }
            })
            .put("preferences", JSONObject()
                .put("automatic_export_enabled", auto.enabled)
                .put("automatic_export_policy", auto.policy.name)
                .put("automatic_export_window_minutes", auto.windowMinutes)
                .putNullable("default_profile_mode", profilePreferences.defaultMode())
                .putNullable("pinned_profile", profilePreferences.pinnedProfile())
                .putNullable("last_used_profile", profilePreferences.lastUsedProfile())
                .putNullable("language_tag", language.savedTag)
                .put("language_chosen", language.chosen))

        return root.toString(2)
    }

    suspend fun validate(content: String) = withContext(Dispatchers.IO) {
        parse(content)
        Unit
    }

    suspend fun importBackup(
        content: String,
        mode: ConfigurationImportMode,
        preserveReferencedProfiles: Boolean = true,
    ): ConfigurationImportSummary {
        val commit = database.withTransaction {
            importBackupInTransaction(content, mode, preserveReferencedProfiles)
        }
        commit.applyPostCommit()
        return commit.summary
    }

    /**
     * Applies only Room changes and returns the SharedPreferences/AppCompat work to run after the
     * surrounding Room transaction has committed. This method must be called from a Room transaction.
     */
    suspend fun importBackupInTransaction(
        content: String,
        mode: ConfigurationImportMode,
        preserveReferencedProfiles: Boolean = true,
    ): ConfigurationImportCommit {
        val snapshot = withContext(Dispatchers.IO) { parse(content) }
        val profilesDao = database.localProfiles()
        val mappingsDao = database.profileMappings()
        val existingProfiles = profilesDao.getAll()
        val existingHeightHistory = if (preserveReferencedProfiles && mode == ConfigurationImportMode.RESTORE) {
            profilesDao.getAllHeightHistory()
        } else {
            emptyList()
        }

        val canonicalNames = linkedMapOf<String, String>()
        val importedProfiles = snapshot.profiles.map { imported ->
            val canonical = if (mode == ConfigurationImportMode.MERGE) {
                existingProfiles.firstOrNull { it.name.equals(imported.name, ignoreCase = true) }?.name
            } else null
            (canonical ?: imported.name).also { canonicalNames[imported.name.lowercase()] = it }
                .let { imported.copy(name = it) }
        }
        val targetProfiles = (if (mode == ConfigurationImportMode.MERGE) existingProfiles else emptyList()) + importedProfiles
        val targetProfileByName = targetProfiles.associateBy { it.name.lowercase() }

        val importedWppMappings = snapshot.wppMappings.map { mapping ->
            val canonical = canonicalNames[mapping.localProfile.lowercase()]
                ?: targetProfileByName[mapping.localProfile.lowercase()]?.name
                ?: error("A WPP mapping refers to a profile that is not present in the import target.")
            require(targetProfileByName[canonical.lowercase()]?.archived == false) {
                "A WPP mapping cannot target an archived profile."
            }
            mapping.copy(localProfile = canonical)
        }
        val importedHeightChanges = snapshot.heightChanges.map { change ->
            val canonical = canonicalNames[change.profileName.lowercase()]
                ?: targetProfileByName[change.profileName.lowercase()]?.name
                ?: error("A height-history entry refers to a profile that is not present in the import target.")
            change.copy(profileName = canonical)
        }
        val importedActivityMappings = snapshot.activityMappings.map { mapping ->
            val canonical = canonicalNames[mapping.profileName.lowercase()]
                ?: targetProfileByName[mapping.profileName.lowercase()]?.name
                ?: error("An activity mapping refers to a profile that is not present in the import target.")
            require(targetProfileByName[canonical.lowercase()]?.archived == false) {
                "An activity mapping cannot target an archived profile."
            }
            mapping.copy(profileName = canonical)
        }

        val existingMeasurementProfileNames = if (
            mode == ConfigurationImportMode.MERGE || mode == ConfigurationImportMode.RESTORE && preserveReferencedProfiles
        ) {
            database.measurements().assignedProfileNames()
        } else {
            emptyList()
        }
        val historicalRetention = if (mode == ConfigurationImportMode.RESTORE && preserveReferencedProfiles) {
            BackupProfilePolicy.retainHistoricalProfiles(
                referencedNames = existingMeasurementProfileNames,
                existingProfiles = existingProfiles,
                importedProfiles = importedProfiles,
                existingHeightHistory = existingHeightHistory,
            )
        } else {
            HistoricalProfileRetention(emptyList(), emptyList())
        }
        val preservedProfiles = historicalRetention.profiles
        val preservedHeightChanges = historicalRetention.heightChanges
        val restoredProfileNamesByLower = (targetProfileByName.values + preservedProfiles)
            .associate { it.name.lowercase() to it.name }

        if (mode == ConfigurationImportMode.RESTORE) {
            profilesDao.deleteAll()
            mappingsDao.deleteAll()
            profilesDao.deleteAllHeightHistory()
        }
        profilesDao.upsertAll(importedProfiles + preservedProfiles)
        existingMeasurementProfileNames.forEach { previousName ->
            val canonical = restoredProfileNamesByLower[previousName.lowercase()]
            if (canonical != null && canonical != previousName) {
                database.measurements().canonicalizeManualProfileReferences(previousName, canonical)
            }
        }
        mappingsDao.upsertAll(importedWppMappings)
        profilesDao.insertHeightChanges(importedHeightChanges + preservedHeightChanges)

        // In MERGE, imported profiles replace case-insensitive name collisions in Room; use the same winner here.
        val activeTargetProfiles = targetProfileByName.values.toList() + preservedProfiles
        val activeTargetProfilesByLower = activeTargetProfiles.filterNot(LocalProfile::archived)
            .associateBy { it.name.lowercase() }
        val activeTargetProfileNames = activeTargetProfilesByLower.keys
        // MERGE can archive a previously active profile. Remove its now-invalid WPP mapping and canonicalize
        // profile casing for mappings that remain active, matching the measurement-reference repair above.
        mappingsDao.getAll().forEach { mapping ->
            val target = activeTargetProfilesByLower[mapping.localProfile.lowercase()]
            when {
                target == null -> mappingsDao.deleteForProfile(mapping.localProfile)
                target.name != mapping.localProfile -> mappingsDao.upsert(mapping.copy(localProfile = target.name))
            }
        }
        val activityMappingsAfterCommit = if (mode == ConfigurationImportMode.MERGE) {
            activityPreferences.mappings()
                .filter { it.profileName.lowercase() in activeTargetProfileNames } + importedActivityMappings
        } else {
            importedActivityMappings
        }
        fun activeProfileName(name: String?): String? = name?.let { wanted ->
            activeTargetProfiles.firstOrNull { !it.archived && it.name.equals(wanted, ignoreCase = true) }?.name
        }
        val preferences = snapshot.preferences
        val defaultMode = when (preferences.defaultProfileMode) {
            null, ProfilePreferenceLogic.LAST_USED -> preferences.defaultProfileMode
            else -> activeProfileName(preferences.defaultProfileMode)
        }
        val pinnedProfile = activeProfileName(preferences.pinnedProfile)
        val lastUsedProfile = activeProfileName(preferences.lastUsedProfile)

        val summary = ConfigurationImportSummary(
            profiles = importedProfiles.size,
            wppMappings = importedWppMappings.size,
            heightChanges = importedHeightChanges.size,
            activityMappings = importedActivityMappings.size,
        )
        return ConfigurationImportCommit(summary) {
            // SharedPreferences and AppCompat locale state are deliberately outside every Room transaction.
            activityPreferences.replaceMappings(activityMappingsAfterCommit)
            if (mode == ConfigurationImportMode.RESTORE) {
                automaticExport.setEnabled(preferences.automaticExportEnabled)
                automaticExport.setPolicy(preferences.automaticExportPolicy, preferences.automaticExportWindowMinutes)
                profilePreferences.setDefaultMode(defaultMode)
                profilePreferences.setPinnedProfile(pinnedProfile)
                profilePreferences.setLastUsedProfile(lastUsedProfile)
                val language = AppLanguage.storage(appContext)
                language.savedTag = preferences.languageTag
                language.chosen = preferences.languageChosen
                if (preferences.languageChosen) {
                    withContext(Dispatchers.Main) {
                        AppLanguagePolicy.normalize(preferences.languageTag)?.let { AppLanguage.set(appContext, it) }
                    }
                }
            }
        }
    }

    private fun parse(content: String): Snapshot {
        require(content.length <= MAX_BACKUP_CHARS) { "Backup file is too large." }
        val root = JSONObject(content)
        require(root.requiredInt("schema_version") == SCHEMA_VERSION) { "Unsupported configuration backup version." }
        require(root.requiredString("data_type") == DATA_TYPE) { "This is not a configuration backup." }

        val profiles = root.getJSONArray("profiles").toObjects().map { row ->
            val name = row.requiredString("name").trim()
            require(name.isNotEmpty()) { "Invalid profile name in backup." }
            val height = row.nullableIntStrict("height_cm")
            require(height == null || height in 100..250) { "Invalid profile height in backup." }
            val dateOfBirth = row.nullableStringStrict("date_of_birth")
            require(dateOfBirth == null || ProfileAge.parseDateOfBirth(dateOfBirth) != null) {
                "Invalid profile date of birth in backup."
            }
            val biologicalSex = row.nullableStringStrict("biological_sex")?.let { value ->
                BiologicalSex.fromStorage(value)?.storageValue
                    ?: error("Invalid biological sex in backup.")
            }
            val createdAt = row.requiredLong("created_at_millis")
            require(createdAt > 0L) { "Invalid profile creation timestamp in backup." }
            LocalProfile(
                name = name,
                exportConsent = row.requiredBoolean("export_consent"),
                autoExportEnabled = row.requiredBoolean("auto_export_enabled"),
                archived = row.requiredBoolean("archived"),
                heightCm = height,
                dateOfBirth = dateOfBirth,
                biologicalSex = biologicalSex,
                createdAtMillis = createdAt,
            )
        }
        require(profiles.map { it.name.lowercase() }.distinct().size == profiles.size) {
            "Backup contains duplicate profile names."
        }
        val profileByName = profiles.associateBy { it.name.lowercase() }

        val wppMappings = root.getJSONArray("wpp_mappings").toObjects().mapNotNull { row ->
            val sourceId = row.requiredLong("source_user_id")
            require(sourceId > 0L) { "Invalid WPP source user ID in backup." }
            val profile = row.requiredString("local_profile").trim()
            require(profile.isNotEmpty()) { "Invalid WPP profile mapping in backup." }
            val target = profileByName[profile.lowercase()]
                ?: error("A WPP mapping refers to a missing profile.")
            // Legacy 2.3.3 restore skipped mappings for archived profiles. Keep that compatibility.
            if (target.archived) return@mapNotNull null
            val createdAt = row.requiredLong("created_at_millis")
            require(createdAt > 0L) { "Invalid WPP mapping timestamp in backup." }
            WppProfileMapping(sourceId, target.name, createdAt)
        }
        require(wppMappings.map { it.sourceUserId }.distinct().size == wppMappings.size) {
            "Backup contains duplicate WPP source mappings."
        }

        val heights = root.getJSONArray("height_history").toObjects().map { row ->
            val profile = row.requiredString("profile_name").trim()
            val target = profileByName[profile.lowercase()]
                ?: error("A height-history entry refers to a missing profile.")
            val height = row.nullableIntStrict("height_cm")
            require(height == null || height in 100..250) { "Invalid height-history value in backup." }
            val effectiveFrom = row.requiredLong("effective_from_millis")
            require(effectiveFrom > 0L) { "Invalid height-history timestamp in backup." }
            // Older configuration JSON exports predate event_id. Derive a stable identity for those rows.
            val eventId = row.optString("event_id").trim().takeIf(String::isNotEmpty)
                ?: java.util.UUID.nameUUIDFromBytes(
                    "${target.name}|${effectiveFrom}|${height ?: "null"}".toByteArray(Charsets.UTF_8),
                ).toString()
            require(eventId.length <= 200) { "Invalid height-history event ID in backup." }
            ProfileHeightChange(
                profileName = target.name,
                effectiveFromMillis = effectiveFrom,
                heightCm = height,
                eventId = eventId,
            )
        }
        require(heights.map { it.profileName.lowercase() to it.effectiveFromMillis }.distinct().size == heights.size) {
            "Backup contains duplicate height-history entries."
        }

        val activityMappings = root.getJSONArray("activity_mappings").toObjects().mapNotNull { row ->
            val source = row.requiredString("source_key").trim()
            require(source.isNotEmpty() && source.length <= 512) { "Invalid activity source key in backup." }
            val profile = row.requiredString("profile_name").trim()
            val target = profileByName[profile.lowercase()]
                ?: error("An activity mapping refers to a missing profile.")
            // Legacy 2.3.3 import skipped mappings for archived profiles instead of failing the whole restore.
            if (target.archived) return@mapNotNull null
            val type = runCatching { ActivityRecordType.valueOf(row.requiredString("record_type")) }
                .getOrElse { error("Invalid activity record type in backup.") }
            ActivitySourceMapping(source, type, target.name)
        }
        val activityIdentities = activityMappings.map { it.recordType.name + "|" + it.sourceKey }
        require(activityIdentities.distinct().size == activityIdentities.size) {
            "Backup contains duplicate activity source mappings."
        }
        val stepProfiles = activityMappings.filter { it.recordType == ActivityRecordType.STEPS }
            .map { it.profileName.lowercase() }
        require(stepProfiles.distinct().size == stepProfiles.size) {
            "Backup assigns more than one STEPS source to the same profile."
        }

        val p = root.getJSONObject("preferences")
        val policy = runCatching {
            pl.local.withingsbridge.health.RepeatedWeighInPolicy.valueOf(p.requiredString("automatic_export_policy"))
        }.getOrElse { error("Invalid automatic export policy in backup.") }
        val window = p.requiredInt("automatic_export_window_minutes")
        require(window in 5..15) { "Invalid automatic export window in backup." }
        val languageTag = p.nullableStringStrict("language_tag")?.let { value ->
            AppLanguagePolicy.normalize(value) ?: error("Unsupported app language in backup.")
        }
        val languageChosen = p.requiredBoolean("language_chosen")
        return Snapshot(
            profiles = profiles,
            wppMappings = wppMappings,
            heightChanges = heights,
            activityMappings = activityMappings,
            preferences = PreferencesSnapshot(
                automaticExportEnabled = p.requiredBoolean("automatic_export_enabled"),
                automaticExportPolicy = policy,
                automaticExportWindowMinutes = window,
                defaultProfileMode = p.nullableStringStrict("default_profile_mode"),
                pinnedProfile = p.nullableStringStrict("pinned_profile"),
                lastUsedProfile = p.nullableStringStrict("last_used_profile"),
                languageTag = languageTag,
                languageChosen = languageChosen,
            ),
        )
    }

    private data class Snapshot(
        val profiles: List<LocalProfile>,
        val wppMappings: List<WppProfileMapping>,
        val heightChanges: List<ProfileHeightChange>,
        val activityMappings: List<ActivitySourceMapping>,
        val preferences: PreferencesSnapshot,
    )

    private data class PreferencesSnapshot(
        val automaticExportEnabled: Boolean,
        val automaticExportPolicy: pl.local.withingsbridge.health.RepeatedWeighInPolicy,
        val automaticExportWindowMinutes: Int,
        val defaultProfileMode: String?,
        val pinnedProfile: String?,
        val lastUsedProfile: String?,
        val languageTag: String?,
        val languageChosen: Boolean,
    )

    private fun JSONArray.toObjects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

    private fun JSONObject.requiredString(key: String): String =
        get(key) as? String ?: error("Invalid '$key' field in configuration backup.")

    private fun JSONObject.requiredBoolean(key: String): Boolean =
        get(key) as? Boolean ?: error("Invalid '$key' field in configuration backup.")

    private fun JSONObject.requiredLong(key: String): Long {
        val value = get(key) as? Number ?: error("Invalid '$key' field in configuration backup.")
        return runCatching { BigDecimal(value.toString()).longValueExact() }
            .getOrElse { error("Invalid '$key' field in configuration backup.") }
    }

    private fun JSONObject.requiredInt(key: String): Int {
        val value = get(key) as? Number ?: error("Invalid '$key' field in configuration backup.")
        return runCatching { BigDecimal(value.toString()).intValueExact() }
            .getOrElse { error("Invalid '$key' field in configuration backup.") }
    }

    private fun JSONObject.nullableStringStrict(key: String): String? {
        val value = get(key)
        if (value === JSONObject.NULL) return null
        val string = value as? String ?: error("Invalid '$key' field in configuration backup.")
        require(string.isNotBlank()) { "Invalid '$key' field in configuration backup." }
        return string
    }

    private fun JSONObject.nullableIntStrict(key: String): Int? {
        val value = get(key)
        if (value === JSONObject.NULL) return null
        val number = value as? Number ?: error("Invalid '$key' field in configuration backup.")
        return runCatching { BigDecimal(number.toString()).intValueExact() }
            .getOrElse { error("Invalid '$key' field in configuration backup.") }
    }

    private fun JSONObject.putNullable(key: String, value: Any?): JSONObject =
        put(key, value ?: JSONObject.NULL)

    private companion object {
        const val SCHEMA_VERSION = 1
        const val DATA_TYPE = "withings_bridge_configuration"
        const val MAX_BACKUP_CHARS = 5_000_000
    }
}
