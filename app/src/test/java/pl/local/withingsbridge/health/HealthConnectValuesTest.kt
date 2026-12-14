package pl.local.withingsbridge.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementMapper

class HealthConnectValuesTest {
    private fun entity(vararg values: WppValue): MeasurementEntity =
        MeasurementMapper.toEntity(WppMeasurement(1, 1, listOf(3), 0, 3, 1_700_000_100, values.toList()))

    @Test
    fun bodyFatIsRoundedToOneDecimal() {
        val direct = entity(WppValue(1, 72_000, -3), WppValue(6, 20_049, -3))
        assertEquals(20.0, HealthConnectValues.bodyFatPercent(direct)!!, 0.0)
        val roundedUp = entity(WppValue(1, 72_000, -3), WppValue(6, 20_050, -3))
        assertEquals(20.1, HealthConnectValues.bodyFatPercent(roundedUp)!!, 0.0)
    }

    @Test
    fun derivedBodyFatUsesTheSameConversion() {
        // Weight 72 kg, fat mass 14.4 kg -> 20.0 %.
        val derived = entity(WppValue(1, 72_000, -3), WppValue(8, 14_400, -3))
        assertEquals(20.0, HealthConnectValues.bodyFatPercent(derived)!!, 0.0)
        assertEquals(57.6, HealthConnectValues.leanMassKg(derived)!!, 0.0)
    }

    @Test
    fun physicallyImpossibleValuesAreNotReturned() {
        val negativeWeight = entity(WppValue(1, -72_000, -3))
        assertNull(HealthConnectValues.weightKg(negativeWeight))

        val overHundred = entity(WppValue(1, 72_000, -3), WppValue(6, 120_000, -3))
        assertNull(HealthConnectValues.bodyFatPercent(overHundred))

        val negativeLean = entity(WppValue(1, 72_000, -3), WppValue(5, -1_000, -3))
        assertNull(HealthConnectValues.leanMassKg(negativeLean))
    }

    @Test
    fun massKeepsGramResolution() {
        val row = entity(WppValue(1, 72_123, -3))
        assertEquals(72.123, HealthConnectValues.weightKg(row)!!, 0.0)
    }

    @Test
    fun heartRateMustBeAWholeNumberOfBeats() {
        assertEquals(64L, HealthConnectValues.heartRateBpm(entity(WppValue(11, 64, 0))))
        assertNull(HealthConnectValues.heartRateBpm(entity(WppValue(11, 0, 0))))
        assertNull(HealthConnectValues.heartRateBpm(entity(WppValue(11, 400, 0))))
    }

    @Test
    fun basalMetabolicRateIsConvertedFromKilocaloriesToWatts() {
        val row = entity(WppValue(226, 1_700, 0))
        // 1700 kcal/day * 4184 J / 86400 s.
        assertEquals(82.32407407, HealthConnectValues.basalMetabolicRateWatts(row)!!, 1e-8)
    }

    @Test
    fun heightNeedsAPlausibleCentimetreValue() {
        assertEquals(1.8, HealthConnectValues.heightMeters(180)!!, 0.0)
        assertNull(HealthConnectValues.heightMeters(null))
        assertNull(HealthConnectValues.heightMeters(29))
        assertNull(HealthConnectValues.heightMeters(301))
    }

    @Test
    fun provenanceSuffixIsStable() {
        assertEquals("scale", HealthConnectValues.sourceSuffix(false))
        assertEquals("derived", HealthConnectValues.sourceSuffix(true))
    }

    @Test
    fun invalidValuesAreNamedForDiagnostics() {
        val valid = entity(WppValue(1, 72_000, -3), WppValue(6, 20_000, -3))
        assertEquals(emptySet<String>(), HealthConnectValues.invalidTypes(valid, 180))

        val impossibleFat = entity(WppValue(1, 72_000, -3), WppValue(6, 1_200_000, -3))
        assertEquals(setOf("body_fat"), HealthConnectValues.invalidTypes(impossibleFat, 180))

        val impossibleHeartRate = entity(WppValue(11, 0, 0))
        assertEquals(setOf("heart_rate"), HealthConnectValues.invalidTypes(impossibleHeartRate, null))

        // An absent value is not invalid; a stored but implausible height is.
        assertEquals(emptySet<String>(), HealthConnectValues.invalidTypes(valid, null))
        assertEquals(setOf("height"), HealthConnectValues.invalidTypes(valid, 20))
    }
}
