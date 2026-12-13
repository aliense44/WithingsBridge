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
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Power
import pl.local.withingsbridge.data.HealthMetric
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementMapper
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.reflect.KClass

internal data class HealthExportResult(
    val insertedRecordCount: Int,
    val missingPermissions: Set<String>,
    val supportedRecordCount: Int,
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
    )

    val readPermissions: Set<String> = setOf(
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(BodyFatRecord::class),
        HealthPermission.getReadPermission(LeanBodyMassRecord::class),
        HealthPermission.getReadPermission(BoneMassRecord::class),
        HealthPermission.getReadPermission(BodyWaterMassRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(BasalMetabolicRateRecord::class),
    )

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun grantedPermissions(): Set<String> = if (sdkStatus == HealthConnectClient.SDK_AVAILABLE) {
        client.permissionController.getGrantedPermissions()
    } else emptySet()

    internal suspend fun export(record: MeasurementEntity, granted: Set<String>): HealthExportResult {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect nie jest dostępny na tym urządzeniu." }
        val prepared = buildRecords(record)
        val selection = HealthExportPolicy.select(prepared, granted)
        val inserted = if (selection.permitted.isEmpty()) 0 else client.insertRecords(selection.permitted).recordIdsList.size
        return HealthExportResult(inserted, selection.missingPermissions, selection.supportedRecordCount)
    }

    /**
     * Inserts the permitted records of several measurements with a single Health Connect call. The call is atomic:
     * it either stores every record or throws, so on success each measurement gets its full permitted count.
     * Callers fall back to [export] per measurement when this throws, to isolate the offending record.
     */
    internal suspend fun exportBatch(records: List<MeasurementEntity>, granted: Set<String>): List<HealthExportResult> {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect nie jest dostępny na tym urządzeniu." }
        val selections = records.map { HealthExportPolicy.select(buildRecords(it), granted) }
        val all = selections.flatMap { it.permitted }
        if (all.isNotEmpty()) {
            val stored = client.insertRecords(all).recordIdsList.size
            check(stored == all.size) { "Health Connect potwierdził $stored z ${all.size} rekordów." }
        }
        return selections.map { HealthExportResult(it.permitted.size, it.missingPermissions, it.supportedRecordCount) }
    }

    /** Reads each type back separately. Requires the matching explicit Health Connect read permission. */
    internal suspend fun readBack(record: MeasurementEntity, granted: Set<String>): HealthReadbackResult {
        check(sdkStatus == HealthConnectClient.SDK_AVAILABLE) { "Health Connect nie jest dostępny na tym urządzeniu." }
        val time = Instant.ofEpochMilli(record.measuredAtMillis)
        val start = time.minus(2, ChronoUnit.SECONDS)
        val end = time.plus(5, ChronoUnit.SECONDS)
        val dataOrigin = setOf(DataOrigin(context.packageName))
        val results = linkedMapOf<String, String>()
        buildRecords(record).forEach { bound ->
            val r = bound.record
            val name = when (r) {
                is WeightRecord -> "WeightRecord"
                is BodyFatRecord -> "BodyFatRecord"
                is LeanBodyMassRecord -> "LeanBodyMassRecord"
                is BoneMassRecord -> "BoneMassRecord"
                is BodyWaterMassRecord -> "BodyWaterMassRecord"
                is HeartRateRecord -> "HeartRateRecord"
                is BasalMetabolicRateRecord -> "BasalMetabolicRateRecord"
                else -> return@forEach
            }
            val readPermission = when (r) {
                is WeightRecord -> HealthPermission.getReadPermission(WeightRecord::class)
                is BodyFatRecord -> HealthPermission.getReadPermission(BodyFatRecord::class)
                is LeanBodyMassRecord -> HealthPermission.getReadPermission(LeanBodyMassRecord::class)
                is BoneMassRecord -> HealthPermission.getReadPermission(BoneMassRecord::class)
                is BodyWaterMassRecord -> HealthPermission.getReadPermission(BodyWaterMassRecord::class)
                is HeartRateRecord -> HealthPermission.getReadPermission(HeartRateRecord::class)
                is BasalMetabolicRateRecord -> HealthPermission.getReadPermission(BasalMetabolicRateRecord::class)
                else -> return@forEach
            }
            if (readPermission !in granted) {
                results[name] = "brak zgody na odczyt"
            } else {
                val clientId = r.metadata.clientRecordId
                results[name] = try {
                    val found = when (r) {
                        is WeightRecord -> readRecords(WeightRecord::class, start, end, dataOrigin).any { it.metadata.clientRecordId == clientId && it.metadata.dataOrigin.packageName == context.packageName }
                        is BodyFatRecord -> readRecords(BodyFatRecord::class, start, end, dataOrigin).any { it.metadata.clientRecordId == clientId && it.metadata.dataOrigin.packageName == context.packageName }
                        is LeanBodyMassRecord -> readRecords(LeanBodyMassRecord::class, start, end, dataOrigin).any { it.metadata.clientRecordId == clientId && it.metadata.dataOrigin.packageName == context.packageName }
                        is BoneMassRecord -> readRecords(BoneMassRecord::class, start, end, dataOrigin).any { it.metadata.clientRecordId == clientId && it.metadata.dataOrigin.packageName == context.packageName }
                        is BodyWaterMassRecord -> readRecords(BodyWaterMassRecord::class, start, end, dataOrigin).any { it.metadata.clientRecordId == clientId && it.metadata.dataOrigin.packageName == context.packageName }
                        is HeartRateRecord -> readRecords(HeartRateRecord::class, start, end, dataOrigin).any { it.metadata.clientRecordId == clientId && it.metadata.dataOrigin.packageName == context.packageName }
                        is BasalMetabolicRateRecord -> readRecords(BasalMetabolicRateRecord::class, start, end, dataOrigin).any { it.metadata.clientRecordId == clientId && it.metadata.dataOrigin.packageName == context.packageName }
                        else -> false
                    }
                    if (found) "odczyt potwierdzony" else "nie znaleziono po zapisie"
                } catch (e: SecurityException) {
                    "brak uprawnienia (${e.javaClass.simpleName})"
                } catch (e: Exception) {
                    "błąd odczytu (${e.javaClass.simpleName})"
                }
            }
        }
        return HealthReadbackResult(results)
    }

    private suspend fun <T : Record> readRecords(
        type: KClass<T>,
        start: Instant,
        end: Instant,
        origin: Set<DataOrigin>,
    ): List<T> = client.readRecords(
        ReadRecordsRequest(
            recordType = type,
            timeRangeFilter = androidx.health.connect.client.time.TimeRangeFilter.between(start, end),
            dataOriginFilter = origin,
            pageSize = 1000,
        ),
    ).records

    internal fun buildRecords(r: MeasurementEntity): List<PermissionBoundRecord<Record>> {
        val metrics = MeasurementMapper.healthConnectMetrics(r)
        val time = Instant.ofEpochMilli(r.measuredAtMillis)
        val offset = ZoneId.systemDefault().rules.getOffset(time)
        val device = Device(type = Device.TYPE_SCALE, manufacturer = "Withings", model = "Body Smart WBS13")
        fun metadata(suffix: String) = Metadata.autoRecorded(
            device = device,
            // Health Connect upserts by this stable per-measurement/type ID on retries and duplicate syncs.
            clientRecordId = "${r.id.take(52)}_$suffix",
            clientRecordVersion = CLIENT_RECORD_VERSION,
        )
        fun <T : Record> item(permission: String, record: T) = PermissionBoundRecord(permission, record as Record)

        return buildList {
            r.weightKg?.takeIf { HealthMetric.WEIGHT in metrics }?.let {
                add(item(HealthPermission.getWritePermission(WeightRecord::class), WeightRecord(time, offset, Mass.kilograms(it), metadata("weight"))))
            }
            r.bodyFatPercent?.takeIf { HealthMetric.BODY_FAT_PERCENT in metrics }?.let {
                add(item(HealthPermission.getWritePermission(BodyFatRecord::class), BodyFatRecord(time, offset, Percentage(it), metadata("fat"))))
            }
            r.leanMassKg?.takeIf { HealthMetric.LEAN_MASS in metrics }?.let {
                add(item(HealthPermission.getWritePermission(LeanBodyMassRecord::class), LeanBodyMassRecord(time, offset, Mass.kilograms(it), metadata("lean"))))
            }
            r.boneMassKg?.takeIf { HealthMetric.BONE_MASS in metrics }?.let {
                add(item(HealthPermission.getWritePermission(BoneMassRecord::class), BoneMassRecord(time, offset, Mass.kilograms(it), metadata("bone"))))
            }
            r.waterMassKg?.takeIf { HealthMetric.WATER_MASS in metrics }?.let {
                add(item(HealthPermission.getWritePermission(BodyWaterMassRecord::class), BodyWaterMassRecord(time, offset, Mass.kilograms(it), metadata("water"))))
            }
            r.heartRateBpm?.takeIf { HealthMetric.HEART_RATE in metrics }?.let { bpm ->
                val sample = HeartRateRecord.Sample(time, bpm.toLong().coerceIn(1, 300))
                add(item(HealthPermission.getWritePermission(HeartRateRecord::class), HeartRateRecord(time, offset, time.plusMillis(1), offset, listOf(sample), metadata("heart"))))
            }
            r.basalMetabolicKcalPerDay?.takeIf { HealthMetric.BASAL_METABOLIC_RATE in metrics }?.let { kcalPerDay ->
                val watts = kcalPerDay * 4184.0 / 86_400.0
                add(item(HealthPermission.getWritePermission(BasalMetabolicRateRecord::class), BasalMetabolicRateRecord(time, offset, Power.watts(watts), metadata("bmr"))))
            }
        }
    }

    private companion object {
        /** Raise when the mapping of a stored value to a Health Connect record changes, so retries overwrite old data. */
        const val CLIENT_RECORD_VERSION = 1L
    }
}
