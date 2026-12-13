package pl.local.withingsbridge.ui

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

    /** Labels in [HealthMetric] declaration order, without duplicates. */
    fun labels(records: List<MeasurementEntity>): List<String> {
        val present = metrics(records)
        return HealthMetric.values().filter { it in present }.map(::label)
    }

    fun label(metric: HealthMetric): String = when (metric) {
        HealthMetric.WEIGHT -> "masa ciała"
        HealthMetric.BODY_FAT_PERCENT -> "procent tkanki tłuszczowej"
        HealthMetric.LEAN_MASS -> "masa beztłuszczowa"
        HealthMetric.BONE_MASS -> "masa kostna"
        HealthMetric.WATER_MASS -> "masa wody"
        HealthMetric.HEART_RATE -> "tętno"
        HealthMetric.BASAL_METABOLIC_RATE -> "BMR"
    }
}
