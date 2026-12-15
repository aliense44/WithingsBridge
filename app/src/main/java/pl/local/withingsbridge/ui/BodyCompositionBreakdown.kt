package pl.local.withingsbridge.ui

import kotlin.math.abs

/** Whole-body composition components reported by the scale. Water is contained in fat and muscle, not a segment. */
internal enum class BodyCompositionComponent { FAT, MUSCLE, BONE }

internal data class BodyCompositionSegment(
    val component: BodyCompositionComponent,
    val percent: Double,
) {
    val fraction: Float get() = (percent / 100.0).toFloat()
}

/**
 * Whole-body composition percentages derived only from readings already reported for one weigh-in.
 * A missing, non-positive or inconsistent value hides the bar instead of inventing a result.
 */
internal data class BodyCompositionBreakdown(
    val segments: List<BodyCompositionSegment>,
) {
    fun percent(component: BodyCompositionComponent): Double =
        segments.first { it.component == component }.percent

    val fatPercent: Double get() = percent(BodyCompositionComponent.FAT)
    val musclePercent: Double get() = percent(BodyCompositionComponent.MUSCLE)
    val bonePercent: Double get() = percent(BodyCompositionComponent.BONE)
}

internal object BodyCompositionBreakdownLogic {
    const val SUM_TOLERANCE_PERCENT = 1.0

    fun calculate(
        weightKg: Double?,
        bodyFatPercent: Double?,
        muscleMassKg: Double?,
        boneMassKg: Double?,
    ): BodyCompositionBreakdown? {
        if (weightKg == null || bodyFatPercent == null || muscleMassKg == null || boneMassKg == null) return null
        if (!weightKg.isFinite() || !bodyFatPercent.isFinite() || !muscleMassKg.isFinite() || !boneMassKg.isFinite()) {
            return null
        }
        if (weightKg <= 0.0 || muscleMassKg < 0.0 || boneMassKg < 0.0) return null
        if (bodyFatPercent < 0.0 || bodyFatPercent > 100.0) return null
        if (muscleMassKg > weightKg || boneMassKg > weightKg) return null
        val musclePercent = muscleMassKg / weightKg * 100.0
        val bonePercent = boneMassKg / weightKg * 100.0
        if (!musclePercent.isFinite() || !bonePercent.isFinite()) return null
        if (musclePercent < 0.0 || musclePercent > 100.0 || bonePercent < 0.0 || bonePercent > 100.0) return null
        val total = bodyFatPercent + musclePercent + bonePercent
        if (!total.isFinite() || abs(total - 100.0) > SUM_TOLERANCE_PERCENT) return null
        return BodyCompositionBreakdown(
            segments = listOf(
                BodyCompositionSegment(BodyCompositionComponent.FAT, bodyFatPercent),
                BodyCompositionSegment(BodyCompositionComponent.MUSCLE, musclePercent),
                BodyCompositionSegment(BodyCompositionComponent.BONE, bonePercent),
            ),
        )
    }
}
