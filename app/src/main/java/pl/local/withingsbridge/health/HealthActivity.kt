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

/** The two activity record types this feature reads. They are mapped independently. */
internal enum class ActivityRecordType {
    STEPS,
    EXERCISE_SESSION,
}

/**
 * How a source was identified. Device-provider sources can only use this kind when a supported platform API
 * actually reported the synthetic package name; this build keeps that API optional and falls back to app origins.
 */
internal enum class ActivitySourceKind {
    APP_ORIGIN,
    DEVICE_PROVIDER,
    LEGACY_ON_DEVICE,
    UNKNOWN,
}

/**
 * Stable, non-sensitive source identity. Device metadata is descriptive only: the packaged Health Connect client
 * can filter reads by data origin, not by physical device, so it is never used as a separate mapping scope.
 */
internal data class ActivitySourceIdentity(
    val kind: ActivitySourceKind,
    val packageName: String,
    val deviceType: Int? = null,
    val manufacturer: String? = null,
    val model: String? = null,
    val displayName: String? = null,
) {
    val key: String
        get() = when (kind) {
            ActivitySourceKind.APP_ORIGIN -> "app:$packageName"
            ActivitySourceKind.DEVICE_PROVIDER -> "device:$packageName"
            ActivitySourceKind.LEGACY_ON_DEVICE -> "legacy:$packageName"
            ActivitySourceKind.UNKNOWN -> "unknown"
        }

    val filterablePackage: String?
        get() = packageName.trim().takeIf { it.isNotEmpty() && kind != ActivitySourceKind.UNKNOWN }
}

/**
 * One app-origin source and the activity record types observed for it. If an app reports more than one distinct
 * device, physical sub-devices cannot be separated safely with a data-origin filter and stay at this app level.
 */
internal data class ActivitySource(
    val identity: ActivitySourceIdentity,
    val recordTypes: Set<ActivityRecordType>,
    val installedLabel: String? = null,
    val distinctDeviceMetadataCount: Int = 0,
    val mixedDeviceMetadata: Boolean = false,
    val deviceMetadataIncomplete: Boolean = false,
) {
    val key: String get() = identity.key
    val filterablePackage: String? get() = identity.filterablePackage
}

/** Raw source observations from permitted records. No user or measurement data is used to build an identity. */
internal data class ActivitySourceSample(
    val packageName: String?,
    val recordType: ActivityRecordType,
    val deviceType: Int? = null,
    val manufacturer: String? = null,
    val model: String? = null,
)

/** A single explicit source-to-profile assignment. A null profile means unassigned and is not persisted. */
internal data class ActivitySourceMapping(
    val sourceKey: String,
    val recordType: ActivityRecordType,
    val profileName: String,
)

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

    /**
     * Groups observations by the most specific source the read API can actually filter. A package is one source,
     * even when device metadata differs, because dataOriginFilter cannot target a physical sub-device. Package
     * names are never merged because labels or device names happen to match.
     */
    fun discoverSources(samples: List<ActivitySourceSample>): List<ActivitySource> = samples
        .groupBy { it.packageName?.trim().orEmpty() }
        .map { (packageName, observations) ->
            val recordTypes = observations.mapTo(mutableSetOf()) { it.recordType }
            val deviceKeys = observations.mapNotNull { sample ->
                val type = sample.deviceType
                val manufacturer = sample.manufacturer?.trim()?.takeIf(String::isNotEmpty)
                val model = sample.model?.trim()?.takeIf(String::isNotEmpty)
                if (type == null && manufacturer == null && model == null) null
                else listOf(type?.toString().orEmpty(), manufacturer.orEmpty(), model.orEmpty()).joinToString("|")
            }.toSet()
            val hasMissingDeviceMetadata = observations.any { sample ->
                sample.deviceType == null && sample.manufacturer.isNullOrBlank() && sample.model.isNullOrBlank()
            }
            val singleDevice = deviceKeys.singleOrNull()?.takeIf { !hasMissingDeviceMetadata }?.let { key ->
                val parts = key.split('|')
                Triple(parts.getOrNull(0)?.toIntOrNull(), parts.getOrNull(1)?.takeIf(String::isNotEmpty), parts.getOrNull(2)?.takeIf(String::isNotEmpty))
            }
            val kind = when {
                packageName.isEmpty() -> ActivitySourceKind.UNKNOWN
                packageName == "android" -> ActivitySourceKind.LEGACY_ON_DEVICE
                else -> ActivitySourceKind.APP_ORIGIN
            }
            ActivitySource(
                identity = ActivitySourceIdentity(
                    kind = kind,
                    packageName = packageName,
                    deviceType = singleDevice?.first,
                    manufacturer = singleDevice?.second,
                    model = singleDevice?.third,
                ),
                recordTypes = recordTypes,
                distinctDeviceMetadataCount = deviceKeys.size,
                mixedDeviceMetadata = deviceKeys.size > 1,
                deviceMetadataIncomplete = hasMissingDeviceMetadata && deviceKeys.isNotEmpty(),
            )
        }
        .sortedWith(compareBy<ActivitySource>({ it.identity.kind.ordinal }, { it.identity.packageName }))

    /** Adds a display label when PackageManager can see the package; package visibility is not broadened. */
    fun withInstalledLabels(sources: List<ActivitySource>, labelForPackage: (String) -> String?): List<ActivitySource> =
        sources.map { source ->
            val packageName = source.identity.packageName
            source.copy(installedLabel = packageName.takeIf(String::isNotEmpty)?.let(labelForPackage))
        }

    /**
     * Applies one explicit choice. A source/record-type identity exists at most once, and a profile has at most one
     * STEPS source because this build does not manually add multiple step streams. Exercise sources may be several.
     */
    fun assignMapping(
        existing: List<ActivitySourceMapping>,
        sourceKey: String,
        recordType: ActivityRecordType,
        profileName: String?,
    ): List<ActivitySourceMapping> {
        val withoutIdentity = existing.filterNot { it.sourceKey == sourceKey && it.recordType == recordType }
        val wanted = profileName?.trim()?.takeIf(String::isNotEmpty)
            ?: return withoutIdentity.sortedWith(mappingOrder)
        val withoutOtherPrimarySteps = if (recordType == ActivityRecordType.STEPS) {
            withoutIdentity.filterNot {
                it.recordType == ActivityRecordType.STEPS && it.profileName.equals(wanted, ignoreCase = true)
            }
        } else withoutIdentity
        return (withoutOtherPrimarySteps + ActivitySourceMapping(sourceKey, recordType, wanted))
            .sortedWith(mappingOrder)
    }

    fun mappingFor(mappings: List<ActivitySourceMapping>, sourceKey: String, recordType: ActivityRecordType): String? =
        mappings.firstOrNull { it.sourceKey == sourceKey && it.recordType == recordType }?.profileName

    fun unresolvedMapping(mapping: ActivitySourceMapping, profiles: List<LocalProfile>): Boolean =
        mappedProfile(mapping.profileName, profiles) == null

    /** Several step sources assigned across profiles may be copies; this is a warning, never proof about people. */
    fun hasPotentialCrossProfileStepDuplicates(
        mappings: List<ActivitySourceMapping>,
        profiles: List<LocalProfile>,
    ): Boolean = mappings
        .filter { it.recordType == ActivityRecordType.STEPS && !unresolvedMapping(it, profiles) }
        .map { it.sourceKey }
        .distinct()
        .size > 1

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

    private val mappingOrder = compareBy<ActivitySourceMapping>(
        { it.recordType.ordinal },
        { it.sourceKey },
    )
}
