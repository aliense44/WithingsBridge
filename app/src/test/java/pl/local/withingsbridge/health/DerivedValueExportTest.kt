package pl.local.withingsbridge.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue
import pl.local.withingsbridge.data.HealthMetric
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementMapper

class DerivedValueExportTest {
    private fun entity(vararg values: WppValue): MeasurementEntity =
        MeasurementMapper.toEntity(WppMeasurement(1, 1, listOf(3), 0, 3, 1_700_000_100, values.toList()))

    @Test
    fun appCalculatedFatPercentAndLeanMassStayLocalButAreNotExportedByDefault() {
        // Weight 72 kg and fat mass 14.4 kg only: percent and lean mass are calculated by the app.
        val row = entity(WppValue(1, 72_000, -3), WppValue(8, 14_400, -3))

        assertTrue(row.bodyFatPercentDerived)
        assertTrue(row.leanMassDerived)
        assertEquals(20.0, row.bodyFatPercent!!, 0.00001)
        assertEquals(setOf(HealthMetric.WEIGHT), MeasurementMapper.healthConnectMetrics(row))
        assertEquals(
            setOf(HealthMetric.WEIGHT, HealthMetric.BODY_FAT_PERCENT, HealthMetric.LEAN_MASS),
            MeasurementMapper.healthConnectMetrics(row, includeDerived = true),
        )
    }

    @Test
    fun valuesReportedDirectlyByTheScaleAreStillExported() {
        // Type 6 = body fat percent, type 5 = lean mass reported by the device.
        val row = entity(WppValue(1, 72_000, -3), WppValue(6, 20_000, -3), WppValue(5, 57_600, -3))

        assertFalse(row.bodyFatPercentDerived)
        assertFalse(row.leanMassDerived)
        assertTrue(HealthMetric.BODY_FAT_PERCENT in MeasurementMapper.healthConnectMetrics(row))
        assertTrue(HealthMetric.LEAN_MASS in MeasurementMapper.healthConnectMetrics(row))
    }

    @Test
    fun measurementWithOnlyDerivedValuesHasNothingToExport() {
        val row = entity(WppValue(1, 72_000, -3), WppValue(8, 14_400, -3))
            .copy(weightKg = null)

        assertTrue(MeasurementMapper.healthConnectMetrics(row).isEmpty())
        assertFalse(MeasurementMapper.hasKnownHealthConnectValue(row))
    }
}
