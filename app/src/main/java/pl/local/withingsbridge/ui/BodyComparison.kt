package pl.local.withingsbridge.ui

import pl.local.withingsbridge.data.AnalysisMetric
import pl.local.withingsbridge.data.AnalysisPoint
import pl.local.withingsbridge.data.MeasurementAnalysis
import pl.local.withingsbridge.data.MeasurementEntity
import kotlin.math.abs

/** Unit used only for the per-tile comparison, never for the stored measurement itself. */
internal enum class BodyDeltaUnit { PERCENTAGE_POINTS, KILOGRAMS, NONE }

/**
 * The whole-body card whose comparison is requested. The analysis metric points to the existing, tested history
 * calculation; BMI stays unitless because it is a ratio, not a mass or percentage.
 */
internal enum class BodyCardMetric(
    val analysisMetric: AnalysisMetric,
    val deltaUnit: BodyDeltaUnit,
    val bodyMetric: BodyMetric?,
) {
    FAT(AnalysisMetric.BODY_FAT, BodyDeltaUnit.PERCENTAGE_POINTS, BodyMetric.FAT),
    LEAN(AnalysisMetric.LEAN_MASS, BodyDeltaUnit.KILOGRAMS, BodyMetric.LEAN),
    MUSCLE(AnalysisMetric.MUSCLE_MASS, BodyDeltaUnit.KILOGRAMS, null),
    WATER(AnalysisMetric.WATER_MASS, BodyDeltaUnit.KILOGRAMS, BodyMetric.WATER),
    BONE(AnalysisMetric.BONE_MASS, BodyDeltaUnit.KILOGRAMS, BodyMetric.BONE),
    BMI(AnalysisMetric.BMI, BodyDeltaUnit.NONE, null),
}

internal data class BodyComparison(
    val previousValue: Double,
    val difference: Double,
    val unit: BodyDeltaUnit,
)

/**
 * Pure comparison rules for Body tiles. The caller passes records already filtered to the selected profile, so a
 * comparison can never borrow a value from another profile. The current group and the previous point must be real
 * grouped weigh-ins containing the same metric; no value is inferred or replaced with zero.
 */
internal object BodyComparisonLogic {
    fun previousFor(
        records: List<MeasurementEntity>,
        currentGroupKey: String,
        metric: BodyCardMetric,
        heightAt: (Long) -> Int?,
    ): AnalysisPoint? =
        previous(MeasurementAnalysis.points(records, metric.analysisMetric, heightAt), currentGroupKey)

    fun previous(points: List<AnalysisPoint>, currentGroupKey: String?): AnalysisPoint? {
        if (currentGroupKey == null) return null
        val currentIndex = points.indexOfLast { it.groupKey == currentGroupKey }
        return if (currentIndex > 0) points[currentIndex - 1] else null
    }

    fun compare(currentValue: Double, previous: AnalysisPoint?, unit: BodyDeltaUnit): BodyComparison? =
        previous?.let { BodyComparison(previous.value, currentValue - previous.value, unit) }

    /** A difference that rounds to zero at the displayed two decimals is presented as no change. */
    fun isUnchanged(difference: Double, decimals: Int = 2): Boolean {
        val scale = when (decimals) {
            0 -> 1.0
            1 -> 10.0
            else -> 100.0
        }
        return abs(difference) * scale < 0.5
    }
}
