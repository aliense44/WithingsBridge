package pl.local.withingsbridge.ui

import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.ProfileHeightChange

internal data class HistoricalProfileRetention(
    val profiles: List<LocalProfile>,
    val heightChanges: List<ProfileHeightChange>,
)

internal data class MeasurementProfileReferencePlan(
    val canonicalNames: Map<String, String>,
    val profilesToCreate: List<LocalProfile>,
) {
    fun canonicalName(profileName: String?): String? = profileName
        ?.trim()
        ?.takeIf(String::isNotEmpty)
        ?.let { canonicalNames[it.lowercase()] ?: it }
}

/**
 * Keeps profile references from becoming dangling when a backup restores only part of the local state.
 * Any profile reconstructed from a measurement reference is archived and has no export consent.
 */
internal object BackupProfilePolicy {
    fun retainHistoricalProfiles(
        referencedNames: List<String>,
        existingProfiles: List<LocalProfile>,
        importedProfiles: List<LocalProfile>,
        existingHeightHistory: List<ProfileHeightChange>,
    ): HistoricalProfileRetention {
        val importedNames = importedProfiles.mapTo(mutableSetOf()) { it.name.lowercase() }
        val existingByName = existingProfiles.associateBy { it.name.lowercase() }
        val retainedNames = referencedNames
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinctBy { it.lowercase() }
            .filterNot { it.lowercase() in importedNames }

        val retainedProfiles = retainedNames.map { name ->
            existingByName[name.lowercase()]?.copy(
                archived = true,
                exportConsent = false,
                autoExportEnabled = false,
            ) ?: LocalProfile(
                name = name,
                exportConsent = false,
                autoExportEnabled = false,
                archived = true,
            )
        }
        val canonicalNames = retainedProfiles.associate { it.name.lowercase() to it.name }
        val retainedHeights = existingHeightHistory.mapNotNull { change ->
            canonicalNames[change.profileName.lowercase()]?.let { canonical ->
                change.copy(profileName = canonical)
            }
        }
        return HistoricalProfileRetention(retainedProfiles, retainedHeights)
    }

    fun planMeasurementReferences(
        referencedNames: List<String?>,
        existingProfiles: List<LocalProfile>,
    ): MeasurementProfileReferencePlan {
        val canonicalNames = existingProfiles.associate { it.name.lowercase() to it.name }.toMutableMap()
        val missingProfiles = linkedMapOf<String, LocalProfile>()
        referencedNames.filterNotNull().forEach { rawName ->
            val name = rawName.trim()
            require(name.isNotEmpty() && name.length <= 80) {
                "Invalid profile assignment in measurement backup."
            }
            val key = name.lowercase()
            if (key !in canonicalNames) {
                val archivedProfile = LocalProfile(
                    name = name,
                    exportConsent = false,
                    autoExportEnabled = false,
                    archived = true,
                )
                canonicalNames[key] = name
                missingProfiles[key] = archivedProfile
            }
        }
        return MeasurementProfileReferencePlan(canonicalNames, missingProfiles.values.toList())
    }
}
