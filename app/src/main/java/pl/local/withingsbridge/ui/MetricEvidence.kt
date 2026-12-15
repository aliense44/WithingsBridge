package pl.local.withingsbridge.ui

import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.ProfileAge
import pl.local.withingsbridge.data.ProfileDemographics
import kotlin.math.abs

/** The evidence class is shown with every reference indicator so a device scale is never presented as a clinical norm. */
internal enum class EvidenceClass { CLINICAL, CLINICAL_DERIVED, MANUFACTURER }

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
    val category: ReferenceCategory?,
    val evidenceClass: EvidenceClass,
)

internal enum class PersonalUnavailable { NO_PROFILE, INSUFFICIENT_HISTORY, INVALID_VALUE }
internal enum class ReferenceUnavailable { NO_PROFILE, NO_DATE_OF_BIRTH, UNDER_TWENTY, NO_HEIGHT, NO_REFERENCE, INVALID_VALUE }

internal data class DualMetricIndicators(
    val personal: PersonalHistoryIndicator?,
    val personalUnavailable: PersonalUnavailable?,
    val reference: ReferenceIndicator?,
    val referenceUnavailable: ReferenceUnavailable?,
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
    ): DualMetricIndicators {
        val personal = if (!row.value.isFinite()) null else personal(row, priorRows, profile != null)
        val reference = reference(row, profile, measuredAtMillis, heightCm)
        return DualMetricIndicators(
            personal = personal?.first,
            personalUnavailable = personal?.second,
            reference = reference.first,
            referenceUnavailable = reference.second,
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
    ): Pair<ReferenceIndicator?, ReferenceUnavailable?> {
        if (!row.value.isFinite()) return null to ReferenceUnavailable.INVALID_VALUE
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
                category = ReferenceRanges.bmiCategory(row.value),
                evidenceClass = EvidenceClass.CLINICAL,
            ) to null
        }

        val heightMeters = heightCm?.takeIf { it in 100..250 }?.div(100.0)
            ?: return null to ReferenceUnavailable.NO_HEIGHT
        val normalLow = ReferenceRanges.BMI_NORMAL_LOW * heightMeters * heightMeters
        val normalHigh = ReferenceRanges.BMI_NORMAL_HIGH * heightMeters * heightMeters
        val scaleLow = ReferenceRanges.BMI_SCALE_LOW * heightMeters * heightMeters
        val scaleHigh = ReferenceRanges.BMI_SCALE_HIGH * heightMeters * heightMeters
        return ReferenceIndicator(
            metric = row.metric,
            value = row.value,
            scaleLow = scaleLow,
            scaleHigh = scaleHigh,
            normalLow = normalLow,
            normalHigh = normalHigh,
            category = null,
            evidenceClass = EvidenceClass.CLINICAL_DERIVED,
        ) to null
    }

    fun fraction(value: Double, minimum: Double, maximum: Double): Float {
        if (!value.isFinite() || !minimum.isFinite() || !maximum.isFinite()) return 0.5f
        val span = maximum - minimum
        if (!span.isFinite() || span <= 0.0) return 0.5f
        return ((value - minimum) / span).toFloat().coerceIn(0f, 1f)
    }

    fun approximatelyEqual(first: Double, second: Double): Boolean = abs(first - second) < 1e-9
}
