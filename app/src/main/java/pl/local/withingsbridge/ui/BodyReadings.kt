package pl.local.withingsbridge.ui

import pl.local.withingsbridge.data.MeasurementEntity

/** The four whole-body values the WBS13 can deliver. None of them is, or implies, a per-segment value. */
internal enum class BodyMetric { FAT, LEAN, WATER, BONE }

internal data class BodyReading(val metric: BodyMetric, val value: Double, val unit: String, val derived: Boolean)

internal object BodyReadings {
    /** Whole-body readings present in one weigh-in. A metric the scale did not send is simply absent. */
    fun from(records: List<MeasurementEntity>): List<BodyReading> = buildList {
        records.firstOrNull { it.bodyFatPercent != null }
            ?.let { add(BodyReading(BodyMetric.FAT, it.bodyFatPercent!!, "%", it.bodyFatPercentDerived)) }
        records.firstOrNull { it.leanMassKg != null }
            ?.let { add(BodyReading(BodyMetric.LEAN, it.leanMassKg!!, "kg", it.leanMassDerived)) }
        records.firstNotNullOfOrNull { it.waterMassKg }?.let { add(BodyReading(BodyMetric.WATER, it, "kg", false)) }
        records.firstNotNullOfOrNull { it.boneMassKg }?.let { add(BodyReading(BodyMetric.BONE, it, "kg", false)) }
    }

    /** The reading to show: the user's choice when available, otherwise the first available one. */
    fun current(available: List<BodyReading>, chosen: String?): BodyReading? =
        available.firstOrNull { it.metric.name == chosen } ?: available.firstOrNull()
}
