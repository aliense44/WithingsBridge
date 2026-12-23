package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.data.BiologicalSex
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
        assertEquals(30.0 * 1.8 * 1.8, reference.highStart!!, 1e-9)
        assertEquals(ReferenceCategory.NORMAL, reference.category)
    }

    @Test
    fun cdcBmiBoundariesBelongToTheNextBandAndWeightUsesTheSuppliedHistoricalHeight() {
        val at185 = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.BMI, 18.5),
            priorRows = emptyList(),
            profile = profile,
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 160,
        ).reference!!
        val at25 = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.BMI, 25.0),
            priorRows = emptyList(),
            profile = profile,
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 160,
        ).reference!!
        val at30 = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.BMI, 30.0),
            priorRows = emptyList(),
            profile = profile,
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 160,
        ).reference!!
        assertEquals(ReferenceCategory.NORMAL, at185.category)
        assertEquals(ReferenceCategory.ABOVE, at25.category)
        assertEquals(ReferenceCategory.HIGH, at30.category)
        assertEquals(30.0, at30.highStart!!, 1e-9)

        val weightAt160 = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.WEIGHT, 50.0),
            priorRows = emptyList(),
            profile = profile,
            measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
            heightCm = 160,
        ).reference!!
        assertEquals(18.5 * 1.6 * 1.6, weightAt160.normalLow!!, 1e-9)
        assertEquals(25.0 * 1.6 * 1.6, weightAt160.normalHigh!!, 1e-9)
        assertEquals(30.0 * 1.6 * 1.6, weightAt160.highStart!!, 1e-9)
        assertEquals(ReferenceCategory.NORMAL, weightAt160.category)
    }

    @Test
    fun gallagherResearchZonesUseExactBoundariesAndDynamicSexAndAgeTables() {
        val markers = listOf(8.0, 21.0, 26.0)
        assertEquals(ResearchBmiZone.BELOW_18_5, MetricEvidenceLogic.researchBmiZone(7.99, markers))
        assertEquals(ResearchBmiZone.FROM_18_5_TO_24_9, MetricEvidenceLogic.researchBmiZone(8.0, markers))
        assertEquals(ResearchBmiZone.FROM_18_5_TO_24_9, MetricEvidenceLogic.researchBmiZone(20.99, markers))
        assertEquals(ResearchBmiZone.FROM_25_TO_29_9, MetricEvidenceLogic.researchBmiZone(21.0, markers))
        assertEquals(ResearchBmiZone.FROM_25_TO_29_9, MetricEvidenceLogic.researchBmiZone(25.99, markers))
        assertEquals(ResearchBmiZone.AT_LEAST_30, MetricEvidenceLogic.researchBmiZone(26.0, markers))
        assertEquals(ResearchBmiZone.AT_LEAST_30, MetricEvidenceLogic.researchBmiZone(40.0, markers))
        assertNull(MetricEvidenceLogic.researchBmiZone(20.0, listOf(8.0, Double.NaN, 26.0)))
        assertNull(MetricEvidenceLogic.researchBmiZone(20.0, listOf(21.0, 8.0, 26.0)))

        assertEquals(
            listOf(8.0, 21.0, 26.0),
            ReferenceModels.gallagher(BiologicalSex.MALE, 30)!!.let { listOf(it.bmi18_5, it.bmi25, it.bmi30) },
        )
        assertEquals(
            listOf(21.0, 33.0, 39.0),
            ReferenceModels.gallagher(BiologicalSex.FEMALE, 30)!!.let { listOf(it.bmi18_5, it.bmi25, it.bmi30) },
        )
        assertEquals(
            listOf(11.0, 23.0, 29.0),
            ReferenceModels.gallagher(BiologicalSex.MALE, 50)!!.let { listOf(it.bmi18_5, it.bmi25, it.bmi30) },
        )
        assertEquals(
            listOf(25.0, 38.0, 43.0),
            ReferenceModels.gallagher(BiologicalSex.FEMALE, 70)!!.let { listOf(it.bmi18_5, it.bmi25, it.bmi30) },
        )
    }

    @Test
    fun percentFatAndConvertedMassUseIdenticalBmiEquivalentZones() {
        val percentMarkers = listOf(23.0, 35.0, 41.0)
        val massMarkers = percentMarkers.map { percent -> 70.0 * percent / 100.0 }
        listOf(22.0, 23.0, 34.9, 35.0, 40.9, 41.0, 45.0).forEach { percent ->
            val mass = 70.0 * percent / 100.0
            assertEquals(
                "zone differs at $percent%",
                MetricEvidenceLogic.researchBmiZone(percent, percentMarkers),
                MetricEvidenceLogic.researchBmiZone(mass, massMarkers),
            )
        }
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
        val atBoundary = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.VISCERAL_FAT, 5.0),
            priorRows = emptyList(),
            profile = null,
            measuredAtMillis = 1_700_000_000_000,
            heightCm = null,
        ).reference!!
        assertEquals(ReferenceCategory.NORMAL, atBoundary.category)
        assertEquals(0.0, atBoundary.normalLow!!, 0.0)
        assertEquals(5.0, atBoundary.normalHigh!!, 0.0)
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
    fun observedWbs13CompositionRangesAreAppliedOnlyToTheCapturedProfileCell() {
        val male = LocalProfile(name = "Observed profile", dateOfBirth = "1990-01-01", biologicalSex = "male")
        val measuredAt = java.time.Instant.parse("2026-12-19T20:42:00Z").toEpochMilli()
        val weight = 87.0

        fun observed(metric: DetailMetric, percent: Double) = MetricEvidenceLogic.forRow(
            row = row(metric, weight * percent / 100.0),
            priorRows = emptyList(),
            profile = male,
            measuredAtMillis = measuredAt,
            heightCm = 175,
            selectedWeightKg = weight,
        ).reference!!

        val muscle = observed(DetailMetric.MUSCLE, 71.2)
        assertEquals(EvidenceClass.MANUFACTURER_OBSERVED, muscle.evidenceClass)
        assertEquals(71.2, muscle.value, 1e-9)
        assertEquals(59.0, muscle.normalLow!!, 0.0)
        assertEquals(75.7, muscle.normalHigh!!, 0.0)
        assertEquals(ReferenceCategory.NORMAL, muscle.category)
        assertEquals(ReferenceCategory.NORMAL, observed(DetailMetric.LEAN, 75.0).category)
        assertEquals(ReferenceCategory.NORMAL, observed(DetailMetric.WATER, 54.1).category)
        assertEquals(ReferenceCategory.NORMAL, observed(DetailMetric.BONE, 3.7).category)
        assertEquals(ReferenceCategory.LOW, observed(DetailMetric.MUSCLE, 58.99).category)
        assertEquals(ReferenceCategory.HIGH, observed(DetailMetric.MUSCLE, 75.71).category)

        val wrongHeight = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.MUSCLE, 62.0), priorRows = emptyList(), profile = male,
            measuredAtMillis = measuredAt, heightCm = 176, selectedWeightKg = weight,
        )
        assertNull(wrongHeight.reference)
        assertEquals(ReferenceUnavailable.NO_REFERENCE, wrongHeight.referenceUnavailable)

        val wrongSex = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.MUSCLE, 62.0), priorRows = emptyList(),
            profile = LocalProfile(name = "Other", dateOfBirth = "1990-01-01", biologicalSex = "female"),
            measuredAtMillis = measuredAt, heightCm = 175, selectedWeightKg = weight,
        )
        assertNull(wrongSex.reference)
        assertEquals(ReferenceUnavailable.NO_REFERENCE, wrongSex.referenceUnavailable)

        val missingWeight = MetricEvidenceLogic.forRow(
            row = row(DetailMetric.MUSCLE, 62.0), priorRows = emptyList(), profile = male,
            measuredAtMillis = measuredAt, heightCm = 175, selectedWeightKg = null,
        )
        assertNull(missingWeight.reference)
        assertEquals(ReferenceUnavailable.NO_WEIGHT, missingWeight.referenceUnavailable)
    }

    @Test
    fun metricsWithoutAReliableWbs13RangeHaveNoArtificialReference() {
        listOf(
            DetailMetric.LEAN,
            DetailMetric.MUSCLE,
            DetailMetric.WATER,
            DetailMetric.BONE,
            DetailMetric.HEART_RATE,
            DetailMetric.VASCULAR_AGE,
            DetailMetric.METABOLIC_AGE,
        ).forEach { metric ->
            val indicators = MetricEvidenceLogic.forRow(
                row = row(metric, 20.0),
                priorRows = emptyList(),
                profile = profile,
                measuredAtMillis = java.time.Instant.parse("2024-06-01T12:00:00Z").toEpochMilli(),
                heightCm = 180,
                selectedWeightKg = 70.0,
            )
            assertNull("unexpected reference for $metric", indicators.reference)
            assertEquals(ReferenceUnavailable.NO_REFERENCE, indicators.referenceUnavailable)
        }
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
