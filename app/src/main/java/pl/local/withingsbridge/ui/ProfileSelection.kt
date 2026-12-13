package pl.local.withingsbridge.ui

import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.MeasurementEntity

/** Which measurements a screen shows: one named local profile, or the bucket of unassigned (and guest) readings. */
internal sealed interface ProfileSelection {
    data class Named(val name: String) : ProfileSelection
    data object Unassigned : ProfileSelection
}

internal object ProfileSelectionLogic {
    const val UNASSIGNED_KEY = "\u0001unassigned"

    /**
     * Resolves a persisted key against the current profile list. The key survives profile list refreshes: it is only
     * replaced when the profile it names no longer exists.
     */
    fun resolve(key: String?, profiles: List<LocalProfile>): ProfileSelection {
        if (key == UNASSIGNED_KEY) return ProfileSelection.Unassigned
        if (key != null) profiles.firstOrNull { it.name.equals(key, ignoreCase = true) }?.let { return ProfileSelection.Named(it.name) }
        return profiles.firstOrNull()?.let { ProfileSelection.Named(it.name) } ?: ProfileSelection.Unassigned
    }

    fun keyOf(selection: ProfileSelection): String = when (selection) {
        is ProfileSelection.Named -> selection.name
        ProfileSelection.Unassigned -> UNASSIGNED_KEY
    }

    fun filter(records: List<MeasurementEntity>, selection: ProfileSelection): List<MeasurementEntity> = when (selection) {
        is ProfileSelection.Named -> records.filter { it.manualProfile.equals(selection.name, ignoreCase = true) }
        ProfileSelection.Unassigned -> records.filter { it.manualProfile.isNullOrBlank() }
    }
}
