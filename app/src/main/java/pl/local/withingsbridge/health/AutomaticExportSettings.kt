package pl.local.withingsbridge.health

import android.content.Context

data class AutomaticExportSettings(
    val enabled: Boolean = false,
    val policy: RepeatedWeighInPolicy = RepeatedWeighInPolicy.EVERY_WEIGH_IN,
    val windowMinutes: Int = 10,
)

class AutomaticExportSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun read() = AutomaticExportSettings(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        policy = runCatching { RepeatedWeighInPolicy.valueOf(prefs.getString(KEY_POLICY, null) ?: "") }
            .getOrDefault(RepeatedWeighInPolicy.EVERY_WEIGH_IN),
        windowMinutes = prefs.getInt(KEY_WINDOW, 10).coerceIn(5, 15),
    )

    fun setEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_ENABLED, enabled).apply() }

    fun setPolicy(policy: RepeatedWeighInPolicy, windowMinutes: Int) {
        prefs.edit()
            .putString(KEY_POLICY, policy.name)
            .putInt(KEY_WINDOW, windowMinutes.coerceIn(5, 15))
            .apply()
    }

    companion object {
        private const val PREFERENCES = "automatic_export_settings"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_POLICY = "policy"
        private const val KEY_WINDOW = "window_minutes"
    }
}
