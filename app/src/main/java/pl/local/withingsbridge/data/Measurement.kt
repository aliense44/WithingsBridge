package pl.local.withingsbridge.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue
import java.security.MessageDigest

@Entity(
    tableName = "measurements",
    indices = [Index(value = ["measurementUid", "measuredAtMillis"]), Index(value = ["exportStatus"])],
)
data class MeasurementEntity(
    @PrimaryKey val id: String,
    val measurementUid: Long?,
    val measuredAtMillis: Long,
    val timestampEstimated: Boolean,
    @ColumnInfo(name = "declaredUserCount") val validUserIdCount: Int?,
    val scaleUserIds: String,
    val sourceUserId: Long?,
    val profileAssignmentSource: String?,
    val attribution: Int?,
    /** WPP attribution=1 is ambiguous/guest-like; keep local and never auto-assign/export it. */
    val guest: Boolean,
    val manualProfile: String?,
    val exportApproved: Boolean,
    val weightKg: Double?,
    val fatMassKg: Double?,
    val bodyFatPercent: Double?,
    val bodyFatPercentDerived: Boolean,
    val leanMassKg: Double?,
    val leanMassDerived: Boolean,
    val muscleMassKg: Double?,
    val boneMassKg: Double?,
    val waterMassKg: Double?,
    val visceralFatIndex: Double?,
    val vascularAgeYears: Double?,
    val basalMetabolicKcalPerDay: Double?,
    val metabolicAgeYears: Double?,
    val heartRateBpm: Double?,
    val algorithm: Int?,
    val rawValues: String,
    val exportStatus: String,
    val exportError: String?,
)

@Entity(tableName = "wpp_profile_mappings")
data class WppProfileMapping(
    @PrimaryKey val sourceUserId: Long,
    val localProfile: String,
    val createdAtMillis: Long,
)

