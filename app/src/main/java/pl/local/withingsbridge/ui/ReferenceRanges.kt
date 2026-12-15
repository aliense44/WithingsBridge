package pl.local.withingsbridge.ui

import androidx.annotation.StringRes
import pl.local.withingsbridge.R

/** Categories used by the reference-range visual. Not every metric has all five categories. */
internal enum class ReferenceCategory(@param:StringRes val labelRes: Int) {
    LOW(R.string.reference_low),
    BELOW(R.string.reference_below),
    NORMAL(R.string.reference_normal),
    ABOVE(R.string.reference_above),
    HIGH(R.string.reference_high),
}

internal data class ReferenceRangeView(
    val metric: DetailMetric,
    val value: Double,
    val unit: UnitKind,
    val normalLow: Double,
    val normalHigh: Double,
    val scaleLow: Double,
    val scaleHigh: Double,
    val category: ReferenceCategory,
)

/**
 * Only ranges with a defensible, citable basis are exposed. BMI currently uses the CDC adult categories; adding a
 * range for body fat, visceral fat, BMR, vascular age or metabolic age would require sex/age/device-specific evidence
 * that this app does not have. Missing evidence is shown as missing, never replaced by an invented norm.
 */
internal object ReferenceRanges {
    const val BMI_SOURCE_URL = "https://www.cdc.gov/bmi/adult-calculator/bmi-categories.html"
    const val BMI_SCALE_LOW = 15.0
    const val BMI_NORMAL_LOW = 18.5
    const val BMI_NORMAL_HIGH = 25.0
    const val BMI_HIGH_START = 30.0
    const val BMI_SCALE_HIGH = 40.0

    fun forRows(rows: List<DetailRow>): ReferenceRangeView? {
        val bmi = rows.firstOrNull { it.metric == DetailMetric.BMI } ?: return null
        return ReferenceRangeView(
            metric = DetailMetric.BMI,
            value = bmi.value,
            unit = DetailMetric.BMI.unit,
            normalLow = BMI_NORMAL_LOW,
            normalHigh = BMI_NORMAL_HIGH,
            scaleLow = BMI_SCALE_LOW,
            scaleHigh = BMI_SCALE_HIGH,
            category = bmiCategory(bmi.value),
        )
    }

    fun bmiCategory(value: Double): ReferenceCategory = when {
        value < BMI_NORMAL_LOW -> ReferenceCategory.LOW
        value < BMI_NORMAL_HIGH -> ReferenceCategory.NORMAL
        value < BMI_HIGH_START -> ReferenceCategory.ABOVE
        else -> ReferenceCategory.HIGH
    }
}
