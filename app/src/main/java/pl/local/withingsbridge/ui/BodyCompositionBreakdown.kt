package pl.local.withingsbridge.ui

/**
 * Whole-body composition percentages derived only from readings already reported for one weigh-in.
 * A missing, non-positive or inconsistent value hides the bar instead of inventing a result.
 */
internal data class BodyCompositionBreakdown(
    val fatPercent: Double,
    val musclePercent: Double,
    val remainingPercent: Double,
) {
    val fatFraction: Float get() = (fatPercent / 100.0).toFloat()
    val muscleFraction: Float get() = (musclePercent / 100.0).toFloat()
    val remainingFraction: Float get() = (remainingPercent / 100.0).toFloat()
}

internal object BodyCompositionBreakdownLogic {
    fun calculate(
        weightKg: Double?,
        bodyFatPercent: Double?,
        muscleMassKg: Double?,
    ): BodyCompositionBreakdown? {
        if (weightKg == null || bodyFatPercent == null || muscleMassKg == null) return null
        if (!weightKg.isFinite() || !bodyFatPercent.isFinite() || !muscleMassKg.isFinite()) return null
        if (weightKg <= 0.0 || muscleMassKg < 0.0 || bodyFatPercent < 0.0 || bodyFatPercent > 100.0) return null
        if (muscleMassKg > weightKg) return null
        val musclePercent = muscleMassKg / weightKg * 100.0
        if (!musclePercent.isFinite() || musclePercent < 0.0 || musclePercent > 100.0) return null
        val total = bodyFatPercent + musclePercent
        if (total > 100.0 + 1e-6) return null
        val remaining = (100.0 - total).coerceAtLeast(0.0)
        return BodyCompositionBreakdown(
            fatPercent = bodyFatPercent,
            musclePercent = musclePercent,
            remainingPercent = remaining,
        )
    }
}
