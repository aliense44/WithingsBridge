package pl.local.withingsbridge.health

import android.content.Context
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException

/**
 * Optional read-only Health Connect activity context. This is deliberately separate from [HealthConnectBridge],
 * which owns scale export and its write/readback permissions. Activity never writes to Health Connect and never
 * requests background-read permission.
 */
internal class HealthActivityBridge(private val context: Context) {
    val sdkStatus: Int get() = HealthConnectClient.getSdkStatus(context)

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun grantedPermissions(): Set<String> = if (sdkStatus == HealthConnectClient.SDK_AVAILABLE) {
        client.permissionController.getGrantedPermissions()
    } else emptySet()

    /**
     * Reads the permission state and reports a failed permission read instead of replacing it with an empty set
     * silently. The environment is limited to the API level here because this path never queries the platform
     * device-source metadata, so no U Extension lookup is repeated. A failed read is flagged on the returned state as
     * well, so the screen does not claim that the user has to grant permissions when the read itself failed; the
     * granted set and the permission mechanism are left unchanged.
     */
    suspend fun permissionState(onFailure: (ActivityScanFailure) -> Unit = {}): ActivityPermissionState {
        if (sdkStatus != HealthConnectClient.SDK_AVAILABLE) return ActivityPermissionState()
        val environment = ActivityScanEnvironment(apiLevel = Build.VERSION.SDK_INT, extensionLevel = null)
        var grantedReadFailed = false
        val granted = try {
            grantedPermissions()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            onFailure(
                activityScanFailure(
                    stage = ActivityScanStage.PERMISSIONS,
                    method = "permissionController.getGrantedPermissions",
                    recordType = null,
                    error = error,
                    environment = environment,
                ),
            )
            grantedReadFailed = true
            emptySet()
        }
        return ActivityPermissionState(
            granted = granted,
            historyFeatureAvailable = historyFeatureAvailable(environment, onFailure),
            grantedReadFailed = grantedReadFailed,
        )
    }

