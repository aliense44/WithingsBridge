package pl.local.withingsbridge.ui

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pl.local.withingsbridge.AppLanguage
import pl.local.withingsbridge.AppLanguagePolicy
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

internal class ConfigurationBackupStore(
    context: Context,
    private val database: BridgeDatabase,
) {
    private val appContext = context.applicationContext
    private val activityPreferences = HealthActivityPreferences(appContext)
    private val automaticExport = AutomaticExportSettingsStore(appContext)
    private val profilePreferences = ProfilePreferences(appContext)

    suspend fun export(): String = withContext(Dispatchers.IO) {
        val profiles = database.localProfiles().getAll()
        val wppMappings = database.profileMappings().getAll()
        val heights = database.localProfiles().getAllHeightHistory()
        val activityMappings = activityPreferences.mappings()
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

        root.toString(2)
    }

    suspend fun validate(content: String) {
        withContext(Dispatchers.IO) { parse(content) }
    }

    suspend fun importBackup(content: String, mode: ConfigurationImportMode): ConfigurationImportSummary {
        val snapshot = withContext(Dispatchers.IO) { parse(content) }
        val profilesDao = database.localProfiles()
        val mappingsDao = database.profileMappings()

        val result = database.withTransaction {
            val existingProfiles = if (mode == ConfigurationImportMode.MERGE) profilesDao.getAll() else emptyList()
            val canonicalNames = linkedMapOf<String, String>()
            val importedProfiles = snapshot.profiles.map { imported ->
                val canonical = existingProfiles.firstOrNull {
                    it.name.equals(imported.name, ignoreCase = true)
                }?.name ?: imported.name
                canonicalNames[imported.name] = canonical
                imported.copy(name = canonical)
            }
            val validProfileNames = (existingProfiles + importedProfiles)
                .associateBy { it.name.lowercase() }
            val activeProfileNames = (existingProfiles + importedProfiles)
                .filterNot(LocalProfile::archived)
                .map { it.name.lowercase() }
                .toSet()
            val importedWppMappings = snapshot.wppMappings.mapNotNull { mapping ->
                val canonical = canonicalNames[mapping.localProfile]
                    ?: validProfileNames[mapping.localProfile.lowercase()]?.name
                canonical?.takeIf { it.lowercase() in activeProfileNames }
                    ?.let { mapping.copy(localProfile = it) }
            }
            val importedHeightChanges = snapshot.heightChanges.mapNotNull { change ->
                val canonical = canonicalNames[change.profileName]
                    ?: validProfileNames[change.profileName.lowercase()]?.name
                canonical?.let { change.copy(profileName = it) }
            }
            val importedActivityMappings = snapshot.activityMappings.mapNotNull { mapping ->
                val canonical = canonicalNames[mapping.profileName]
                    ?: validProfileNames[mapping.profileName.lowercase()]?.name
                val profile = canonical?.let { validProfileNames[it.lowercase()] }
                if (profile == null || profile.archived) null else mapping.copy(profileName = profile.name)
            }

            if (mode == ConfigurationImportMode.RESTORE) {
                profilesDao.deleteAll()
                mappingsDao.deleteAll()
                profilesDao.deleteAllHeightHistory()
            }
            profilesDao.upsertAll(importedProfiles)
            mappingsDao.upsertAll(importedWppMappings)
            profilesDao.insertHeightChanges(importedHeightChanges)

            val mergedActivityMappings = if (mode == ConfigurationImportMode.MERGE) {
                activityPreferences.mappings() + importedActivityMappings
            } else importedActivityMappings
            activityPreferences.replaceMappings(mergedActivityMappings)

            ConfigurationImportSummary(
                profiles = importedProfiles.size,
                wppMappings = importedWppMappings.size,
                heightChanges = importedHeightChanges.size,
                activityMappings = importedActivityMappings.size,
            )
        }

        if (mode == ConfigurationImportMode.RESTORE) {
            val prefs = snapshot.preferences
            automaticExport.setEnabled(prefs.automaticExportEnabled)
            automaticExport.setPolicy(prefs.automaticExportPolicy, prefs.automaticExportWindowMinutes)
            profilePreferences.setDefaultMode(prefs.defaultProfileMode)
            profilePreferences.setPinnedProfile(prefs.pinnedProfile)
            profilePreferences.setLastUsedProfile(prefs.lastUsedProfile)
            val language = AppLanguage.storage(appContext)
            language.savedTag = prefs.languageTag
            language.chosen = prefs.languageChosen
            if (prefs.languageChosen) {
                withContext(Dispatchers.Main) {
                    AppLanguagePolicy.normalize(prefs.languageTag)?.let { AppLanguage.set(appContext, it) }
                }
            }
        }
        return result
    }

    private fun parse(content: String): Snapshot {
        require(content.length <= MAX_BACKUP_CHARS) { "Backup file is too large." }
        val root = JSONObject(content)
        require(root.optInt("schema_version", -1) == SCHEMA_VERSION) { "Unsupported configuration backup version." }
        require(root.optString("data_type") == DATA_TYPE) { "This is not a configuration backup." }

        val profiles = root.getJSONArray("profiles").toObjects().map { row ->
            val name = row.getString("name").trim()
            require(name.isNotEmpty() && name.length <= 80) { "Invalid profile name in backup." }
            val height = row.nullableInt("height_cm")
            require(height == null || height in 100..250) { "Invalid profile height in backup." }
            LocalProfile(
                name = name,
                exportConsent = row.optBoolean("export_consent", false),
                autoExportEnabled = row.optBoolean("auto_export_enabled", false),
                archived = row.optBoolean("archived", false),
                heightCm = height,
                dateOfBirth = row.nullableString("date_of_birth"),
                biologicalSex = row.nullableString("biological_sex"),
                createdAtMillis = row.optLong("created_at_millis", System.currentTimeMillis()),
            )
        }
        require(profiles.map { it.name.lowercase() }.distinct().size == profiles.size) {
            "Backup contains duplicate profile names."
        }

        val profileNames = profiles.map { it.name.lowercase() }.toSet()
        val wppMappings = root.getJSONArray("wpp_mappings").toObjects().mapNotNull { row ->
            val sourceId = row.getLong("source_user_id")
            val profile = row.getString("local_profile").trim()
            if (sourceId <= 0L || profile.lowercase() !in profileNames) null
            else WppProfileMapping(sourceId, profile, row.optLong("created_at_millis", 0L))
        }
        val heights = root.getJSONArray("height_history").toObjects().mapNotNull { row ->
            val profile = row.getString("profile_name").trim()
            val height = row.nullableInt("height_cm")
            if (profile.lowercase() !in profileNames || height != null && height !in 100..250) null
            else ProfileHeightChange(
                profileName = profile,
                effectiveFromMillis = row.getLong("effective_from_millis"),
                heightCm = height,
                eventId = row.optString("event_id").takeIf(String::isNotBlank)
                    ?: java.util.UUID.randomUUID().toString(),
            )
        }
        val activityMappings = root.getJSONArray("activity_mappings").toObjects().mapNotNull { row ->
            val source = row.getString("source_key").trim()
            val profile = row.getString("profile_name").trim()
            val type = runCatching { ActivityRecordType.valueOf(row.getString("record_type")) }.getOrNull()
            if (source.isBlank() || profile.lowercase() !in profileNames || type == null) null
            else ActivitySourceMapping(source, type, profile)
        }
        val p = root.getJSONObject("preferences")
        val policy = runCatching {
            pl.local.withingsbridge.health.RepeatedWeighInPolicy.valueOf(
                p.optString("automatic_export_policy", "EVERY_WEIGH_IN"),
            )
        }.getOrDefault(pl.local.withingsbridge.health.RepeatedWeighInPolicy.EVERY_WEIGH_IN)
        val window = p.optInt("automatic_export_window_minutes", 10).coerceIn(5, 15)
        val languageTag = p.nullableString("language_tag")?.let(AppLanguagePolicy::normalize)
        return Snapshot(
            profiles = profiles,
            wppMappings = wppMappings,
            heightChanges = heights,
            activityMappings = activityMappings,
            preferences = PreferencesSnapshot(
                automaticExportEnabled = p.optBoolean("automatic_export_enabled", false),
                automaticExportPolicy = policy,
                automaticExportWindowMinutes = window,
                defaultProfileMode = p.nullableString("default_profile_mode"),
                pinnedProfile = p.nullableString("pinned_profile"),
                lastUsedProfile = p.nullableString("last_used_profile"),
                languageTag = languageTag,
                languageChosen = p.optBoolean("language_chosen", false),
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

    private fun JSONObject.nullableString(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf(String::isNotBlank)

    private fun JSONObject.nullableInt(key: String): Int? =
        if (isNull(key)) null else optInt(key)

    private fun JSONObject.putNullable(key: String, value: Any?): JSONObject =
        put(key, value ?: JSONObject.NULL)

    private companion object {
        const val SCHEMA_VERSION = 1
        const val DATA_TYPE = "withings_bridge_configuration"
        const val MAX_BACKUP_CHARS = 5_000_000
    }
}
