package pl.local.withingsbridge.health

import pl.local.withingsbridge.data.LocalProfile

/** User-selectable activity windows. Activity is descriptive context, never a body-composition reference. */
internal enum class ActivityWindow(val days: Int) {
    DAYS_7(7),
    DAYS_30(30),
    DAYS_90(90);

    val needsHistoryPermission: Boolean get() = days > 30

    companion object {
        fun fromDays(days: Int): ActivityWindow = entries.firstOrNull { it.days == days } ?: DAYS_30
    }
}

/** A de-duplicated exercise session, reduced to the fields needed for a descriptive summary. */
internal data class ActivitySessionKey(
    val startMillis: Long,
    val endMillis: Long,
    val exerciseType: Int,
)

internal data class ActivityWindowSummary(
    val windowDays: Int,
    val totalSteps: Long,
    val averageStepsPerDay: Long,
    val exerciseSessions: Int,
    val workoutMinutes: Long,
    val activeDays: Int,
    /** Always null with the packaged Health Connect client: ActivityIntensityRecord is not in 1.1.0. */
    val moderateVigorousMinutes: Long? = null,
    val dataOriginPackages: Set<String> = emptySet(),
)

/**
 * Pure activity rules. Health Connect is a shared device store, so a mapping is accepted only when it names one
 * existing local profile. This policy never reads a measurement, name, weight or step count to infer an owner.
 */
internal object HealthActivityPolicy {
    const val PERMISSION_STEPS = "android.permission.health.READ_STEPS"
    const val PERMISSION_EXERCISE = "android.permission.health.READ_EXERCISE"
    const val PERMISSION_HISTORY = "android.permission.health.READ_HEALTH_DATA_HISTORY"

    val basePermissions: Set<String> = setOf(PERMISSION_STEPS, PERMISSION_EXERCISE)
    val allPermissions: Set<String> = basePermissions + PERMISSION_HISTORY

    fun permissionsFor(window: ActivityWindow): Set<String> =
        if (window.needsHistoryPermission) allPermissions else basePermissions

    /**
     * Only an explicit, exact profile name is accepted. No profile means device-level/unassigned data, not a guess.
     * A stale name is also unassigned so archived or removed profiles cannot receive shared-device activity.
     */
    fun mappedProfile(mappedName: String?, profiles: List<LocalProfile>): String? {
        val wanted = mappedName?.trim()?.takeIf(String::isNotEmpty) ?: return null
        return profiles.firstOrNull { !it.archived && it.name.equals(wanted, ignoreCase = true) }?.name
    }

    /** Health Connect can contain the same workout from more than one writer; count identical intervals once. */
    fun distinctSessions(sessions: List<ActivitySessionKey>): List<ActivitySessionKey> = sessions.distinct()

    fun summarize(
        window: ActivityWindow,
        totalSteps: Long,
        activeDays: Int,
        sessions: List<ActivitySessionKey>,
        workoutMinutes: Long,
        dataOriginPackages: Set<String> = emptySet(),
    ): ActivityWindowSummary {
        val safeTotal = totalSteps.coerceAtLeast(0)
        val safeDays = activeDays.coerceIn(0, window.days)
        return ActivityWindowSummary(
            windowDays = window.days,
            totalSteps = safeTotal,
            averageStepsPerDay = safeTotal / window.days.coerceAtLeast(1),
            exerciseSessions = distinctSessions(sessions).size,
            workoutMinutes = workoutMinutes.coerceAtLeast(0),
            activeDays = safeDays,
            moderateVigorousMinutes = null,
            dataOriginPackages = dataOriginPackages,
        )
    }
}
