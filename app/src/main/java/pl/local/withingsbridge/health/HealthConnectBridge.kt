package pl.local.withingsbridge.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Power
import pl.local.withingsbridge.data.HealthMetric
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementMapper
import pl.local.withingsbridge.data.ProfileHeightChange
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.reflect.KClass

internal data class HealthExportResult(
    val insertedRecordCount: Int,
    val missingPermissions: Set<String>,
    val supportedRecordCount: Int,
    /** Record types that were prepared but rejected before the write because their value was not physically valid. */
    val invalidRecordTypes: Set<String> = emptySet(),
)

internal data class HealthReadbackResult(val byType: Map<String, String>)

class HealthConnectBridge(private val context: Context) {
    val sdkStatus: Int get() = HealthConnectClient.getSdkStatus(context)

    val permissions: Set<String> = setOf(
        HealthPermission.getWritePermission(WeightRecord::class),
        HealthPermission.getWritePermission(BodyFatRecord::class),
        HealthPermission.getWritePermission(LeanBodyMassRecord::class),
        HealthPermission.getWritePermission(BoneMassRecord::class),
        HealthPermission.getWritePermission(BodyWaterMassRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(BasalMetabolicRateRecord::class),
        HealthPermission.getWritePermission(HeightRecord::class),
    )

    val readPermissions: Set<String> = setOf(
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(BodyFatRecord::class),
        HealthPermission.getReadPermission(LeanBodyMassRecord::class),
        HealthPermission.getReadPermission(BoneMassRecord::class),
        HealthPermission.getReadPermission(BodyWaterMassRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(BasalMetabolicRateRecord::class),
        HealthPermission.getReadPermission(HeightRecord::class),
    )

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun grantedPermissions(): Set<String> = if (sdkStatus == HealthConnectClient.SDK_AVAILABLE) {
        client.permissionController.getGrantedPermissions()
    } else emptySet()

    internal suspend fun export(
        record: MeasurementEntity,
        granted: Set<String>,
        heightChange: ProfileHeightChange? = null,
    ): HealthExportResult {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect is not available on this device." }
        val prepared = buildRecords(record, heightChange)
        val selection = HealthExportPolicy.select(prepared, granted)
        val inserted = if (selection.permitted.isEmpty()) 0 else client.insertRecords(selection.permitted).recordIdsList.size
        return HealthExportResult(
            inserted,
            selection.missingPermissions,
            selection.supportedRecordCount,
            HealthConnectValues.invalidTypes(record, heightChange?.heightCm),
        )
    }

    /**
     * Inserts the permitted records of several measurements with a single Health Connect call. The call is atomic:
     * it either stores every record or throws, so on success each measurement gets its full permitted count.
     * Callers fall back to [export] per measurement when this throws, to isolate the offending record.
     *
     * [heightChanges] maps a measurement id to the concrete height-history event valid at its timestamp.
     */
    internal suspend fun exportBatch(
        records: List<MeasurementEntity>,
        granted: Set<String>,
        heightChanges: Map<String, ProfileHeightChange?> = emptyMap(),
    ): List<HealthExportResult> {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect is not available on this device." }
        // A height record is per history event, not per measurement. A batch usually contains many measurements that
        // share one event, so the same client record id may appear only once per insert call; later measurements in
        // the batch simply do not count it as their own record.
        val seenHeightIds = mutableSetOf<String>()
        val selections = records.map { record ->
            val prepared = buildRecords(record, heightChanges[record.id]).filterNot { bound ->
                val id = bound.record.metadata.clientRecordId
                id != null && id.startsWith("height_") && !seenHeightIds.add(id)
            }
            HealthExportPolicy.select(prepared, granted)
        }
        val all = selections.flatMap { it.permitted }
        if (all.isNotEmpty()) {
            val stored = client.insertRecords(all).recordIdsList.size
            check(stored == all.size) { "Health Connect confirmed $stored of ${all.size} records." }
        }
        return records.zip(selections).map { (record, selection) ->
            HealthExportResult(
                selection.permitted.size,
                selection.missingPermissions,
                selection.supportedRecordCount,
                HealthConnectValues.invalidTypes(record, heightChanges[record.id]?.heightCm),
            )
        }
    }

    /** Reads each type back separately. Requires the matching explicit Health Connect read permission. */
    internal suspend fun readBack(
        record: MeasurementEntity,
        granted: Set<String>,
        heightChange: ProfileHeightChange? = null,
    ): HealthReadbackResult {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect is not available on this device." }
        val time = Instant.ofEpochMilli(record.measuredAtMillis)
        val dataOrigin = setOf(DataOrigin(context.packageName))
        val results = linkedMapOf<String, String>()
        buildRecords(record, heightChange).forEach { bound ->
            val r = bound.record
            val read = readDescriptor(r) ?: return@forEach
            if (read.permission !in granted) {
                results[read.name] = "no read permission"
            } else {
                val clientId = r.metadata.clientRecordId
                // A height record is dated by its history event, which may be far from the measurement time.
                val recordTime = if (r is HeightRecord) r.time else time
                val start = recordTime.minus(2, ChronoUnit.SECONDS)
                val end = recordTime.plus(5, ChronoUnit.SECONDS)
                results[read.name] = try {
                    val found = readRecords(read.type, start, end, dataOrigin)
                        .any { it.metadata.clientRecordId == clientId && it.metadata.dataOrigin.packageName == context.packageName }
                    if (found) "read confirmed" else "not found after writing"
                } catch (e: SecurityException) {
                    "no permission (${e.javaClass.simpleName})"
                } catch (e: Exception) {
                    "read error (${e.javaClass.simpleName})"
                }
            }
        }
        return HealthReadbackResult(results)
    }

    private data class ReadDescriptor(val name: String, val permission: String, val type: KClass<out Record>)

    private fun readDescriptor(r: Record): ReadDescriptor? = when (r) {
        is WeightRecord -> ReadDescriptor("WeightRecord", HealthPermission.getReadPermission(WeightRecord::class), WeightRecord::class)
        is BodyFatRecord -> ReadDescriptor("BodyFatRecord", HealthPermission.getReadPermission(BodyFatRecord::class), BodyFatRecord::class)
        is LeanBodyMassRecord -> ReadDescriptor("LeanBodyMassRecord", HealthPermission.getReadPermission(LeanBodyMassRecord::class), LeanBodyMassRecord::class)
        is BoneMassRecord -> ReadDescriptor("BoneMassRecord", HealthPermission.getReadPermission(BoneMassRecord::class), BoneMassRecord::class)
        is BodyWaterMassRecord -> ReadDescriptor("BodyWaterMassRecord", HealthPermission.getReadPermission(BodyWaterMassRecord::class), BodyWaterMassRecord::class)
        is HeartRateRecord -> ReadDescriptor("HeartRateRecord", HealthPermission.getReadPermission(HeartRateRecord::class), HeartRateRecord::class)
        is BasalMetabolicRateRecord -> ReadDescriptor("BasalMetabolicRateRecord", HealthPermission.getReadPermission(BasalMetabolicRateRecord::class), BasalMetabolicRateRecord::class)
        is HeightRecord -> ReadDescriptor("HeightRecord", HealthPermission.getReadPermission(HeightRecord::class), HeightRecord::class)
        else -> null
    }

    private suspend fun readRecords(
        type: KClass<out Record>,
        start: Instant,
        end: Instant,
        origin: Set<DataOrigin>,
    ): List<Record> = client.readRecords(
        ReadRecordsRequest(
            recordType = type,
            timeRangeFilter = androidx.health.connect.client.time.TimeRangeFilter.between(start, end),
            dataOriginFilter = origin,
            pageSize = 1000,
        ),
    ).records

    /**
     * Builds one record per available metric. At most one record of each type is produced for a measurement, so the
     * direct value and its derived alternative can never both be written. The client record id is stable, which lets
     * Health Connect upsert the same record on retries instead of creating duplicates.
     *
     * [heightChange] is the concrete history event valid at the measurement time. It is exported as a HeightRecord
     * identified by the event's own stable id and dated by its real effective time, so restoring an earlier height
     * value creates a distinct historical record instead of overwriting the earlier event.
     */
    internal fun buildRecords(r: MeasurementEntity, heightChange: ProfileHeightChange? = null): List<PermissionBoundRecord<Record>> {
        val metrics = MeasurementMapper.healthConnectMetrics(r)
        val time = Instant.ofEpochMilli(r.measuredAtMillis)
        val offset = ZoneId.systemDefault().rules.getOffset(time)
        val device = Device(type = Device.TYPE_SCALE, manufacturer = "Withings", model = "Body Smart WBS13")
        fun metadata(suffix: String, idPrefix: String = r.id.take(52)) = Metadata.autoRecorded(
            device = device,
            // Health Connect upserts by this stable ID on retries and duplicate syncs. Derived values use a
            // distinct suffix so a later direct value cannot silently reuse the derived record.
            clientRecordId = "${idPrefix}_$suffix",
            clientRecordVersion = CLIENT_RECORD_VERSION,
        )
        fun <T : Record> item(permission: String, record: T) = PermissionBoundRecord(permission, record as Record)

        return buildList {
            HealthConnectValues.weightKg(r)?.takeIf { HealthMetric.WEIGHT in metrics }?.let {
                add(item(HealthPermission.getWritePermission(WeightRecord::class), WeightRecord(time, offset, Mass.kilograms(it), metadata("weight"))))
            }
            HealthConnectValues.bodyFatPercent(r)?.takeIf { HealthMetric.BODY_FAT_PERCENT in metrics }?.let { percent ->
                val suffix = if (r.bodyFatPercentDerived) "fat_derived" else "fat"
                add(item(HealthPermission.getWritePermission(BodyFatRecord::class), BodyFatRecord(time, offset, Percentage(percent), metadata(suffix))))
            }
            HealthConnectValues.leanMassKg(r)?.takeIf { HealthMetric.LEAN_MASS in metrics }?.let { kg ->
                val suffix = if (r.leanMassDerived) "lean_derived" else "lean"
                add(item(HealthPermission.getWritePermission(LeanBodyMassRecord::class), LeanBodyMassRecord(time, offset, Mass.kilograms(kg), metadata(suffix))))
            }
            HealthConnectValues.boneMassKg(r)?.takeIf { HealthMetric.BONE_MASS in metrics }?.let {
                add(item(HealthPermission.getWritePermission(BoneMassRecord::class), BoneMassRecord(time, offset, Mass.kilograms(it), metadata("bone"))))
            }
            HealthConnectValues.bodyWaterMassKg(r)?.takeIf { HealthMetric.WATER_MASS in metrics }?.let {
                add(item(HealthPermission.getWritePermission(BodyWaterMassRecord::class), BodyWaterMassRecord(time, offset, Mass.kilograms(it), metadata("water"))))
            }
            HealthConnectValues.heartRateBpm(r)?.takeIf { HealthMetric.HEART_RATE in metrics }?.let { bpm ->
                val sample = HeartRateRecord.Sample(time, bpm)
                add(item(HealthPermission.getWritePermission(HeartRateRecord::class), HeartRateRecord(time, offset, time.plusMillis(1), offset, listOf(sample), metadata("heart"))))
            }
            HealthConnectValues.basalMetabolicRateWatts(r)?.takeIf { HealthMetric.BASAL_METABOLIC_RATE in metrics }?.let { watts ->
                add(item(HealthPermission.getWritePermission(BasalMetabolicRateRecord::class), BasalMetabolicRateRecord(time, offset, Power.watts(watts), metadata("bmr"))))
            }
            val heightMeters = HealthConnectValues.heightMeters(heightChange?.heightCm)
            val profile = r.manualProfile?.trim()?.takeIf(String::isNotEmpty)
            if (heightMeters != null && profile != null && heightChange != null &&
                heightChange.profileName.equals(profile, ignoreCase = true)
            ) {
                // One record per genuine history event, dated by when that height became effective. The event id is
                // independent of the profile name, so a rename does not duplicate the record.
                val eventTime = Instant.ofEpochMilli(heightChange.effectiveFromMillis)
                val eventOffset = ZoneId.systemDefault().rules.getOffset(eventTime)
                val heightMetadata = Metadata.autoRecorded(
                    device = device,
                    clientRecordId = "height_" + heightChange.eventId,
                    clientRecordVersion = CLIENT_RECORD_VERSION,
                )
                add(item(HealthPermission.getWritePermission(HeightRecord::class), HeightRecord(eventTime, eventOffset, Length.meters(heightMeters), heightMetadata)))
            }
        }
    }

    private companion object {
        /** Raise when the mapping of a stored value to a Health Connect record changes, so retries overwrite old data. */
        const val CLIENT_RECORD_VERSION = 2L
    }
}
