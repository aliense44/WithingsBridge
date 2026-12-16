package pl.local.withingsbridge.health

import android.content.Context
import androidx.core.content.edit

/**
 * App-private source mappings for the optional activity context. It is intentionally not in Room and never rewrites
 * scale, export or WPP records. A mapping is keyed by stable source key plus record type.
 */
internal class HealthActivityPreferences(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    /** The old device-wide value is read only as a pending migration note and is never applied globally. */
    fun legacyDeviceProfile(): String? = preferences.getString(KEY_LEGACY_DEVICE_PROFILE, null)
        ?.trim()
        ?.takeIf(String::isNotEmpty)

    fun clearLegacyDeviceProfile() {
        preferences.edit { remove(KEY_LEGACY_DEVICE_PROFILE) }
    }

    fun mappings(): List<ActivitySourceMapping> = preferences.all.keys.asSequence()
        .filter { it.startsWith(MAPPING_PREFIX) }
        .mapNotNull { key ->
            val parts = key.removePrefix(MAPPING_PREFIX).split('|', limit = 2)
            val recordType = parts.getOrNull(0)?.let { runCatching { ActivityRecordType.valueOf(it) }.getOrNull() }
            val sourceKey = parts.getOrNull(1)?.takeIf(String::isNotEmpty)
            val profileName = preferences.getString(key, null)?.trim()?.takeIf(String::isNotEmpty)
            if (recordType != null && sourceKey != null && profileName != null) {
                ActivitySourceMapping(sourceKey, recordType, profileName)
            } else null
        }
        .sortedWith(compareBy({ it.recordType.ordinal }, { it.sourceKey }))
        .toList()

    /** Stores one explicit choice, enforcing unique source/type identities and one STEPS source per profile. */
    fun assignMapping(sourceKey: String, recordType: ActivityRecordType, profileName: String?) {
        val updated = HealthActivityPolicy.assignMapping(mappings(), sourceKey, recordType, profileName)
        val oldMappingKeys = preferences.all.keys.filter { it.startsWith(MAPPING_PREFIX) }
        preferences.edit {
            oldMappingKeys.forEach(::remove)
            updated.forEach { mapping ->
                putString(mappingKey(mapping.recordType, mapping.sourceKey), mapping.profileName)
            }
        }
    }

    fun clearMappings() {
        val oldMappingKeys = preferences.all.keys.filter { it.startsWith(MAPPING_PREFIX) }
        preferences.edit { oldMappingKeys.forEach(::remove) }
    }

    /** Replaces or merges a validated backup list while re-applying the normal one-source-per-profile policy. */
    fun replaceMappings(mappings: List<ActivitySourceMapping>) {
        val normalized = mappings.fold(emptyList<ActivitySourceMapping>()) { current, mapping ->
            HealthActivityPolicy.assignMapping(current, mapping.sourceKey, mapping.recordType, mapping.profileName)
        }
        val oldMappingKeys = preferences.all.keys.filter { it.startsWith(MAPPING_PREFIX) }
        preferences.edit {
            oldMappingKeys.forEach(::remove)
            normalized.forEach { mapping ->
                putString(mappingKey(mapping.recordType, mapping.sourceKey), mapping.profileName)
            }
        }
    }

    /** Keeps explicit source mappings attached to the same person when the user renames that profile. */
    fun renameProfile(oldName: String, newName: String) {
        val mappingUpdates = preferences.all.entries
            .filter { (key, value) -> key.startsWith(MAPPING_PREFIX) && value is String && value.equals(oldName, ignoreCase = true) }
            .map { (key, _) -> key }
        val legacyMatches = legacyDeviceProfile()?.equals(oldName, ignoreCase = true) == true
        preferences.edit {
            mappingUpdates.forEach { key -> putString(key, newName) }
            if (legacyMatches) putString(KEY_LEGACY_DEVICE_PROFILE, newName)
        }
    }

    fun lastSourceScanMillis(): Long? = preferences.getLong(KEY_LAST_SOURCE_SCAN, 0L).takeIf { it > 0L }

    fun setLastSourceScanMillis(millis: Long) {
        preferences.edit { putLong(KEY_LAST_SOURCE_SCAN, millis.coerceAtLeast(0L)) }
    }

    private fun mappingKey(recordType: ActivityRecordType, sourceKey: String): String =
        "$MAPPING_PREFIX${recordType.name}|$sourceKey"

    private companion object {
        const val FILE_NAME = "health_activity_preferences"
        const val KEY_LEGACY_DEVICE_PROFILE = "device_profile"
        const val KEY_LAST_SOURCE_SCAN = "last_source_scan_millis"
        const val MAPPING_PREFIX = "mapping|"
    }
}
