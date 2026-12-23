package pl.local.withingsbridge.ui

import pl.local.withingsbridge.data.BiologicalSex
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.ProfileAge
import pl.local.withingsbridge.data.ProfileDemographics
import kotlin.math.abs

/** The evidence class is shown with every reference indicator so a device scale is never presented as a clinical norm. */
internal enum class EvidenceClass { CLINICAL, CLINICAL_DERIVED, MANUFACTURER, MANUFACTURER_OBSERVED, RESEARCH }

/** Four visual bands shared by BMI, BMI-derived weight and the Gallagher BMI equivalents. */
internal enum class ResearchBmiZone { BELOW_18_5, FROM_18_5_TO_24_9, FROM_25_TO_29_9, AT_LEAST_30 }

internal data class PersonalHistoryIndicator(
    val minimum: Double,
    val median: Double,
    val maximum: Double,
    val value: Double,
    val sampleCount: Int,
)

internal data class ReferenceIndicator(
    val metric: DetailMetric,
    val value: Double,
    val scaleLow: Double,
    val scaleHigh: Double,
    val normalLow: Double?,
    val normalHigh: Double?,
    /** Upper end of the next BMI-derived band, used only when the four-band model applies. */
    val highStart: Double? = null,
    val category: ReferenceCategory?,
    val evidenceClass: EvidenceClass,
    /** Research BMI-equivalent marker values; these are not manufacturer or clinical categories. */
    val researchMarkers: List<Double> = emptyList(),
    /** Profile identity for a narrowly scoped, screenshot-observed WBS13 calibration. */
    val observedProfileDescription: String? = null,
)

internal data class PredictiveIndicator(val predictedReeKcal: Double)

internal enum class PersonalUnavailable { NO_PROFILE, INSUFFICIENT_HISTORY, INVALID_VALUE }
internal enum class ReferenceUnavailable {
    NO_PROFILE,
    NO_DATE_OF_BIRTH,
    NO_SEX,
    UNDER_TWENTY,
    OVER_SEVENTY_NINE,
    NO_HEIGHT,
    NO_WEIGHT,
    NO_REFERENCE,
    INVALID_VALUE,
}

internal data class DualMetricIndicators(
    val personal: PersonalHistoryIndicator?,
    val personalUnavailable: PersonalUnavailable?,
    val reference: ReferenceIndicator?,
    val referenceUnavailable: ReferenceUnavailable?,
    val predictive: PredictiveIndicator? = null,
)

/**
 * Pure dual-indicator rules for the selected-weigh-in panel.
 *
 * Personal history is supplied by the caller and must already contain strictly earlier weigh-ins only. The
 * reference side is deliberately narrow: CDC adult BMI/weight bands and the Withings-specific visceral-fat index.
 * A WBS13-validated body-fat, lean-mass, muscle-mass, water, bone, BMR or heart-rate norm is not claimed here.
 */
internal object MetricEvidenceLogic {
    /** Three strictly earlier values are the minimum used for a meaningful min/median/max comparison. */
    const val MIN_PRIOR_SAMPLES = 3

    /** Strictly earlier means both an earlier timestamp and a different grouped weigh-in identity. */
    fun isStrictlyEarlier(
        candidateMeasuredAtMillis: Long,
        candidateKey: String,
        selectedMeasuredAtMillis: Long,
        selectedKey: String,
    ): Boolean = candidateMeasuredAtMillis < selectedMeasuredAtMillis && candidateKey != selectedKey

    fun forRow(
        row: DetailRow,
        priorRows: List<DetailRow>,
        profile: LocalProfile?,
        measuredAtMillis: Long,
        heightCm: Int?,
        selectedWeightKg: Double? = null,
    ): DualMetricIndicators {
        val personal = if (!row.value.isFinite()) null else personal(row, priorRows, profile != null)
        val reference = reference(row, profile, measuredAtMillis, heightCm, selectedWeightKg)
        return DualMetricIndicators(
            personal = personal?.first,
            personalUnavailable = personal?.second,
            reference = reference.first,
            referenceUnavailable = reference.second,
            predictive = predictive(row, profile, measuredAtMillis, heightCm, selectedWeightKg),
        )
    }

