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
 * How a source was identified. Device-provider sources use this kind only when a supported platform API actually
 * reported the exact synthetic package name observed in a readable record. Unsupported devices keep app origins.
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
 * App-origin and device-provider observations of the same package deliberately share the `app:` mapping key,
 * because optional platform metadata must not orphan an existing mapping when it is unavailable on another scan.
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
            ActivitySourceKind.APP_ORIGIN, ActivitySourceKind.DEVICE_PROVIDER -> "app:$packageName"
            ActivitySourceKind.LEGACY_ON_DEVICE -> "legacy:$packageName"
            ActivitySourceKind.UNKNOWN -> "unknown"
        }

    val filterablePackage: String?
        get() = packageName.trim().takeIf { it.isNotEmpty() && kind != ActivitySourceKind.UNKNOWN }
}

/**
 * One filterable source and the activity record types observed for it. If an app reports more than one distinct
 * device, physical sub-devices cannot be separated safely with a data-origin filter and stay at this app level.
 */
internal data class ActivitySource(
    val identity: ActivitySourceIdentity,
    val recordTypes: Set<ActivityRecordType>,
    val installedLabel: String? = null,
    val distinctDeviceMetadataCount: Int = 0,
    val mixedDeviceMetadata: Boolean = false,
    val deviceMetadataIncomplete: Boolean = false,
    /** Descriptive only; never part of the stable source key or ownership inference. */
    val isCurrentDevice: Boolean = false,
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
    /** Only the requested and permitted activity types are presented; an absent permission is not shown as zero. */
    val includedRecordTypes: Set<ActivityRecordType> = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION),
)

/** Actual permission state read back from Health Connect, plus the installed history feature capability. */
internal data class ActivityPermissionState(
    val granted: Set<String> = emptySet(),
    val historyFeatureAvailable: Boolean = false,
) {
    val stepsGranted: Boolean get() = HealthActivityPolicy.PERMISSION_STEPS in granted
    val exerciseGranted: Boolean get() = HealthActivityPolicy.PERMISSION_EXERCISE in granted
    val historyGranted: Boolean get() = HealthActivityPolicy.PERMISSION_HISTORY in granted
    val hasAnyActivityPermission: Boolean get() = stepsGranted || exerciseGranted
}

/** One page returned by the small pagination helper used by every activity record loop. */
internal data class ActivityRecordPage<T>(val records: List<T>, val nextToken: String?)

/** End-of-pagination is represented by either null or an empty token by current Health Connect versions. */
internal fun nextActivityPageToken(token: String?): String? = token?.takeIf(String::isNotEmpty)

/**
 * Reads every page once, never sending a terminal null/empty token back to Health Connect. The block receives only
 * null (first request) or a non-empty continuation token.
 */
internal suspend fun <T> readAllActivityPages(fetch: suspend (String?) -> ActivityRecordPage<T>): List<T> {
    val all = mutableListOf<T>()
    var token: String? = null
    while (true) {
        val page = fetch(token)
        all += page.records
        token = nextActivityPageToken(page.nextToken) ?: return all
    }
}

/**
 * Pure activity rules. Health Connect is a shared device store, so a mapping is accepted only when it names one
 * existing local profile. This policy never reads a measurement, name, weight or step count to infer an owner.
 */
internal object HealthActivityPolicy {
    const val PERMISSION_STEPS = "android.permission.health.READ_STEPS"
    const val PERMISSION_EXERCISE = "android.permission.health.READ_EXERCISE"
    const val PERMISSION_HISTORY = "android.permission.health.READ_HEALTH_DATA_HISTORY"

    val basePermissions: Set<String> = setOf(PERMISSION_STEPS, PERMISSION_EXERCISE)

    fun permissionsForRecordTypes(recordTypes: Set<ActivityRecordType>): Set<String> = buildSet {
        if (ActivityRecordType.STEPS in recordTypes) add(PERMISSION_STEPS)
        if (ActivityRecordType.EXERCISE_SESSION in recordTypes) add(PERMISSION_EXERCISE)
    }

    /**
     * Central request/check policy. History is added only for a 90-day read with at least one selected activity type
     * and only when the installed Health Connect version reports the history feature. Base permissions are never
     * widened to a combined all-or-nothing request.
     */
    fun permissionsFor(
        window: ActivityWindow,
        recordTypes: Set<ActivityRecordType>,
        historyFeatureAvailable: Boolean = true,
    ): Set<String> = permissionsForRecordTypes(recordTypes) + if (
        window.needsHistoryPermission && recordTypes.isNotEmpty() && historyFeatureAvailable
    ) setOf(PERMISSION_HISTORY) else emptySet()