    /**
     * Checks the current Health Connect feature API before any history permission is offered or requested. A failed
     * feature read is reported as a PERMISSIONS-stage failure and still returns the safe false fallback, instead of
     * hiding the reason behind a silent default.
     */
    fun historyFeatureAvailable(
        environment: ActivityScanEnvironment? = null,
        onFailure: (ActivityScanFailure) -> Unit = {},
    ): Boolean = sdkStatus == HealthConnectClient.SDK_AVAILABLE && historyFeatureAvailableOrFalse(
        readStatus = {
            client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) ==
                HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
        },
        environment = environment
            ?: ActivityScanEnvironment(apiLevel = Build.VERSION.SDK_INT, extensionLevel = null),
        onFailure = onFailure,
    )

    /**
     * Discovers sources only from the record types that were granted and requested for this scan. The optional
     * platform device-source metadata is descriptive and is accepted only for an exact package observed in readable
     * records; it never creates a source or infers ownership. Any platform failure leaves the app-origin path intact.
     */
    suspend fun discoverSources(scannedTypes: Set<ActivityRecordType>): ActivitySourceScan {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect is not available on this device." }
        val apiLevel = Build.VERSION.SDK_INT
        val environmentFailures = mutableListOf<Pair<String, Throwable>>()
        val extensionLevel = PlatformDeviceSourceApi.uExtensionLevel { method, error ->
            environmentFailures += method to error
        }
        val environment = ActivityScanEnvironment(apiLevel = apiLevel, extensionLevel = extensionLevel)
        val failures = environmentFailures.mapTo(mutableListOf<ActivityScanFailure>()) { (method, error) ->
            activityScanFailure(ActivityScanStage.SOURCE_METADATA, method, null, error, environment)
        }
        val granted = try {
            grantedPermissions()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            failures += activityScanFailure(
                stage = ActivityScanStage.PERMISSIONS,
                method = "permissionController.getGrantedPermissions",
                recordType = null,
                error = error,
                environment = environment,
            )
            return ActivitySourceScan(
                sources = emptyList(),
                failures = failures,
                successfullyScannedTypes = emptySet(),
            )
        }
        val readable = HealthActivityPolicy.readableRecordTypes(granted)
        val selected = scannedTypes.intersect(readable)
        if (selected.isEmpty()) {
            return ActivitySourceScan(
                sources = emptyList(),
                failures = failures,
                successfullyScannedTypes = emptySet(),
            )
        }

        val end = Instant.now()
        val days = if (HealthActivityPolicy.PERMISSION_HISTORY in granted) 90 else 30
        val range = TimeRangeFilter.between(end.minusSeconds(days.toLong() * 24L * 60L * 60L), end)

        val read = readActivitySamplesByType(
            selectedTypes = selected,
            environment = environment,
            readSteps = { readStepSamples(range) },
            readExerciseSessions = { readExerciseSamples(range) },
            onFailure = { failure -> failures += failure },
        )

        val platform = try {
            PlatformDeviceSourceApi.read(
                context = context,
                apiLevel = apiLevel,
                extensionLevel = extensionLevel,
                onFailure = { method, error ->
                    failures += activityScanFailure(
                        stage = ActivityScanStage.SOURCE_METADATA,
                        method = method,
                        recordType = null,
                        error = error,
                        environment = environment,
                    )
                },
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            failures += activityScanFailure(
                stage = ActivityScanStage.SOURCE_METADATA,
                method = "PlatformDeviceSourceApi.read",
                recordType = null,
                error = error,
                environment = environment,
            )
            null
        }
        val platformMetadata = platform?.metadataByPackage().orEmpty()
        val sources = HealthActivityPolicy.withInstalledLabels(
            HealthActivityPolicy.discoverSources(
                samples = read.samples,
                platformDeviceSources = platformMetadata,
                currentDevicePackage = platform?.currentDevicePackage,
            ),
            ::installedLabel,
        )
        return ActivitySourceScan(
            sources = sources,
            failures = failures,
            successfullyScannedTypes = read.succeededTypes,
        )
    }

    /**
     * Discovers STEPS sources from aggregation and its data origins instead of materialising StepsRecord objects.
     * The reported IllegalArgumentException was raised while converting a platform step record into StepsRecord, and
     * discovery needs only the source packages, not step values or timestamps. A failed aggregation is reported by
     * the caller and leaves STEPS unscanned, so its previous sources and mappings stay untouched.
     */
    private suspend fun readStepSamples(range: TimeRangeFilter): List<ActivitySourceSample> {
        val response = client.aggregate(
            AggregateRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = range,
            ),
        )
        return activityStepSamplesFromDataOrigins(response.dataOrigins.map { origin -> origin.packageName })
    }

    /** Reads only the EXERCISE_SESSION window. Its failure is reported by the caller and never blocks the steps read. */
    private suspend fun readExerciseSamples(range: TimeRangeFilter): List<ActivitySourceSample> =
        readAllActivityPages { pageToken ->
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = ExerciseSessionRecord::class,
                    timeRangeFilter = range,
                    pageSize = PAGE_SIZE,
                    pageToken = pageToken,
                ),
            )
            ActivityRecordPage(response.records, response.pageToken)
        }.map { record ->
            ActivitySourceSample(
                packageName = record.metadata.dataOrigin.packageName,
                recordType = ActivityRecordType.EXERCISE_SESSION,
                deviceType = record.metadata.device?.type,
                manufacturer = record.metadata.device?.manufacturer,
                model = record.metadata.device?.model,
            )
        }

    /**
     * Reads a descriptive window for an explicit source set. A missing permission removes only that type from this
     * read; it does not block the other granted type. The caller supplies only explicitly mapped, filterable sources.
     */
    suspend fun readSummary(
        window: ActivityWindow,
        stepPackages: Set<String>,
        exercisePackages: Set<String>,
    ): ActivityWindowSummary {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect is not available on this device." }
        val granted = grantedPermissions()
        val permittedSteps = if (HealthActivityPolicy.PERMISSION_STEPS in granted) stepPackages else emptySet()
        val permittedExercise = if (HealthActivityPolicy.PERMISSION_EXERCISE in granted) exercisePackages else emptySet()
        val includedTypes = buildSet {
            if (permittedSteps.isNotEmpty()) add(ActivityRecordType.STEPS)
            if (permittedExercise.isNotEmpty()) add(ActivityRecordType.EXERCISE_SESSION)
        }
        if (window.needsHistoryPermission && includedTypes.isNotEmpty() &&
            HealthActivityPolicy.PERMISSION_HISTORY !in granted
        ) {
            error("Health Connect history permission is required for a 90-day activity summary.")
        }

        val end = Instant.now()
        val start = end.minusSeconds(window.days.toLong() * 24L * 60L * 60L)
        val range = TimeRangeFilter.between(start, end)
        val stepOrigins = permittedSteps.filter(String::isNotBlank).mapTo(mutableSetOf()) { DataOrigin(it) }
        val exerciseOrigins = permittedExercise.filter(String::isNotBlank).mapTo(mutableSetOf()) { DataOrigin(it) }

        var totalSteps = 0L
        var activeDays = 0
        val origins = mutableSetOf<String>()
        if (stepOrigins.isNotEmpty()) {
            val steps = client.aggregate(
                AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = range,
                    dataOriginFilter = stepOrigins,
                ),
            )
            totalSteps = steps[StepsRecord.COUNT_TOTAL] ?: 0L
            origins += steps.dataOrigins.map { it.packageName }

            val daily = client.aggregateGroupByPeriod(
                AggregateGroupByPeriodRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = range,
                    timeRangeSlicer = Period.ofDays(1),
                    dataOriginFilter = stepOrigins,
                ),
            )
            activeDays = daily.count { group -> (group.result[StepsRecord.COUNT_TOTAL] ?: 0L) > 0L }
        }

        val sessions = if (exerciseOrigins.isNotEmpty()) {
            readAllActivityPages { pageToken ->
                val response = client.readRecords(
                    ReadRecordsRequest(
                        recordType = ExerciseSessionRecord::class,
                        timeRangeFilter = range,
                        dataOriginFilter = exerciseOrigins,
                        pageSize = PAGE_SIZE,
                        pageToken = pageToken,
                    ),
                )
                ActivityRecordPage(response.records, response.pageToken)
            }
        } else emptyList()
        val keys = sessions.map { session ->
            ActivitySessionKey(
                startMillis = session.startTime.toEpochMilli(),
                endMillis = session.endTime.toEpochMilli(),
                exerciseType = session.exerciseType,
            )
        }
        val distinct = HealthActivityPolicy.distinctSessions(keys)
        val workoutMinutes = distinct.sumOf { key ->
            ((key.endMillis - key.startMillis).coerceAtLeast(0L) / 60_000L)
        }
        origins += sessions.map { it.metadata.dataOrigin.packageName }

        return HealthActivityPolicy.summarize(
            window = window,
            totalSteps = totalSteps,
            activeDays = activeDays,
            sessions = distinct,
            workoutMinutes = workoutMinutes,
            dataOriginPackages = origins,
            includedRecordTypes = includedTypes,
        )
    }

    /**
     * Reads one explicitly selected source for the local calendar day. A missing aggregate value or an empty data
     * origin set is returned as null, so "no record" is never converted into confirmed zero steps.
     */
    suspend fun readStepTotal(
        packageName: String,
        startMillis: Long,
        endMillis: Long,
    ): Long? {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect is not available on this device." }
        if (packageName.isBlank() || endMillis <= startMillis) return null
        val response = client.aggregate(
            AggregateRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(
                    Instant.ofEpochMilli(startMillis),
                    Instant.ofEpochMilli(endMillis),
                ),
                dataOriginFilter = setOf(DataOrigin(packageName)),
            ),
        )
        if (response.dataOrigins.isEmpty()) return null
        return response[StepsRecord.COUNT_TOTAL]?.coerceAtLeast(0L)
    }

    /**
     * Reads daily totals for one explicit source over local calendar dates. The first instant is local midnight and
     * the last is the captured refresh instant, so today's bucket is partial; [Period.ofDays] keeps DST days intact.
     * Days absent from the response stay null after [ActivityStepsPolicy.fillDays].
     */
    suspend fun readStepDays(
        packageName: String,
        startDate: LocalDate,
        endMillis: Long,
        zone: ZoneId,
    ): List<ActivityStepDay> {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect is not available on this device." }
        if (packageName.isBlank()) return emptyList()
        val startDateTime = LocalDateTime.of(startDate, java.time.LocalTime.MIDNIGHT)
        val endDateTime = java.time.Instant.ofEpochMilli(endMillis).atZone(zone).toLocalDateTime()
        if (!endDateTime.isAfter(startDateTime)) return emptyList()
        val response = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = TimeRangeFilter.between(startDateTime, endDateTime),
                timeRangeSlicer = Period.ofDays(1),
                dataOriginFilter = setOf(DataOrigin(packageName)),
            ),
        )
        return response.map { group ->
            ActivityStepDay(
                date = group.startTime.toLocalDate(),
                steps = group.result[StepsRecord.COUNT_TOTAL]?.coerceAtLeast(0L),
            )
        }
    }

    private fun installedLabel(packageName: String): String? {
        if (packageName.isBlank()) return null
        return runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString().trim().takeIf(String::isNotEmpty)
        }.getOrNull()
    }

    private companion object {
        const val PAGE_SIZE = 1_000
    }
}

/**
 * Runs the feature-status read and converts a real failure into a PERMISSIONS-stage failure. The caller still gets
 * the safe false fallback, and cancellation is rethrown rather than recorded as a platform failure.
 */
internal fun historyFeatureAvailableOrFalse(
    readStatus: () -> Boolean,
    environment: ActivityScanEnvironment,
    onFailure: (ActivityScanFailure) -> Unit,
): Boolean = try {
    readStatus()
} catch (cancellation: CancellationException) {
    throw cancellation
} catch (error: Exception) {
    onFailure(
        activityScanFailure(
            stage = ActivityScanStage.PERMISSIONS,
            method = "HealthConnectFeatures.getFeatureStatus",
            recordType = null,
            error = error,
            environment = environment,
        ),
    )
    false
}
