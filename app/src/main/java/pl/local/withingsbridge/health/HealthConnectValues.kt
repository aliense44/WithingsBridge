package pl.local.withingsbridge.health

import pl.local.withingsbridge.data.MeasurementEntity
import kotlin.math.roundToLong

/**
 * Pure conversions between the values stored by Withings Bridge and the physical quantities required by Health
 * Connect. Kept free of Android types so every rule (validity, rounding, unit conversion) is covered by JVM unit tests.
 *
 * Rules:
 * - a value the scale reported directly is preferred; the derived flag only tells where it came from;
 * - physically impossible values are not exported (for example a negative mass or a body-fat percentage over 100);
 * - body-fat percentage is rounded to one decimal place as requested for the export;
 * - masses keep three decimals, the scale's own gram resolution, so no reported precision is lost.
 */
internal object HealthConnectValues {
    private const val MASS_DECIMALS = 3
    private const val BODY_FAT_DECIMALS = 1

    /** Health Connect accepts height in metres; the WBS13/Withings profile uses centimetres. */
    private const val MIN_HEIGHT_CM = 30
    private const val MAX_HEIGHT_CM = 300

    /** 1 kcal = 4184 J, one day = 86 400 s; BasalMetabolicRateRecord stores power in watts. */
    private const val JOULES_PER_KILOCALORIE = 4184.0
    private const val SECONDS_PER_DAY = 86_400.0

    fun round(value: Double, decimals: Int): Double {
        var factor = 1.0
        repeat(decimals) { factor *= 10.0 }
        return (value * factor).roundToLong() / factor
    }

    /** Weight in kilograms, or null when absent or not physically valid. */
    fun weightKg(record: MeasurementEntity): Double? =
        record.weightKg?.takeIf { it > 0.0 }?.let { round(it, MASS_DECIMALS) }

    /** Body-fat percentage, direct value first, otherwise the app-derived one; null when invalid. */
    fun bodyFatPercent(record: MeasurementEntity): Double? =
        record.bodyFatPercent?.takeIf { it in 0.0..100.0 }?.let { round(it, BODY_FAT_DECIMALS) }

    /** Lean (fat-free) body mass in kilograms, direct value first, otherwise the app-derived one. */
    fun leanMassKg(record: MeasurementEntity): Double? =
        record.leanMassKg?.takeIf { it > 0.0 }?.let { round(it, MASS_DECIMALS) }

    fun boneMassKg(record: MeasurementEntity): Double? =
        record.boneMassKg?.takeIf { it > 0.0 }?.let { round(it, MASS_DECIMALS) }

    fun bodyWaterMassKg(record: MeasurementEntity): Double? =
        record.waterMassKg?.takeIf { it > 0.0 }?.let { round(it, MASS_DECIMALS) }

    /** Whole beats per minute clamped to a value Health Connect accepts. */
    fun heartRateBpm(record: MeasurementEntity): Long? =
        record.heartRateBpm?.roundToLong()?.takeIf { it in 1L..300L }

    /** Kilocalories per day converted to the watts required by BasalMetabolicRateRecord. */
    fun basalMetabolicRateWatts(record: MeasurementEntity): Double? =
        record.basalMetabolicKcalPerDay
            ?.takeIf { it > 0.0 }
            ?.let { it * JOULES_PER_KILOCALORIE / SECONDS_PER_DAY }

    /** Profile height in centimetres converted to metres, or null when outside a plausible range. */
    fun heightMeters(heightCm: Int?): Double? =
        heightCm?.takeIf { it in MIN_HEIGHT_CM..MAX_HEIGHT_CM }?.div(100.0)

    /** Stable, human-readable suffix that also records whether the value came from the scale or the app. */
    fun sourceSuffix(derived: Boolean): String = if (derived) "derived" else "scale"

    /**
     * Names of stored values that exist but cannot be exported because they fail the physical validity rules above.
     * Reported in diagnostics so a rejected value is visible instead of silently disappearing from the export.
     * A value that is simply absent is not invalid.
     */
    fun invalidTypes(record: MeasurementEntity, heightCm: Int?): Set<String> = buildSet {
        if (record.weightKg != null && weightKg(record) == null) add("weight")
        if (record.bodyFatPercent != null && bodyFatPercent(record) == null) add("body_fat")
        if (record.leanMassKg != null && leanMassKg(record) == null) add("lean_mass")
        if (record.boneMassKg != null && boneMassKg(record) == null) add("bone_mass")
        if (record.waterMassKg != null && bodyWaterMassKg(record) == null) add("water_mass")
        if (record.heartRateBpm != null && heartRateBpm(record) == null) add("heart_rate")
        if (record.basalMetabolicKcalPerDay != null && basalMetabolicRateWatts(record) == null) add("bmr")
        if (heightCm != null && heightMeters(heightCm) == null) add("height")
    }
}
