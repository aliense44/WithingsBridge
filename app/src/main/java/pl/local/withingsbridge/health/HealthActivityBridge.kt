package pl.local.withingsbridge.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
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
     * Reads a descriptive window. Steps use Health Connect's aggregate API so overlapping writers are de-duplicated;
     * the app never sums raw step intervals itself. Exercise sessions are read only for count/type/duration.
     */
    suspend fun readSummary(window: ActivityWindow): ActivityWindowSummary {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect is not available on this device." }
        if (window.needsHistoryPermission) {
            check(HealthActivityPolicy.PERMISSION_HISTORY in grantedPermissions()) {
                "Health Connect history permission is required for a 90-day activity summary."
            }
        }
        val end = Instant.now()
        val start = end.minusSeconds(window.days.toLong() * 24L * 60L * 60L)
        val range = TimeRangeFilter.between(start, end)

        val steps = client.aggregate(
            AggregateRequest(metrics = setOf(StepsRecord.COUNT_TOTAL), timeRangeFilter = range),
        )
        val totalSteps = steps[StepsRecord.COUNT_TOTAL] ?: 0L

        // DAILY groups let the app report days with any steps without adding overlapping raw intervals.
        val daily = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                metrics = setOf(StepsRecord.COUNT_TOTAL),
                timeRangeFilter = range,
                timeRangeSlicer = Period.ofDays(1),
            ),
        )
        val activeDays = daily.count { group -> (group.result[StepsRecord.COUNT_TOTAL] ?: 0L) > 0L }

        val sessions = client.readRecords(
            ReadRecordsRequest(
                recordType = ExerciseSessionRecord::class,
                timeRangeFilter = range,
                pageSize = 1000,
            ),
        ).records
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
        val origins = steps.dataOrigins.mapTo(mutableSetOf()) { it.packageName } +
            sessions.mapTo(mutableSetOf()) { it.metadata.dataOrigin.packageName }

        return HealthActivityPolicy.summarize(
            window = window,
            totalSteps = totalSteps,
            activeDays = activeDays,
            sessions = distinct,
            workoutMinutes = workoutMinutes,
            dataOriginPackages = origins,
        )
    }

}
