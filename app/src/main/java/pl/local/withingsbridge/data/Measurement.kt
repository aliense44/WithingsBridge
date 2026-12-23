package pl.local.withingsbridge.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo
import pl.local.withingsbridge.ble.WppDiagnosticFormatter
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue
import java.security.MessageDigest
import java.util.UUID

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
    /** Mapping generation that produced the Health Connect records; older rows need an explicit backfill. */
    @ColumnInfo(defaultValue = "1") val exportMappingVersion: Int = 1,
    /** Read-only raw WPP extensions and per-value algorithm metadata, retained for audit. */
    @ColumnInfo(defaultValue = "''") val wppDiagnostics: String = "",
)

@Entity(tableName = "wpp_profile_mappings")
data class WppProfileMapping(
    @PrimaryKey val sourceUserId: Long,
    val localProfile: String,
    val createdAtMillis: Long,
)

/**
 * A measurement id the user explicitly deleted from local history. The id is the deterministic semantic hash, so
 * the row must stay recorded here: otherwise the scale could re-send the same reading and recreate it on sync.
 */
@Entity(tableName = "deleted_measurements")
data class DeletedMeasurement(
    @PrimaryKey val id: String,
    val deletedAtMillis: Long,
)

/** Local, installation-specific profile settings. Archived profiles stay available to historical rows. */
@Entity(tableName = "local_profiles")
data class LocalProfile(
    @PrimaryKey val name: String,
    @ColumnInfo(defaultValue = "0") val exportConsent: Boolean = false,
    @ColumnInfo(defaultValue = "0") val autoExportEnabled: Boolean = false,
    @ColumnInfo(defaultValue = "0") val archived: Boolean = false,
    @ColumnInfo(defaultValue = "NULL") val heightCm: Int? = null,
    /** ISO local date (yyyy-MM-dd), optional and kept on this device only. */
    @ColumnInfo(defaultValue = "NULL") val dateOfBirth: String? = null,
    /** [BiologicalSex.storageValue], optional and kept on this device only. */
    @ColumnInfo(defaultValue = "NULL") val biologicalSex: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

/**
 * One height value that became effective for a profile at [effectiveFromMillis]. Kept so a historical measurement can
 * be interpreted with the height that was valid when it was taken, instead of the current profile height. The
 * current value stays on [LocalProfile.heightCm] for the UI and for profiles whose history has a single point.
 */
@Entity(tableName = "profile_height_history", primaryKeys = ["profileName", "effectiveFromMillis"])
data class ProfileHeightChange(
    val profileName: String,
    val effectiveFromMillis: Long,
    /** Null records that the height was cleared, so later measurements are not given an outdated height. */
    val heightCm: Int?,
    /**
     * Stable identity of this history event, independent of the profile name. It becomes the Health Connect client
     * record id, so renaming a profile cannot create a second record for the same event and restoring an old height
     * value cannot overwrite the earlier event.
     */
    @ColumnInfo(defaultValue = "''") val eventId: String = UUID.randomUUID().toString(),
)

/** Resolves the profile height that applied at a point in time from the recorded height changes. */
internal object ProfileHeightTimeline {
    /**
     * Returns the last height change at or before [atMillis]. If every change is newer than the measurement (for
     * example a profile whose height was entered after the first weigh-in), the earliest known height is used as a
     * best effort; with no history at all the current [fallbackCm] is returned, which preserves the previous
     * single-height behaviour.
     */
    fun heightAt(history: List<ProfileHeightChange>, fallbackCm: Int?, atMillis: Long): Int? {
        if (history.isEmpty()) return fallbackCm
        val sorted = history.sortedBy { it.effectiveFromMillis }
        val applicable = sorted.lastOrNull { it.effectiveFromMillis <= atMillis } ?: sorted.first()
        return applicable.heightCm
    }

    /**
     * Returns the concrete history event that applied at [atMillis], or the earliest known event when the measurement
     * predates the whole history. Unlike [heightAt] there is no fallback to a current value without a timestamp: such
     * a value has no defensible effective date and must not be turned into a historical Health Connect record.
     */
    fun eventAt(history: List<ProfileHeightChange>, atMillis: Long): ProfileHeightChange? {
        if (history.isEmpty()) return null
        val sorted = history.sortedBy { it.effectiveFromMillis }
        return sorted.lastOrNull { it.effectiveFromMillis <= atMillis } ?: sorted.first()
    }

    /** Builds a per-timestamp lookup for one profile, for UI and analysis code that has the history list at hand. */
    fun resolver(history: List<ProfileHeightChange>, profileName: String?, fallbackCm: Int?): (Long) -> Int? {
        if (profileName == null) return { null }
        val relevant = history.filter { it.profileName.equals(profileName, true) }
        return { atMillis -> heightAt(relevant, fallbackCm, atMillis) }
    }
}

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
        // Fat mass cannot exceed body weight. Reject impossible pairs instead of deriving a value above 100 %.
        val derivedFatPercent = if (weight != null && weight > 0.0 && fatMass != null && fatMass >= 0.0 && fatMass <= weight) {
            fatMass / weight * 100.0
        } else null
        val derivedLean = if (weight != null && weight > 0.0 && fatMass != null && fatMass >= 0.0 && fatMass <= weight) {
            weight - fatMass
        } else null
        return MetricValues(
            weight = weight,
            fatMass = fatMass,
            fatPercent = directFatPercent ?: derivedFatPercent,
            fatPercentDerived = directFatPercent == null && derivedFatPercent != null,
            leanMass = directLean ?: derivedLean,
            leanDerived = directLean == null && derivedLean != null,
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
     * Metrics that may be written to Health Connect. A value the scale reported directly always wins; when the scale
     * omitted body-fat percentage or lean mass, the app-derived value is also exportable, because it is a documented
     * arithmetic identity (fat mass / weight, and weight − fat mass). Derived values keep their `*Derived` flag in the
     * local database and are written with a distinct Health Connect client record id. Pass [includeDerived] = false
     * only to inspect what the scale itself reported.
     */
    fun healthConnectMetrics(record: MeasurementEntity, includeDerived: Boolean = true): Set<HealthMetric> = buildSet {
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

    fun isKnownType(type: Int): Boolean = type in knownTypes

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
            wppDiagnostics = WppDiagnosticFormatter.format(measurement),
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
        wppDiagnostics = candidate.wppDiagnostics,
    )

    fun unmatchedReason(record: MeasurementEntity, mappedProfile: String?): String = when {
        record.guest -> "ambiguous_attribution"
        record.sourceUserId == null && (record.validUserIdCount ?: 0) > 1 -> "ambiguous_user_ids"
        record.sourceUserId == null -> "no_unique_user_id"
        mappedProfile.isNullOrBlank() -> "unmapped_user_id"
        else -> "matched"
    }
}
