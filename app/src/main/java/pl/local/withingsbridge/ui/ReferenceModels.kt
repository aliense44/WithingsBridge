package pl.local.withingsbridge.ui

import pl.local.withingsbridge.data.BiologicalSex

/** Exact research assumptions used by the locally rendered reference models. */
internal data class GallagherThresholds(
    val bmi18_5: Double,
    val bmi25: Double,
    val bmi30: Double,
)

internal enum class GallagherAgeBand { AGE_20_39, AGE_40_59, AGE_60_79 }

/**
 * Offline, source-labelled models. No network lookup is needed to render a reference indicator.
 *
 * The Gallagher values are the white-subgroup BMI-equivalent table from the supplied refinement
 * dataset. They are population-specific research context, not WBS13 validation.
 */
internal object ReferenceModels {
    const val DATASET_VERSION = "1.1.0"
    const val GALLAGHER_SOURCE_URL = "https://doi.org/10.1093/ajcn/72.3.694"
    const val MIFFLIN_SOURCE_URL = "https://pubmed.ncbi.nlm.nih.gov/2305711/"

    fun gallagherAgeBand(ageYears: Int?): GallagherAgeBand? = when (ageYears) {
        in 20..39 -> GallagherAgeBand.AGE_20_39
        in 40..59 -> GallagherAgeBand.AGE_40_59
        in 60..79 -> GallagherAgeBand.AGE_60_79
        else -> null
    }

    fun gallagher(sex: BiologicalSex?, ageYears: Int?): GallagherThresholds? {
        val band = gallagherAgeBand(ageYears) ?: return null
        return when (sex) {
            BiologicalSex.MALE -> when (band) {
                GallagherAgeBand.AGE_20_39 -> GallagherThresholds(8.0, 21.0, 26.0)
                GallagherAgeBand.AGE_40_59 -> GallagherThresholds(11.0, 23.0, 29.0)
                GallagherAgeBand.AGE_60_79 -> GallagherThresholds(13.0, 25.0, 31.0)
            }
            BiologicalSex.FEMALE -> when (band) {
                GallagherAgeBand.AGE_20_39 -> GallagherThresholds(21.0, 33.0, 39.0)
                GallagherAgeBand.AGE_40_59 -> GallagherThresholds(23.0, 35.0, 41.0)
                GallagherAgeBand.AGE_60_79 -> GallagherThresholds(25.0, 38.0, 43.0)
            }
            null -> null
        }
    }

    /** Mifflin-St Jeor predicts resting energy expenditure; it is not a measured WBS13 BMR. */
    fun mifflinPredictedReeKcal(
        sex: BiologicalSex?,
        weightKg: Double?,
        heightCm: Double?,
        ageYears: Int?,
    ): Double? {
        if (sex == null || weightKg == null || heightCm == null || ageYears == null) return null
        if (!weightKg.isFinite() || !heightCm.isFinite() || weightKg <= 0 || heightCm <= 0 || ageYears < 19) return null
        val base = 10.0 * weightKg + 6.25 * heightCm - 5.0 * ageYears
        return when (sex) {
            BiologicalSex.MALE -> base + 5.0
            BiologicalSex.FEMALE -> base - 161.0
        }
    }
}
