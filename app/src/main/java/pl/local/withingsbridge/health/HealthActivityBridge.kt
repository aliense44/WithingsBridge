package pl.local.withingsbridge.health

import android.content.Context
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
import java.time.Period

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

    suspend fun permissionState(): ActivityPermissionState {
        if (sdkStatus != HealthConnectClient.SDK_AVAILABLE) return ActivityPermissionState()
        val granted = runCatching { grantedPermissions() }.getOrDefault(emptySet())
        return ActivityPermissionState(
            granted = granted,
            historyFeatureAvailable = historyFeatureAvailable(),
        )
    }

    /** Checks the current Health Connect feature API before any history permission is offered or requested. */
    fun historyFeatureAvailable(): Boolean = sdkStatus == HealthConnectClient.SDK_AVAILABLE && runCatching {
        client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    }.getOrDefault(false)

    /**
     * Discovers sources only from the record types that were granted and requested for this scan. The optional
     * platform device-source metadata is descriptive and is accepted only for an exact package observed in readable
     * records; it never creates a source or infers ownership. Any platform failure leaves the app-origin path intact.
     */
    suspend fun discoverSources(scannedTypes: Set<ActivityRecordType>): List<ActivitySource> {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect is not available on this device." }
        val granted = grantedPermissions()
        val readable = HealthActivityPolicy.readableRecordTypes(granted)
        val selected = scannedTypes.intersect(readable)
        if (selected.isEmpty()) return emptyList()

        val end = Instant.now()
        val days = if (HealthActivityPolicy.PERMISSION_HISTORY in granted) 90 else 30
        val range = TimeRangeFilter.between(end.minusSeconds(days.toLong() * 24L * 60L * 60L), end)
        val samples = mutableListOf<ActivitySourceSample>()

        if (ActivityRecordType.STEPS in selected) {
            readAllActivityPages { pageToken ->
                val response = client.readRecords(
                    ReadRecordsRequest(
                        recordType = StepsRecord::class,
                        timeRangeFilter = range,
                        pageSize = PAGE_SIZE,
                        pageToken = pageToken,
                    ),
                )
                ActivityRecordPage(response.records, response.pageToken)
            }.forEach { record ->
                samples += ActivitySourceSample(
                    packageName = record.metadata.dataOrigin.packageName,
                    recordType = ActivityRecordType.STEPS,
                    deviceType = record.metadata.device?.type,
                    manufacturer = record.metadata.device?.manufacturer,
                    model = record.metadata.device?.model,
                )
            }
        }

        if (ActivityRecordType.EXERCISE_SESSION in selected) {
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
            }.forEach { record ->
                samples += ActivitySourceSample(
                    packageName = record.metadata.dataOrigin.packageName,
                    recordType = ActivityRecordType.EXERCISE_SESSION,
                    deviceType = record.metadata.device?.type,
                    manufacturer = record.metadata.device?.manufacturer,
                    model = record.metadata.device?.model,
                )
            }
        }

        val platform = runCatching { PlatformDeviceSourceApi.read(context) }.getOrNull()
        val platformMetadata = platform?.metadataByPackage().orEmpty()
        return HealthActivityPolicy.withInstalledLabels(
            HealthActivityPolicy.discoverSources(
                samples = samples,
                platformDeviceSources = platformMetadata,
                currentDevicePackage = platform?.currentDevicePackage,
            ),
            ::installedLabel,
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
