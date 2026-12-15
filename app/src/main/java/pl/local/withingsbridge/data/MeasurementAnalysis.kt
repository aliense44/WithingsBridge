package pl.local.withingsbridge.data

import java.time.Duration

enum class AnalysisRange(val label: String, val duration: Duration?) {
    DAYS_7("7 days", Duration.ofDays(7)),
    DAYS_30("30 days", Duration.ofDays(30)),
    DAYS_90("90 days", Duration.ofDays(90)),
    YEAR_1("1 year", Duration.ofDays(365)),
    ALL("All time", null),
}

enum class AnalysisMetric(val label: String, val unit: String) {
    WEIGHT("Body weight", "kg"),
    BMI("BMI", "kg/m²"),
    BODY_FAT("Body fat", "%"),
    FAT_MASS("Fat mass", "kg"),
    LEAN_MASS("Lean mass", "kg"),
    MUSCLE_MASS("Muscle mass", "kg"),
    BONE_MASS("Bone mass", "kg"),
    WATER_MASS("Water mass", "kg"),
    BMR("Basal metabolic rate", "kcal/d"),
    HEART_RATE("Heart rate", "bpm"),
}

data class AnalysisPoint(
    val timestampMillis: Long,
    val value: Double,
    /** True when the scale supplied no measurement time and the app had to use the receive time. */
    val timestampEstimated: Boolean = false,
    /** Stable key of the grouped weigh-in, used to show every value from the same weigh-in. */
    val groupKey: String? = null,
)

internal object MeasurementAnalysis {
    fun availableMetrics(records: List<MeasurementEntity>, profileHeightCm: Int? = null): List<AnalysisMetric> =
        availableMetrics(records) { profileHeightCm }

    /**
     * [heightAt] returns the profile height valid at a measurement timestamp, so BMI history is not recomputed with
     * today's height.
     */
    fun availableMetrics(records: List<MeasurementEntity>, heightAt: (Long) -> Int?): List<AnalysisMetric> =
        AnalysisMetric.entries.filter { metric -> records.any { record -> metric.value(record, heightAt(record.measuredAtMillis)) != null } }

    /** Each point represents a real grouped weigh-in; metrics are never inferred from body weight. */
    fun points(records: List<MeasurementEntity>, metric: AnalysisMetric, profileHeightCm: Int? = null): List<AnalysisPoint> =
        points(records, metric) { profileHeightCm }

    fun points(records: List<MeasurementEntity>, metric: AnalysisMetric, heightAt: (Long) -> Int?): List<AnalysisPoint> =
        MeasurementHistoryGrouper.group(records)
            .mapNotNull { group ->
                val value = group.records.firstNotNullOfOrNull { record -> metric.value(record, heightAt(record.measuredAtMillis)) } ?: return@mapNotNull null
                AnalysisPoint(
                    timestampMillis = group.measuredAtMillis,
                    value = value,
                    timestampEstimated = group.records.any { it.timestampEstimated },
                    groupKey = group.key,
                )
            }
            .sortedBy(AnalysisPoint::timestampMillis)

    fun withinRange(
        points: List<AnalysisPoint>,
        range: AnalysisRange,
        nowMillis: Long,
    ): List<AnalysisPoint> {
        val duration = range.duration ?: return points
        val threshold = nowMillis - duration.toMillis()
        return points.filter { it.timestampMillis >= threshold && it.timestampMillis <= nowMillis }
    }

    fun change(first: AnalysisPoint?, latest: AnalysisPoint?): Double? =
        if (first == null || latest == null || first == latest) null else latest.value - first.value

    private fun AnalysisMetric.value(record: MeasurementEntity, profileHeightCm: Int?): Double? = when (this) {
        AnalysisMetric.WEIGHT -> record.weightKg
        AnalysisMetric.BMI -> {
            val heightMeters = profileHeightCm?.takeIf { it in ProfileHeight.MIN_CM..ProfileHeight.MAX_CM }?.div(100.0)
            record.weightKg?.takeIf { it > 0.0 }?.let { weight -> heightMeters?.let { weight / (it * it) } }
        }
        AnalysisMetric.BODY_FAT -> record.bodyFatPercent
        AnalysisMetric.FAT_MASS -> record.fatMassKg
        AnalysisMetric.LEAN_MASS -> record.leanMassKg
        AnalysisMetric.MUSCLE_MASS -> record.muscleMassKg
        AnalysisMetric.BONE_MASS -> record.boneMassKg
        AnalysisMetric.WATER_MASS -> record.waterMassKg
        AnalysisMetric.BMR -> record.basalMetabolicKcalPerDay
        AnalysisMetric.HEART_RATE -> record.heartRateBpm
    }
}
