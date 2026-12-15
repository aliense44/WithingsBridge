package pl.local.withingsbridge.health

import android.content.Context
import androidx.core.content.edit

/**
 * App-private mapping for the optional activity context. It is intentionally not in Room and never rewrites scale,
 * export or WPP records. One device can be mapped to at most one local profile.
 */
internal class HealthActivityPreferences(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun deviceProfile(): String? = preferences.getString(KEY_DEVICE_PROFILE, null)

    fun setDeviceProfile(profileName: String?) {
        preferences.edit {
            if (profileName.isNullOrBlank()) remove(KEY_DEVICE_PROFILE)
            else putString(KEY_DEVICE_PROFILE, profileName)
        }
    }

    private companion object {
        const val FILE_NAME = "health_activity_preferences"
        const val KEY_DEVICE_PROFILE = "device_profile"
    }
}