/** Local, installation-specific profile settings. Archived profiles stay available to historical rows. */
@Entity(tableName = "local_profiles")
data class LocalProfile(
    @PrimaryKey val name: String,
    @ColumnInfo(defaultValue = "0") val exportConsent: Boolean = false,
    @ColumnInfo(defaultValue = "0") val autoExportEnabled: Boolean = false,
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,
    @ColumnInfo(defaultValue = "NULL") val heightCm: Int? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

data class MetricValues(
    val weight: Double? = null,
    val fatMass: Double? = null,
    val fatPercent: Double? = null,
    val fatPercentDerived: Boolean = false,
    val leanMass: Double? = null,
    val leanDerived: Boolean = false,
    val muscleMass: Double? = null,
    val boneMass: Double? = null,
    val waterMass: Double? = null,
    val visceralFat: Double? = null,
    val vascularAge: Double? = null,
    val bmrKcalPerDay: Double? = null,
    val metabolicAge: Double? = null,
    val heartRate: Double? = null,
)

enum class HealthMetric { WEIGHT, BODY_FAT_PERCENT, LEAN_MASS, BONE_MASS, WATER_MASS, HEART_RATE, BASAL_METABOLIC_RATE }

internal object MeasurementMapper {
    // Unknown IDs remain in rawValues for later decoding instead of being discarded.
    private val knownTypes = setOf(1, 5, 6, 8, 11, 76, 77, 88, 91, 155, 158, 159, 167, 170, 196, 226, 227, 229)

    fun metrics(values: List<WppValue>): MetricValues {
        val byType = values.associate { it.type to it.value }
        val weight = byType[1]
        val fatMass = byType[8]
        val directFatPercent = byType[6]
        val directLean = byType[5]
        return MetricValues(
            weight = weight,
            fatMass = fatMass,
            fatPercent = directFatPercent ?: if (weight != null && fatMass != null && weight > 0) fatMass / weight * 100.0 else null,
            fatPercentDerived = directFatPercent == null && weight != null && fatMass != null && weight > 0,
            leanMass = directLean ?: if (weight != null && fatMass != null) weight - fatMass else null,
            leanDerived = directLean == null && weight != null && fatMass != null,
            muscleMass = byType[76],
            waterMass = byType[77],
            boneMass = byType[88],
            visceralFat = byType[170],
            vascularAge = byType[155],
            bmrKcalPerDay = byType[226],
            metabolicAge = byType[227],
            heartRate = byType[11],
        )
    }

    /**
     * Metrics that may be written to Health Connect. Body-fat percentage and lean mass calculated by the app
     * (flagged as derived, not reported by the scale) are excluded unless [includeDerived] is true; they stay in the
     * local database and the app UI.
     */
    fun healthConnectMetrics(record: MeasurementEntity, includeDerived: Boolean = false): Set<HealthMetric> = buildSet {
        if (record.weightKg != null) add(HealthMetric.WEIGHT)
        if (record.bodyFatPercent != null && (includeDerived || !record.bodyFatPercentDerived)) add(HealthMetric.BODY_FAT_PERCENT)
        if (record.leanMassKg != null && (includeDerived || !record.leanMassDerived)) add(HealthMetric.LEAN_MASS)
        if (record.boneMassKg != null) add(HealthMetric.BONE_MASS)
        if (record.waterMassKg != null) add(HealthMetric.WATER_MASS)
        if (record.heartRateBpm != null) add(HealthMetric.HEART_RATE)
        if (record.basalMetabolicKcalPerDay != null) add(HealthMetric.BASAL_METABOLIC_RATE)
    }

    fun hasKnownHealthConnectValue(record: MeasurementEntity): Boolean =
        !record.timestampEstimated && healthConnectMetrics(record).isNotEmpty()

    fun unknownTypes(values: List<WppValue>): List<Int> =
        values.map { it.type }.distinct().filterNot(knownTypes::contains)

    fun toEntity(measurement: WppMeasurement, receivedAtMillis: Long = System.currentTimeMillis()): MeasurementEntity {
        val estimated = measurement.timestampSeconds == null || measurement.timestampSeconds == 0L
        val timestamp = if (estimated) receivedAtMillis else measurement.timestampSeconds!! * 1000L
        val sorted = measurement.values.sortedWith(compareBy({ it.type }, { it.rawValue }, { it.exponent }))
        val semanticKey = buildString {
            append(if (estimated) "time-unknown:${measurement.uid ?: "none"}" else timestamp)
                .append('|').append(measurement.attribution ?: -1)
            sorted.forEach { append('|').append(it.type).append(':').append(it.rawValue).append(':').append(it.exponent) }
        }
        val m = metrics(measurement.values)
        val raw = sorted.joinToString(";") { "${it.type}:${it.rawValue}:${it.exponent}" }
        val supported = listOf(m.weight, m.fatPercent, m.leanMass, m.boneMass, m.waterMass, m.bmrKcalPerDay, m.heartRate).any { it != null }
        return MeasurementEntity(
            id = sha256(semanticKey),
            measurementUid = measurement.uid,
            measuredAtMillis = timestamp,
            timestampEstimated = estimated,
            validUserIdCount = measurement.validUserIdCount,
            scaleUserIds = measurement.userIds.joinToString(","),
            sourceUserId = measurement.sourceUserId,
            profileAssignmentSource = null,
            attribution = measurement.attribution,
            guest = measurement.isGuest,
            manualProfile = null,
            exportApproved = false,
            weightKg = m.weight,
            fatMassKg = m.fatMass,
            bodyFatPercent = m.fatPercent,
            bodyFatPercentDerived = m.fatPercentDerived,
            leanMassKg = m.leanMass,
            leanMassDerived = m.leanDerived,
            muscleMassKg = m.muscleMass,
            boneMassKg = m.boneMass,
            waterMassKg = m.waterMass,
            visceralFatIndex = m.visceralFat,
            vascularAgeYears = m.vascularAge,
            basalMetabolicKcalPerDay = m.bmrKcalPerDay,
            metabolicAgeYears = m.metabolicAge,
            heartRateBpm = m.heartRate,
            algorithm = measurement.algorithm,
            rawValues = raw,
            exportStatus = when {
                !supported || estimated -> "NIEOBSŁUGIWANY"
                else -> "NIEPRZYPISANY"
            },
            exportError = null,
        )
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

/** Assignment by an explicit, per-scale ID map; measurements and weight values are never used as a heuristic. */
internal object WppProfileAssignment {
    fun applyToNewRecord(record: MeasurementEntity, mappedProfile: String?, profileExportConsent: Boolean = false): MeasurementEntity {
        val profile = mappedProfile?.trim()?.takeIf(String::isNotEmpty) ?: return record
        if (record.guest || record.sourceUserId == null) return record
        return record.copy(
            manualProfile = profile,
            profileAssignmentSource = "WPP_MAP",
            exportApproved = profileExportConsent,
            exportStatus = when {
                record.exportStatus == "NIEOBSŁUGIWANY" -> "NIEOBSŁUGIWANY"
                profileExportConsent -> "OCZEKUJE"
                else -> "BRAK_ZGODY"
            },
        )
    }

    fun refreshProtocolMetadata(existing: MeasurementEntity, candidate: MeasurementEntity): MeasurementEntity = existing.copy(
        measurementUid = candidate.measurementUid,
        validUserIdCount = candidate.validUserIdCount,
        scaleUserIds = candidate.scaleUserIds,
        sourceUserId = candidate.sourceUserId,
        attribution = candidate.attribution,
        guest = candidate.guest,
        algorithm = candidate.algorithm,
    )

    fun unmatchedReason(record: MeasurementEntity, mappedProfile: String?): String = when {
        record.guest -> "ambiguous_attribution"
        record.sourceUserId == null && (record.validUserIdCount ?: 0) > 1 -> "ambiguous_user_ids"
        record.sourceUserId == null -> "no_unique_user_id"
        mappedProfile.isNullOrBlank() -> "unmapped_user_id"
        else -> "matched"
    }
}