    fun missingPermissions(
        granted: Set<String>,
        window: ActivityWindow,
        recordTypes: Set<ActivityRecordType>,
        historyFeatureAvailable: Boolean = true,
    ): Set<String> = permissionsFor(window, recordTypes, historyFeatureAvailable) - granted

    fun readableRecordTypes(granted: Set<String>): Set<ActivityRecordType> = buildSet {
        if (PERMISSION_STEPS in granted) add(ActivityRecordType.STEPS)
        if (PERMISSION_EXERCISE in granted) add(ActivityRecordType.EXERCISE_SESSION)
    }

    fun historyPermissionRequired(
        window: ActivityWindow,
        recordTypes: Set<ActivityRecordType>,
        historyFeatureAvailable: Boolean,
    ): Boolean = window.needsHistoryPermission && recordTypes.isNotEmpty() && historyFeatureAvailable

    fun windowReadable(window: ActivityWindow, historyFeatureAvailable: Boolean): Boolean =
        !window.needsHistoryPermission || historyFeatureAvailable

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
    fun discoverSources(
        samples: List<ActivitySourceSample>,
        platformDeviceSources: Map<String, PlatformDeviceSourceInfo> = emptyMap(),
        currentDevicePackage: String? = null,
    ): List<ActivitySource> = samples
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
            val reportedDevice = deviceKeys.singleOrNull()?.takeIf { !hasMissingDeviceMetadata }?.let { key ->
                val parts = key.split('|')
                Triple(parts.getOrNull(0)?.toIntOrNull(), parts.getOrNull(1)?.takeIf(String::isNotEmpty), parts.getOrNull(2)?.takeIf(String::isNotEmpty))
            }
            val platform = platformDeviceSources[packageName]
            val current = packageName.isNotEmpty() && packageName == currentDevicePackage
            val kind = when {
                packageName.isEmpty() -> ActivitySourceKind.UNKNOWN
                packageName == "android" -> ActivitySourceKind.LEGACY_ON_DEVICE
                platform != null || current -> ActivitySourceKind.DEVICE_PROVIDER
                else -> ActivitySourceKind.APP_ORIGIN
            }
            ActivitySource(
                identity = ActivitySourceIdentity(
                    kind = kind,
                    packageName = packageName,
                    deviceType = platform?.deviceType ?: reportedDevice?.first,
                    manufacturer = platform?.manufacturer ?: reportedDevice?.second,
                    model = platform?.model ?: reportedDevice?.third,
                    displayName = platform?.displayName,
                ),
                recordTypes = recordTypes,
                distinctDeviceMetadataCount = deviceKeys.size,
                mixedDeviceMetadata = deviceKeys.size > 1,
                deviceMetadataIncomplete = hasMissingDeviceMetadata && deviceKeys.isNotEmpty(),
                isCurrentDevice = current,
            )
        }
        .sortedWith(compareBy<ActivitySource>({ it.identity.kind.ordinal }, { it.identity.packageName }))

    /**
     * Replaces only record types that were actually scanned. Sources and mappings for an ungranted type are retained
     * unchanged, so a partial permission grant cannot look like a disappearance or erase a mapping.
     */
    fun mergeSourceScan(
        previous: List<ActivitySource>,
        discovered: List<ActivitySource>,
        scannedTypes: Set<ActivityRecordType>,
    ): List<ActivitySource> {
        if (scannedTypes.isEmpty()) return previous
        val merged = previous.mapNotNull { source ->
            val retainedTypes = source.recordTypes - scannedTypes
            source.copy(recordTypes = retainedTypes).takeIf { retainedTypes.isNotEmpty() }
        }.associateByTo(linkedMapOf()) { it.key }
        discovered.forEach { source ->
            val retained = merged[source.key]
            merged[source.key] = if (retained == null) source else source.copy(
                recordTypes = retained.recordTypes + source.recordTypes,
                installedLabel = source.installedLabel ?: retained.installedLabel,
            )
        }
        return merged.values.sortedWith(compareBy({ it.identity.kind.ordinal }, { it.identity.packageName }))
    }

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
        includedRecordTypes: Set<ActivityRecordType> = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION),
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
            includedRecordTypes = includedRecordTypes,
        )
    }

    private val mappingOrder = compareBy<ActivitySourceMapping>(
        { it.recordType.ordinal },
        { it.sourceKey },
    )
}
