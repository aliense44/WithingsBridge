package pl.local.withingsbridge.ui

import androidx.annotation.StringRes
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementHistoryGroup
import pl.local.withingsbridge.health.ExportStatus

internal enum class HistoryStatusFilter { ALL, UNASSIGNED, ASSIGNED }

/** Filtering and lookup over the groups produced by [pl.local.withingsbridge.data.MeasurementHistoryGrouper]. */
internal object HistoryLogic {
    fun isAssigned(group: MeasurementHistoryGroup): Boolean = !group.primary.manualProfile.isNullOrBlank()

    /** [profileName] null means every profile (including unassigned rows). */
    fun filter(
        groups: List<MeasurementHistoryGroup>,
        status: HistoryStatusFilter,
        profileName: String?,
    ): List<MeasurementHistoryGroup> = groups.filter { group ->
        val statusOk = when (status) {
            HistoryStatusFilter.ALL -> true
            HistoryStatusFilter.UNASSIGNED -> !isAssigned(group)
            HistoryStatusFilter.ASSIGNED -> isAssigned(group)
        }
        val profileOk = profileName == null || group.primary.manualProfile.equals(profileName, ignoreCase = true)
        statusOk && profileOk
    }

    fun find(groups: List<MeasurementHistoryGroup>, key: String?): MeasurementHistoryGroup? =
        key?.let { wanted -> groups.firstOrNull { it.key == wanted } }
}

internal enum class ValueSource { SCALE, CALCULATED }

internal enum class UnitKind(val symbol: String?, @StringRes val labelRes: Int?) {
    KG("kg", null), PERCENT("%", null), BPM("bpm", null),
    KCAL_PER_DAY(null, R.string.unit_kcal_per_day), YEARS(null, R.string.unit_years), NONE(null, null),
}

internal enum class DetailMetric(@StringRes val labelRes: Int, val unit: UnitKind, val digits: Int) {
    WEIGHT(R.string.metric_weight, UnitKind.KG, 1),
    BODY_FAT(R.string.metric_body_fat, UnitKind.PERCENT, 1),
    FAT_MASS(R.string.metric_fat_mass, UnitKind.KG, 1),
    LEAN(R.string.metric_lean, UnitKind.KG, 1),
    MUSCLE(R.string.metric_muscle, UnitKind.KG, 1),
    WATER(R.string.metric_water, UnitKind.KG, 1),
    BONE(R.string.metric_bone, UnitKind.KG, 1),
    BMI(R.string.metric_bmi, UnitKind.NONE, 1),
    BMR(R.string.metric_bmr, UnitKind.KCAL_PER_DAY, 0),
    HEART_RATE(R.string.metric_heart_rate, UnitKind.BPM, 0),
    VISCERAL_FAT(R.string.metric_visceral_fat, UnitKind.NONE, 1),
    VASCULAR_AGE(R.string.metric_vascular_age, UnitKind.YEARS, 0),
    METABOLIC_AGE(R.string.metric_metabolic_age, UnitKind.YEARS, 0),
}

internal data class DetailRow(val metric: DetailMetric, val value: Double, val source: ValueSource)

/** The values of one weigh-in. A value the scale did not send is not listed, and nothing is made up. */
internal object MeasurementDetails {
    fun rows(records: List<MeasurementEntity>, heightCm: Int?): List<DetailRow> = rows(records) { heightCm }

    /** [heightAt] supplies the height valid at a record's timestamp, so historical BMI stays stable. */
    fun rows(records: List<MeasurementEntity>, heightAt: (Long) -> Int?): List<DetailRow> {
        val rows = linkedMapOf<DetailMetric, DetailRow>()
        fun put(metric: DetailMetric, value: Double?, source: ValueSource = ValueSource.SCALE) {
            if (value != null && metric !in rows) rows[metric] = DetailRow(metric, value, source)
        }
        // Weight first so BMI can use it; the other values follow the order of the scale's own payload.
        val weightRecord = records.firstOrNull { it.weightKg != null }
        put(DetailMetric.WEIGHT, weightRecord?.weightKg)
        records.forEach { r ->
            put(DetailMetric.BODY_FAT, r.bodyFatPercent, if (r.bodyFatPercentDerived) ValueSource.CALCULATED else ValueSource.SCALE)
            put(DetailMetric.FAT_MASS, r.fatMassKg)
            put(DetailMetric.LEAN, r.leanMassKg, if (r.leanMassDerived) ValueSource.CALCULATED else ValueSource.SCALE)
            put(DetailMetric.MUSCLE, r.muscleMassKg)
            put(DetailMetric.WATER, r.waterMassKg)
            put(DetailMetric.BONE, r.boneMassKg)
        }
        val bmiHeight = weightRecord?.let { heightAt(it.measuredAtMillis) }
        bmi(rows[DetailMetric.WEIGHT]?.value, bmiHeight)?.let { put(DetailMetric.BMI, it, ValueSource.CALCULATED) }
        records.forEach { r ->
            put(DetailMetric.BMR, r.basalMetabolicKcalPerDay)
            put(DetailMetric.HEART_RATE, r.heartRateBpm)
            put(DetailMetric.VISCERAL_FAT, r.visceralFatIndex)
            put(DetailMetric.VASCULAR_AGE, r.vascularAgeYears)
            put(DetailMetric.METABOLIC_AGE, r.metabolicAgeYears)
        }
        return rows.values.toList()
    }

    /** BMI needs a weight and a plausible profile height; otherwise there is no value. */
    fun bmi(weightKg: Double?, heightCm: Int?): Double? {
        if (weightKg == null || heightCm == null || heightCm <= 0) return null
        val meters = heightCm / 100.0
        return weightKg / (meters * meters)
    }

    /** Compact summary shown on the list: the whole-body values that matter most, in a fixed order. */
    fun summary(records: List<MeasurementEntity>): List<DetailRow> {
        val wanted = setOf(DetailMetric.BODY_FAT, DetailMetric.LEAN, DetailMetric.WATER, DetailMetric.BONE, DetailMetric.HEART_RATE)
        return rows(records, null).filter { it.metric in wanted }
    }
}

@StringRes
internal fun exportStatusRes(status: String): Int? = when (status) {
    ExportStatus.EXPORTED -> R.string.export_status_exported
    ExportStatus.PENDING -> R.string.export_status_pending
    ExportStatus.NO_CONSENT -> R.string.export_status_no_consent
    ExportStatus.UNASSIGNED -> R.string.export_status_unassigned
    ExportStatus.UNSUPPORTED -> R.string.export_status_unsupported
    ExportStatus.SKIPPED_BY_POLICY -> R.string.export_status_skipped
    ExportStatus.ERROR -> R.string.export_status_error
    else -> null
}
