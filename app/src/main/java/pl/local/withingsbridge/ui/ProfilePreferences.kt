package pl.local.withingsbridge.ui

import android.content.Context
import androidx.core.content.edit
import pl.local.withingsbridge.data.LocalProfile

/**
 * Small installation-level preferences for profile presentation. They intentionally stay outside Room: choosing a
 * default profile or pinning one in the chooser must never rewrite measurements, WPP mappings or export consents.
 */
internal class ProfilePreferences(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun defaultMode(): String? = preferences.getString(KEY_DEFAULT_MODE, null)

    fun setDefaultMode(mode: String?) {
        preferences.edit {
            if (mode == null) remove(KEY_DEFAULT_MODE) else putString(KEY_DEFAULT_MODE, mode)
        }
    }

    fun pinnedProfile(): String? = preferences.getString(KEY_PINNED_PROFILE, null)

    fun setPinnedProfile(profileName: String?) {
        preferences.edit {
            if (profileName == null) remove(KEY_PINNED_PROFILE) else putString(KEY_PINNED_PROFILE, profileName)
        }
    }

    fun lastUsedProfile(): String? = preferences.getString(KEY_LAST_USED_PROFILE, null)

    fun setLastUsedProfile(profileName: String?) {
        preferences.edit {
            if (profileName == null) remove(KEY_LAST_USED_PROFILE) else putString(KEY_LAST_USED_PROFILE, profileName)
        }
    }

    private companion object {
        const val FILE_NAME = "profile_display_preferences"
        const val KEY_DEFAULT_MODE = "default_mode"
        const val KEY_PINNED_PROFILE = "pinned_profile"
        const val KEY_LAST_USED_PROFILE = "last_used_profile"
    }
}

/** Pure profile ordering and startup selection rules, kept testable without Android or Compose. */
internal object ProfilePreferenceLogic {
    const val LAST_USED = "\u0001last_used"

    /** A fixed default wins, then the last active profile, then the pinned profile, then the database order. */
    fun initialKey(
        defaultMode: String?,
        lastUsedProfile: String?,
        pinnedProfile: String?,
        profiles: List<LocalProfile>,
    ): String? {
        val active = profiles.filterNot(LocalProfile::archived)
        if (active.isEmpty()) return null
        val fixed = defaultMode?.takeUnless { it == LAST_USED }
        fixed?.let { wanted -> active.firstOrNull { it.name.equals(wanted, ignoreCase = true) }?.let { return it.name } }
        lastUsedProfile?.let { wanted -> active.firstOrNull { it.name.equals(wanted, ignoreCase = true) }?.let { return it.name } }
        pinnedProfile?.let { wanted -> active.firstOrNull { it.name.equals(wanted, ignoreCase = true) }?.let { return it.name } }
        return active.first().name
    }

    /** The chosen pin is first; all remaining profiles keep the existing database order. */
    fun order(profiles: List<LocalProfile>, pinnedProfile: String?): List<LocalProfile> {
        val active = profiles.filterNot(LocalProfile::archived)
        val pinned = pinnedProfile?.let { wanted -> active.firstOrNull { it.name.equals(wanted, ignoreCase = true) } }
            ?: return active
        return listOf(pinned) + active.filterNot { it.name.equals(pinned.name, ignoreCase = true) }
    }

    fun isFixed(defaultMode: String?): Boolean = defaultMode != null && defaultMode != LAST_USED
}
