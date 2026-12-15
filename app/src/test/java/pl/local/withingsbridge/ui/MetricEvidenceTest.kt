package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.data.LocalProfile

class MetricEvidenceTest {
    private val profile = LocalProfile(
        name = "Anna",
        dateOfBirth = "1980-01-01",
        biologicalSex = "female",
    )

    @Test
    fun personalHistoryNeedsThreeStrictlyEarlierValuesAndUsesMedian() {
        val prior = listOf(
            row(DetailMetric.WEIGHT, 70.0),
            row(DetailMetric.WEIGHT, 74.0),
            row(DetailMetric.WEIGHT, 72.0),
        )
        val indicators = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.WEIGHT, 71.0),
            priorRows = prior,
            profile = profile,
            measuredAtMillis = 1_700_000_000_000,
            heightCm = 180,
        )
        assertEquals(70.0, indicators.personal!!.minimum, 0.0)
        assertEquals(72.0, indicators.personal!!.median, 0.0)
        assertEquals(74.0, indicators.personal!!.maximum, 0.0)
        assertEquals(3, indicators.personal!!.sampleCount)

        val tooShort = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.WEIGHT, 71.0),
            priorRows = prior.take(2),
            profile = profile,
            measuredAtMillis = 1_700_000_000_000,
            heightCm = 180,
        )
        assertEquals(PersonalUnavailable.INSUFFICIENT_HISTORY, tooShort.personalUnavailable)
        assertNull(tooShort.personal)
    }

    @Test
    fun selectedAndFutureGroupsAreNotPriorHistory() {
        assertTrue(MetricEvidenceLogic.isStrictlyEarlier(10, "a", 20, "b"))
        assertFalse(MetricEvidenceLogic.isStrictlyEarlier(20, "a", 20, "b"))
        assertFalse(MetricEvidenceLogic.isStrictlyEarlier(30, "a", 20, "b"))
        assertFalse(MetricEvidenceLogic.isStrictlyEarlier(10, "same", 20, "same"))
    }

    @Test
    fun adultBmiReferenceRequiresDateOfBirthAndAgeTwenty() {
        val ready = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.BMI, 22.0),
            priorRows = emptyList(),
            profile = profile,
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 180,
        ).reference
        assertEquals(EvidenceClass.CLINICAL, ready!!.evidenceClass)
        assertEquals(ReferenceCategory.NORMAL, ready.category)

        val noDob = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.BMI, 22.0),
            priorRows = emptyList(),
            profile = LocalProfile(name = "No DOB"),
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 180,
        )
        assertEquals(ReferenceUnavailable.NO_DATE_OF_BIRTH, noDob.referenceUnavailable)

        val child = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.BMI, 22.0),
            priorRows = emptyList(),
            profile = LocalProfile(name = "Child", dateOfBirth = "2010-01-01"),
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 180,
        )
        assertEquals(ReferenceUnavailable.UNDER_TWENTY, child.referenceUnavailable)
    }

    @Test
    fun weightIntervalUsesHistoricalHeightAndIsClearlyDerived() {
        val reference = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.WEIGHT, 75.0),
            priorRows = emptyList(),
            profile = profile,
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 180,
        ).reference!!
        assertEquals(EvidenceClass.CLINICAL_DERIVED, reference.evidenceClass)
        assertEquals(18.5 * 1.8 * 1.8, reference.normalLow!!, 1e-9)
        assertEquals(25.0 * 1.8 * 1.8, reference.normalHigh!!, 1e-9)
        assertNull(reference.category)
    }

    @Test
    fun withingsVisceralIndexIsManufacturerSpecificAndDoesNotNeedAProfile() {
        val reference = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.VISCERAL_FAT, 5.1),
            priorRows = emptyList(),
            profile = null,
            measuredAtMillis = 1_700_000_000_000,
            heightCm = null,
        ).reference!!
        assertEquals(EvidenceClass.MANUFACTURER, reference.evidenceClass)
        assertEquals(ReferenceCategory.HIGH, reference.category)
        val bodyFat = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.BODY_FAT, 22.0),
            priorRows = emptyList(),
            profile = profile,
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 180,
        ).reference!!
        assertEquals(EvidenceClass.RESEARCH, bodyFat.evidenceClass)
        assertEquals(listOf(23.0, 35.0, 41.0), bodyFat.researchMarkers)
        assertNull(bodyFat.category)
        assertEquals(ReferenceUnavailable.NO_SEX, MetricEvidenceLogic.forRow(
            row = row(DetailMetric.BODY_FAT, 22.0),
            priorRows = emptyList(),
            profile = LocalProfile(name = "No sex", dateOfBirth = "1980-01-01"),
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 180,
        ).referenceUnavailable)
        assertEquals(ReferenceUnavailable.OVER_SEVENTY_NINE, MetricEvidenceLogic.forRow(
            row = row(DetailMetric.BODY_FAT, 22.0),
            priorRows = emptyList(),
            profile = LocalProfile(name = "Older", dateOfBirth = "1940-01-01", biologicalSex = "female"),
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 180,
        ).referenceUnavailable)
    }

    @Test
    fun fatMassReferenceIsTheSameCriterionConvertedWithSelectedWeight() {
        val reference = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.FAT_MASS, 20.0),
            priorRows = emptyList(),
            profile = profile,
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 180,
            selectedWeightKg = 70.0,
        ).reference!!
        assertEquals(EvidenceClass.RESEARCH, reference.evidenceClass)
        assertEquals(listOf(16.1, 24.5, 28.7), reference.researchMarkers)
        assertEquals(ReferenceUnavailable.NO_WEIGHT, MetricEvidenceLogic.forRow(
            row = row(DetailMetric.FAT_MASS, 20.0),
            priorRows = emptyList(),
            profile = profile,
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 180,
        ).referenceUnavailable)
    }

    @Test
    fun mifflinPredictionUsesHistoricalProfileAndIsNotACategory() {
        val indicators = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.BMR, 1600.0),
            priorRows = emptyList(),
            profile = profile,
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 180,
            selectedWeightKg = 70.0,
        )
        assertEquals(1444.0, indicators.predictive!!.predictedReeKcal, 1e-9)
        assertNull(indicators.reference)
        assertEquals(ReferenceUnavailable.NO_REFERENCE, indicators.referenceUnavailable)
    }

    private fun row(metric: DetailMetric, value: Double) = DetailRow(metric, value, ValueSource.SCALE)
}
