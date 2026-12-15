package pl.local.withingsbridge.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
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
 * which owns scale export and its write/readback permissions. Activity never writes to Health Connect.
 */
internal class HealthActivityBridge(private val context: Context) {
    val sdkStatus: Int get() = HealthConnectClient.getSdkStatus(context)

    val permissions: Set<String> get() = HealthActivityPolicy.allPermissions

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun grantedPermissions(): Set<String> = if (sdkStatus == HealthConnectClient.SDK_AVAILABLE) {
        client.permissionController.getGrantedPermissions()
    } else emptySet()

    /**
     * Discovers sources from permitted records. The packaged client has no device-data-source listing API, so this
     * deliberately falls back to data origins and optional record device metadata. Device metadata never becomes a
     * separate physical-device filter: a dataOriginFilter cannot select one device inside an app origin.
     */
    suspend fun discoverSources(): List<ActivitySource> {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect is not available on this device." }
        val granted = grantedPermissions()
        check(granted.containsAll(HealthActivityPolicy.basePermissions)) {
            "Health Connect steps and exercise read permissions are required to discover activity sources."
        }
        val end = Instant.now()
        val days = if (HealthActivityPolicy.PERMISSION_HISTORY in granted) 90 else 30
        val range = TimeRangeFilter.between(end.minusSeconds(days.toLong() * 24L * 60L * 60L), end)
        val samples = mutableListOf<ActivitySourceSample>()

        var stepsToken: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = StepsRecord::class,
                    timeRangeFilter = range,
                    pageSize = PAGE_SIZE,
                    pageToken = stepsToken,
                ),
            )
            response.records.forEach { record ->
                samples += ActivitySourceSample(
                    packageName = record.metadata.dataOrigin.packageName,
                    recordType = ActivityRecordType.STEPS,
                    deviceType = record.metadata.device?.type,
                    manufacturer = record.metadata.device?.manufacturer,
                    model = record.metadata.device?.model,
                )
            }
            stepsToken = response.pageToken
        } while (stepsToken != null)

        var sessionToken: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = ExerciseSessionRecord::class,
                    timeRangeFilter = range,
                    pageSize = PAGE_SIZE,
                    pageToken = sessionToken,
                ),
            )
            response.records.forEach { record ->
                samples += ActivitySourceSample(
                    packageName = record.metadata.dataOrigin.packageName,
                    recordType = ActivityRecordType.EXERCISE_SESSION,
                    deviceType = record.metadata.device?.type,
                    manufacturer = record.metadata.device?.manufacturer,
                    model = record.metadata.device?.model,
                )
            }
            sessionToken = response.pageToken
        } while (sessionToken != null)

        return HealthActivityPolicy.withInstalledLabels(
            HealthActivityPolicy.discoverSources(samples),
            ::installedLabel,
        )
    }

    /**
     * Reads a descriptive window for an explicit source set. Steps use Health Connect's aggregate API so the app
     * never manually sums raw intervals. The caller enforces at most one STEPS source per person; an unassigned view
     * may pass several origins and relies on Health Connect's documented Activity priority de-duplication.
     */
    suspend fun readSummary(
        window: ActivityWindow,
        stepPackages: Set<String>,
        exercisePackages: Set<String>,
    ): ActivityWindowSummary {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect is not available on this device." }
        val granted = grantedPermissions()
        if (stepPackages.isNotEmpty()) {
            check(HealthActivityPolicy.PERMISSION_STEPS in granted) {
                "Health Connect steps read permission is required."
            }
        }
        if (exercisePackages.isNotEmpty()) {
            check(HealthActivityPolicy.PERMISSION_EXERCISE in granted) {
                "Health Connect exercise read permission is required."
            }
        }
        if (window.needsHistoryPermission && (stepPackages.isNotEmpty() || exercisePackages.isNotEmpty())) {
            check(HealthActivityPolicy.PERMISSION_HISTORY in granted) {
                "Health Connect history permission is required for a 90-day activity summary."
            }
        }
        val end = Instant.now()
        val start = end.minusSeconds(window.days.toLong() * 24L * 60L * 60L)
        val range = TimeRangeFilter.between(start, end)
        val stepOrigins = stepPackages.filter(String::isNotBlank).mapTo(mutableSetOf()) { DataOrigin(it) }
        val exerciseOrigins = exercisePackages.filter(String::isNotBlank).mapTo(mutableSetOf()) { DataOrigin(it) }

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

        val sessions = mutableListOf<ExerciseSessionRecord>()
        if (exerciseOrigins.isNotEmpty()) {
            var pageToken: String? = null
            do {
                val response = client.readRecords(
                    ReadRecordsRequest(
                        recordType = ExerciseSessionRecord::class,
                        timeRangeFilter = range,
                        dataOriginFilter = exerciseOrigins,
                        pageSize = PAGE_SIZE,
                        pageToken = pageToken,
                    ),
                )
                sessions += response.records
                pageToken = response.pageToken
            } while (pageToken != null)
        }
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