    private fun personal(
        row: DetailRow,
        priorRows: List<DetailRow>,
        hasProfile: Boolean,
    ): Pair<PersonalHistoryIndicator?, PersonalUnavailable?> {
        if (!hasProfile) return null to PersonalUnavailable.NO_PROFILE
        val values = priorRows.asSequence()
            .filter { it.metric == row.metric && it.value.isFinite() }
            .map { it.value }
            .toList()
        if (values.size < MIN_PRIOR_SAMPLES) return null to PersonalUnavailable.INSUFFICIENT_HISTORY
        val sorted = values.sorted()
        val median = if (sorted.size % 2 == 1) {
            sorted[sorted.size / 2]
        } else {
            (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
        }
        return PersonalHistoryIndicator(
            minimum = sorted.first(),
            median = median,
            maximum = sorted.last(),
            value = row.value,
            sampleCount = sorted.size,
        ) to null
    }

    private fun reference(
        row: DetailRow,
        profile: LocalProfile?,
        measuredAtMillis: Long,
        heightCm: Int?,
        selectedWeightKg: Double?,
    ): Pair<ReferenceIndicator?, ReferenceUnavailable?> {
        if (!row.value.isFinite()) return null to ReferenceUnavailable.INVALID_VALUE
        if (row.metric == DetailMetric.BODY_FAT || row.metric == DetailMetric.FAT_MASS) {
            return bodyFatReference(row, profile, measuredAtMillis, selectedWeightKg)
        }
        if (row.metric == DetailMetric.VISCERAL_FAT) {
            val value = row.value
            if (value !in 0.0..20.0) return null to ReferenceUnavailable.NO_REFERENCE
            return ReferenceIndicator(
                metric = row.metric,
                value = value,
                scaleLow = 0.0,
                scaleHigh = 20.0,
                normalLow = 0.0,
                normalHigh = 5.0,
                category = if (value <= 5.0) ReferenceCategory.NORMAL else ReferenceCategory.HIGH,
                evidenceClass = EvidenceClass.MANUFACTURER,
            ) to null
        }
        if (row.metric in setOf(DetailMetric.LEAN, DetailMetric.MUSCLE, DetailMetric.WATER, DetailMetric.BONE)) {
            return observedCompositionReference(row, profile, measuredAtMillis, heightCm, selectedWeightKg)
        }
        if (row.metric != DetailMetric.BMI && row.metric != DetailMetric.WEIGHT) {
            return null to ReferenceUnavailable.NO_REFERENCE
        }
        if (profile == null) return null to ReferenceUnavailable.NO_PROFILE
        val demographics = ProfileDemographics.from(profile)
        if (demographics.dateOfBirth == null) return null to ReferenceUnavailable.NO_DATE_OF_BIRTH
        val age = ProfileAge.completedYearsAt(demographics.dateOfBirth, measuredAtMillis)
        if (age == null || age < 20) return null to ReferenceUnavailable.UNDER_TWENTY
        if (row.metric == DetailMetric.BMI) {
            return ReferenceIndicator(
                metric = row.metric,
                value = row.value,
                scaleLow = ReferenceRanges.BMI_SCALE_LOW,
                scaleHigh = ReferenceRanges.BMI_SCALE_HIGH,
                normalLow = ReferenceRanges.BMI_NORMAL_LOW,
                normalHigh = ReferenceRanges.BMI_NORMAL_HIGH,
                highStart = ReferenceRanges.BMI_HIGH_START,
                category = ReferenceRanges.bmiCategory(row.value),
                evidenceClass = EvidenceClass.CLINICAL,
            ) to null
        }

        val heightMeters = heightCm?.takeIf { it in 100..250 }?.div(100.0)
            ?: return null to ReferenceUnavailable.NO_HEIGHT
        val normalLow = ReferenceRanges.BMI_NORMAL_LOW * heightMeters * heightMeters
        val normalHigh = ReferenceRanges.BMI_NORMAL_HIGH * heightMeters * heightMeters
        val highStart = ReferenceRanges.BMI_HIGH_START * heightMeters * heightMeters
        val scaleLow = ReferenceRanges.BMI_SCALE_LOW * heightMeters * heightMeters
        val scaleHigh = ReferenceRanges.BMI_SCALE_HIGH * heightMeters * heightMeters
        return ReferenceIndicator(
            metric = row.metric,
            value = row.value,
            scaleLow = scaleLow,
            scaleHigh = scaleHigh,
            normalLow = normalLow,
            normalHigh = normalHigh,
            highStart = highStart,
            category = ReferenceRanges.bmiCategory(row.value / (heightMeters * heightMeters)),
            evidenceClass = EvidenceClass.CLINICAL_DERIVED,
        ) to null
    }

    /**
     * Narrow calibration transcribed from the user's WBS13 app screenshots. It is enabled only
     * for the observed demographic cell (male, age 25–40, 175 cm), never extrapolated.
     * WPP stores components in kg; the Withings screen expresses them as a percentage of the
     * same weigh-in's body weight.
     */
    private fun observedCompositionReference(
        row: DetailRow,
        profile: LocalProfile?,
        measuredAtMillis: Long,
        heightCm: Int?,
        selectedWeightKg: Double?,
    ): Pair<ReferenceIndicator?, ReferenceUnavailable?> {
        if (profile == null) return null to ReferenceUnavailable.NO_PROFILE
        val demographics = ProfileDemographics.from(profile)
        if (demographics.dateOfBirth == null) return null to ReferenceUnavailable.NO_DATE_OF_BIRTH
        if (demographics.biologicalSex == null) return null to ReferenceUnavailable.NO_SEX
        val age = ProfileAge.completedYearsAt(demographics.dateOfBirth, measuredAtMillis)
            ?: return null to ReferenceUnavailable.INVALID_VALUE
        if (demographics.biologicalSex != BiologicalSex.MALE || age !in 25..40 || heightCm != 175) {
            return null to ReferenceUnavailable.NO_REFERENCE
        }
        val weight = selectedWeightKg?.takeIf { it.isFinite() && it > 0.0 }
            ?: return null to ReferenceUnavailable.NO_WEIGHT
        val (normalLow, normalHigh) = when (row.metric) {
            DetailMetric.MUSCLE -> 59.0 to 75.7
            DetailMetric.LEAN -> 62.0 to 79.5
            DetailMetric.WATER -> 44.0 to 55.4
            DetailMetric.BONE -> 3.0 to 3.9
            else -> return null to ReferenceUnavailable.NO_REFERENCE
        }
        val percent = row.value / weight * 100.0
        if (!percent.isFinite() || percent < 0.0 || percent > 100.0) {
            return null to ReferenceUnavailable.INVALID_VALUE
        }
        val category = when {
            percent < normalLow -> ReferenceCategory.LOW
            percent <= normalHigh -> ReferenceCategory.NORMAL
            else -> ReferenceCategory.HIGH
        }
        return ReferenceIndicator(
            metric = row.metric,
            value = percent,
            scaleLow = 0.0,
            scaleHigh = 100.0,
            normalLow = normalLow,
            normalHigh = normalHigh,
            category = category,
            evidenceClass = EvidenceClass.MANUFACTURER_OBSERVED,
            observedProfileDescription = "male, age 25–40, height 175 cm",
        ) to null
    }

    /**
     * Gallagher is a provisional, population-specific research comparison. It is never labelled as
     * a WBS13 clinical normal range, and no ethnicity is inferred from locale or profile data.
     */
    private fun bodyFatReference(
        row: DetailRow,
        profile: LocalProfile?,
        measuredAtMillis: Long,
        selectedWeightKg: Double?,
    ): Pair<ReferenceIndicator?, ReferenceUnavailable?> {
        if (profile == null) return null to ReferenceUnavailable.NO_PROFILE
        val demographics = ProfileDemographics.from(profile)
        if (demographics.dateOfBirth == null) return null to ReferenceUnavailable.NO_DATE_OF_BIRTH
        val age = ProfileAge.completedYearsAt(demographics.dateOfBirth, measuredAtMillis)
        if (age == null || age < 20) return null to ReferenceUnavailable.UNDER_TWENTY
        if (age > 79) return null to ReferenceUnavailable.OVER_SEVENTY_NINE
        if (demographics.biologicalSex == null) return null to ReferenceUnavailable.NO_SEX
        val thresholds = ReferenceModels.gallagher(demographics.biologicalSex, age)
            ?: return null to ReferenceUnavailable.NO_REFERENCE
        val markerValues = listOf(thresholds.bmi18_5, thresholds.bmi25, thresholds.bmi30)
        if (row.metric == DetailMetric.BODY_FAT) {
            val scaleHigh = maxOf(50.0, markerValues.max() + 10.0)
            return ReferenceIndicator(
                metric = row.metric,
                value = row.value,
                scaleLow = 0.0,
                scaleHigh = scaleHigh,
                normalLow = null,
                normalHigh = null,
                category = null,
                evidenceClass = EvidenceClass.RESEARCH,
                researchMarkers = markerValues,
            ) to null
        }
        if (selectedWeightKg == null || !selectedWeightKg.isFinite() || selectedWeightKg <= 0.0) {
            return null to ReferenceUnavailable.NO_WEIGHT
        }
        val massMarkers = markerValues.map { percent -> selectedWeightKg * percent / 100.0 }
        val scaleHigh = maxOf(massMarkers.max() * 1.25, row.value * 1.1, 1.0)
        return ReferenceIndicator(
            metric = row.metric,
            value = row.value,
            scaleLow = 0.0,
            scaleHigh = scaleHigh,
            normalLow = null,
            normalHigh = null,
            category = null,
            evidenceClass = EvidenceClass.RESEARCH,
            researchMarkers = massMarkers,
        ) to null
    }

    private fun predictive(
        row: DetailRow,
        profile: LocalProfile?,
        measuredAtMillis: Long,
        heightCm: Int?,
        selectedWeightKg: Double?,
    ): PredictiveIndicator? {
        if (row.metric != DetailMetric.BMR || profile == null) return null
        val demographics = ProfileDemographics.from(profile)
        val age = ProfileAge.completedYearsAt(demographics.dateOfBirth, measuredAtMillis) ?: return null
        val predicted = ReferenceModels.mifflinPredictedReeKcal(
            sex = demographics.biologicalSex,
            weightKg = selectedWeightKg,
            heightCm = heightCm?.toDouble(),
            ageYears = age,
        ) ?: return null
        return PredictiveIndicator(predicted)
    }

    /** Exact boundary values enter the next band, matching the CDC and Gallagher table semantics. */
    fun researchBmiZone(value: Double, markers: List<Double>): ResearchBmiZone? {
        if (!value.isFinite() || markers.size != 3) return null
        val thresholds = markers.map { it }
        if (thresholds.any { !it.isFinite() } || thresholds.zipWithNext().any { (a, b) -> a >= b }) return null
        return when {
            value < thresholds[0] -> ResearchBmiZone.BELOW_18_5
            value < thresholds[1] -> ResearchBmiZone.FROM_18_5_TO_24_9
            value < thresholds[2] -> ResearchBmiZone.FROM_25_TO_29_9
            else -> ResearchBmiZone.AT_LEAST_30
        }
    }

    fun fraction(value: Double, minimum: Double, maximum: Double): Float {
        if (!value.isFinite() || !minimum.isFinite() || !maximum.isFinite()) return 0.5f
        val span = maximum - minimum
        if (!span.isFinite() || span <= 0.0) return 0.5f
        return ((value - minimum) / span).toFloat().coerceIn(0f, 1f)
    }

    fun approximatelyEqual(first: Double, second: Double): Boolean = abs(first - second) < 1e-9
}
