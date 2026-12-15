package pl.local.withingsbridge.health

import java.util.IdentityHashMap
import pl.local.withingsbridge.data.LocalProfile
import kotlin.coroutines.cancellation.CancellationException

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
    /** True when the granted-permission read failed, so an empty grant is not proof that nothing was granted. */
    val grantedReadFailed: Boolean = false,
) {
    val stepsGranted: Boolean get() = HealthActivityPolicy.PERMISSION_STEPS in granted
    val exerciseGranted: Boolean get() = HealthActivityPolicy.PERMISSION_EXERCISE in granted
    val historyGranted: Boolean get() = HealthActivityPolicy.PERMISSION_HISTORY in granted
    val hasAnyActivityPermission: Boolean get() = stepsGranted || exerciseGranted
}

/** Distinguishes a user-facing missing permission from a permission read that failed for another reason. */
internal enum class ActivityPermissionNotice {
    PERMISSION_MISSING,
    PERMISSION_READ_FAILED,
}

internal fun activityPermissionNotice(state: ActivityPermissionState): ActivityPermissionNotice =
    if (state.grantedReadFailed) {
        ActivityPermissionNotice.PERMISSION_READ_FAILED
    } else {
        ActivityPermissionNotice.PERMISSION_MISSING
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

/** Ordered stages of the optional activity scan. Each stage is allowed to fail on its own. */
internal enum class ActivityScanStage {
    PERMISSIONS,
    RECORD_READ,
    SOURCE_METADATA,
}

/** Runtime details attached to a scan failure. Supplied by the platform layer so this file stays Android-free. */
internal data class ActivityScanEnvironment(
    val apiLevel: Int? = null,
    val extensionLevel: Int? = null,
)

/** One failed scan step. It carries no measurement, profile name, data-origin value or user identifier. */
internal data class ActivityScanFailure(
    val stage: ActivityScanStage,
    val method: String,
    val recordType: ActivityRecordType?,
    val exceptionClass: String,
    val message: String?,
    val stackTrace: String,
    val environment: ActivityScanEnvironment,
)

/** Discovered sources plus every failed step, so a partial scan is never reported as a clean success. */
internal data class ActivitySourceScan(
    val sources: List<ActivitySource>,
    val failures: List<ActivityScanFailure> = emptyList(),
    /** Only a record type whose read returned normally may replace earlier observations of that type. */
    val successfullyScannedTypes: Set<ActivityRecordType> = emptySet(),
)

/** How complete one source scan was. A single failed type or stage is never reported as a full success. */
internal enum class ActivityScanStatus {
    FULL_SUCCESS,
    PARTIAL_TYPES,
    PARTIAL_WITH_ERROR,
    TOTAL_FAILURE,
    NOTHING_AVAILABLE,
}

internal data class ActivityScanOutcome(
    val sources: List<ActivitySource>,
    val status: ActivityScanStatus,
)

/**
 * Applies one scan to the sources already on screen. Only record types that were read without an exception are
 * merged, so a failed or unpermitted type keeps its earlier sources and every stored mapping stays untouched. A
 * metadata failure is reported in the status but cannot invalidate a successful record read.
 */
internal fun applyActivityScan(
    previous: List<ActivitySource>,
    scan: ActivitySourceScan,
): ActivityScanOutcome = ActivityScanOutcome(
    sources = HealthActivityPolicy.mergeSourceScan(
        previous = previous,
        discovered = scan.sources,
        scannedTypes = scan.successfullyScannedTypes,
    ),
    status = when {
        scan.successfullyScannedTypes.isEmpty() && scan.failures.isEmpty() -> ActivityScanStatus.NOTHING_AVAILABLE
        scan.successfullyScannedTypes.isEmpty() -> ActivityScanStatus.TOTAL_FAILURE
        scan.failures.isNotEmpty() -> ActivityScanStatus.PARTIAL_WITH_ERROR
        scan.successfullyScannedTypes.containsAll(ActivityRecordType.entries) -> ActivityScanStatus.FULL_SUCCESS
        else -> ActivityScanStatus.PARTIAL_TYPES
    },
)

/**
 * De-identifies free text taken from an exception message. An exception message can echo the values that were
 * passed to the platform, so decimal values, long digit runs, identifier-shaped tokens and e-mail shapes are
 * masked before anything reaches the diagnostics journal. Stack frames carry only class and method names.
 */
internal object ActivityDiagnosticText {
    private const val MAX_MESSAGE_LENGTH = 400
    private val EMAIL = Regex("[^\\s@]+@[^\\s@]+")
    private val ID_LIKE = Regex("(?<![0-9A-Za-z])[0-9A-Fa-f]{8,}(?![0-9A-Za-z])")
    private val DECIMAL = Regex("\\d+[.,]\\d+")
    private val LONG_DIGITS = Regex("\\d{3,}")
    private val WHITESPACE = Regex("\\s+")

    fun scrub(message: String?): String? {
        val raw = message?.trim()?.takeIf(String::isNotEmpty) ?: return null
        return EMAIL.replace(raw, "<email>")
            .let { DECIMAL.replace(it, "<n>") }
            .let { LONG_DIGITS.replace(it, "<n>") }
            .let { ID_LIKE.replace(it, "<id>") }
            .let { WHITESPACE.replace(it, " ") }
            .take(MAX_MESSAGE_LENGTH)
    }
}

/**
 * Records the class and stack frames of the exception, its cause chain and every suppressed exception. Messages of
 * causes are never copied, only class names and frames, and an identity check stops a cyclic chain instead of
 * recursing forever.
 */
internal fun activityStackTrace(error: Throwable): String {
    val visited = IdentityHashMap<Throwable, Boolean>()
    val lines = mutableListOf<String>()

    fun append(label: String, throwable: Throwable, depth: Int) {
        if (visited.put(throwable, true) != null) {
            lines += label + ".class=<cycle>"
            return
        }
        lines += label + ".class=" + throwable.javaClass.name
        throwable.stackTrace.forEach { frame -> lines += label + ".frame: " + frame.toString() }
        throwable.suppressed.forEachIndexed { index, suppressed ->
            append(label + ".suppressed[" + (index + 1) + "]", suppressed, depth + 1)
        }
        throwable.cause?.let { cause -> append("cause[" + (depth + 1) + "]", cause, depth + 1) }
    }

    append("exception", error, 0)
    return lines.joinToString("\n")
}

internal fun activityScanFailure(
    stage: ActivityScanStage,
    method: String,
    recordType: ActivityRecordType?,
    error: Throwable,
    environment: ActivityScanEnvironment,
): ActivityScanFailure = ActivityScanFailure(
    stage = stage,
    method = method,
    recordType = recordType,
    exceptionClass = error.javaClass.name,
    message = ActivityDiagnosticText.scrub(error.message),
    stackTrace = activityStackTrace(error),
    environment = environment,
)

internal object ActivityScanDiagnostics {
    private const val PREFIX = "Health Connect activity: "
    private const val NO_RECORD_TYPE = "none"

    /**
     * One summary line plus one line per stack frame. The journal flattens and bounds each entry, so splitting the
     * trace keeps every frame visible instead of truncating a single long line.
     */
    fun lines(failure: ActivityScanFailure): List<String> {
        val summary = buildString {
            append(PREFIX).append("stage failed; stage=").append(failure.stage.name)
            append("; method=").append(failure.method)
            append("; record_type=").append(failure.recordType?.name ?: NO_RECORD_TYPE)
            append("; api=").append(failure.environment.apiLevel?.toString() ?: "unknown")
            append("; u_extension=").append(failure.environment.extensionLevel?.toString() ?: "unknown")
            append("; exception=").append(failure.exceptionClass)
            append("; message=").append(failure.message ?: "(none)")
            append("; no activity values logged.")
        }
        val trace = failure.stackTrace.lineSequence()
            .map { line -> line.trim() }
            .filter { line -> line.isNotEmpty() }
            .mapIndexed { index, line ->
                PREFIX + "stack; stage=" + failure.stage.name +
                    "; record_type=" + (failure.recordType?.name ?: NO_RECORD_TYPE) +
                    "; trace=" + index + ": " + line
            }
            .toList()
        return listOf(summary) + trace
    }
}

/**
 * A mapping is stale only when its record type was actually read by the scan and the refreshed source set no longer
 * reports that type. A type whose read failed was not scanned, so its earlier sources and mappings stay current
 * instead of being invalidated by another type's failure.
 */
internal fun staleActivityMappings(
    mappings: List<ActivitySourceMapping>,
    sources: List<ActivitySource>,
    scannedTypes: Set<ActivityRecordType>,
    sourcesScanned: Boolean,
): List<ActivitySourceMapping> {
    if (!sourcesScanned) return emptyList()
    val sourceByKey = sources.associateBy { source -> source.key }
    return mappings.filter { mapping ->
        mapping.recordType in scannedTypes &&
            sourceByKey[mapping.sourceKey]?.recordTypes?.contains(mapping.recordType) != true
    }
}

/**
 * Builds STEPS observations from aggregate data origins. Only the source package and the record type are taken; no
 * step count, timestamp or other value is read or inferred.
 */
internal fun activityStepSamplesFromDataOrigins(packageNames: Iterable<String>): List<ActivitySourceSample> =
    packageNames.distinct().map { packageName ->
        ActivitySourceSample(packageName = packageName, recordType = ActivityRecordType.STEPS)
    }

/** Fallback state when the whole permission read failed: nothing was read, and the failure is flagged as such. */
internal fun unreadActivityPermissionState(): ActivityPermissionState =
    ActivityPermissionState(grantedReadFailed = true)

/**
 * Reads the selected record types independently. A failure of one type is reported and the next type is still read,
 * so one rejected read can never erase the other type's observations. Cancellation is never swallowed.
 */
internal data class ActivitySampleRead(
    val samples: List<ActivitySourceSample>,
    val succeededTypes: Set<ActivityRecordType>,
)

internal suspend fun readActivitySamplesByType(
    selectedTypes: Set<ActivityRecordType>,
    environment: ActivityScanEnvironment,
    readSteps: suspend () -> List<ActivitySourceSample>,
    readExerciseSessions: suspend () -> List<ActivitySourceSample>,
    onFailure: (ActivityScanFailure) -> Unit = {},
): ActivitySampleRead {
    if (selectedTypes.isEmpty()) return ActivitySampleRead(samples = emptyList(), succeededTypes = emptySet())
    val samples = mutableListOf<ActivitySourceSample>()
    val succeededTypes = linkedSetOf<ActivityRecordType>()
    for (recordType in ActivityRecordType.entries) {
        if (recordType !in selectedTypes) continue
        val method = when (recordType) {
            ActivityRecordType.STEPS -> "client.aggregate(StepsRecord.COUNT_TOTAL)"
            ActivityRecordType.EXERCISE_SESSION -> "client.readRecords(ExerciseSessionRecord)"
        }
        val read = when (recordType) {
            ActivityRecordType.STEPS -> readSteps
            ActivityRecordType.EXERCISE_SESSION -> readExerciseSessions
        }
        try {
            samples += read()
            succeededTypes += recordType
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            onFailure(activityScanFailure(ActivityScanStage.RECORD_READ, method, recordType, error, environment))
        }
    }
    return ActivitySampleRead(samples = samples, succeededTypes = succeededTypes)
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
