package pl.local.withingsbridge.ui

import androidx.annotation.StringRes
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.HealthMetric
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementMapper

/**
 * What the export-consent dialog may promise. The metric rules live only in
 * [MeasurementMapper.healthConnectMetrics]; this object maps its result to UI labels and applies the record-level
 * exclusions (guest rows and rows with an estimated timestamp are never exported).
 */
internal object HealthExportTypes {
    fun exportableRecords(records: List<MeasurementEntity>): List<MeasurementEntity> =
        records.filter { !it.guest && !it.timestampEstimated && MeasurementMapper.healthConnectMetrics(it).isNotEmpty() }

    fun metrics(records: List<MeasurementEntity>): Set<HealthMetric> =
        exportableRecords(records).flatMapTo(linkedSetOf()) { MeasurementMapper.healthConnectMetrics(it) }

    /** String resources in [HealthMetric] declaration order, without duplicates. */
    fun labelRes(records: List<MeasurementEntity>): List<Int> {
        val present = metrics(records)
        return HealthMetric.values().filter { it in present }.map(::labelRes)
    }

    @StringRes
    fun labelRes(metric: HealthMetric): Int = when (metric) {
        HealthMetric.WEIGHT -> R.string.export_type_weight
        HealthMetric.BODY_FAT_PERCENT -> R.string.export_type_body_fat
        HealthMetric.LEAN_MASS -> R.string.export_type_lean
        HealthMetric.BONE_MASS -> R.string.export_type_bone
        HealthMetric.WATER_MASS -> R.string.export_type_water
        HealthMetric.HEART_RATE -> R.string.export_type_heart_rate
        HealthMetric.BASAL_METABOLIC_RATE -> R.string.export_type_bmr
    }
}
