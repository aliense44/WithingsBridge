package pl.local.withingsbridge.data

import java.time.Duration

enum class AnalysisRange(val label: String, val duration: Duration?) {
    DAYS_7("7 dni", Duration.ofDays(7)),
    DAYS_30("30 dni", Duration.ofDays(30)),
    DAYS_90("90 dni", Duration.ofDays(90)),
    YEAR_1("1 rok", Duration.ofDays(365)),
    ALL("Cały okres", null),
}

enum class AnalysisMetric(val label: String, val unit: String) {
    WEIGHT("Masa ciała", "kg"),
    BMI("BMI", "kg/m²"),
    BODY_FAT("Tkanka tłuszczowa", "%"),
    FAT_MASS("Masa tłuszczu", "kg"),
    LEAN_MASS("Masa beztłuszczowa", "kg"),
    MUSCLE_MASS("Masa mięśniowa", "kg"),
    BONE_MASS("Masa kostna", "kg"),
    WATER_MASS("Masa wody", "kg"),
    BMR("Podstawowa przemiana materii", "kcal/d"),
    HEART_RATE("Tętno", "bpm"),
}

data class AnalysisPoint(val timestampMillis: Long, val value: Double)

internal object MeasurementAnalysis {
    fun availableMetrics(records: List<MeasurementEntity>, profileHeightCm: Int? = null): List<AnalysisMetric> =
        AnalysisMetric.entries.filter { metric -> records.any { record -> metric.value(record, profileHeightCm) != null } }

    /** Each point represents a real grouped weigh-in; metrics are never inferred from body weight. */
    fun points(records: List<MeasurementEntity>, metric: AnalysisMetric, profileHeightCm: Int? = null): List<AnalysisPoint> =
        MeasurementHistoryGrouper.group(records)
            .mapNotNull { group ->
                val value = group.records.firstNotNullOfOrNull { record -> metric.value(record, profileHeightCm) } ?: return@mapNotNull null
                AnalysisPoint(group.measuredAtMillis, value)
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
