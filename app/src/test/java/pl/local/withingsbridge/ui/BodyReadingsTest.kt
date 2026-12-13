package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementMapper

class BodyReadingsTest {
    @Test
    fun presentsOnlyWholeBodyValuesTheScaleActuallySent() {
        val record = row(value(1, 87_300, -3), value(6, 254, -1), value(77, 48_000, -3))

        val readings = BodyReadings.from(listOf(record))

        assertEquals(listOf(BodyMetric.FAT, BodyMetric.WATER), readings.map { it.metric })
        assertEquals(25.4, readings.first { it.metric == BodyMetric.FAT }.value, 0.0001)
    }

    @Test
    fun flagsValuesCalculatedFromFatMassAsDerived() {
        // Weight and fat mass only: body-fat percent and lean mass are calculated by the app.
        val record = row(value(1, 80_000, -3), value(8, 20_000, -3))

        val readings = BodyReadings.from(listOf(record)).associateBy { it.metric }

        assertTrue(readings.getValue(BodyMetric.FAT).derived)
        assertEquals(25.0, readings.getValue(BodyMetric.FAT).value, 0.0001)
        assertTrue(readings.getValue(BodyMetric.LEAN).derived)
        assertEquals(60.0, readings.getValue(BodyMetric.LEAN).value, 0.0001)
    }

    @Test
    fun doesNotInventValuesWhenNothingWasSent() {
        val readings = BodyReadings.from(listOf(row(value(1, 80_000, -3))))

        assertTrue(readings.isEmpty())
        assertNull(BodyReadings.current(readings, BodyMetric.FAT.name))
    }

    @Test
    fun fallsBackToFirstAvailableWhenChosenMetricIsMissing() {
        val readings = BodyReadings.from(listOf(row(value(1, 80_000, -3), value(88, 3_100, -3))))

        assertEquals(BodyMetric.BONE, BodyReadings.current(readings, BodyMetric.WATER.name)?.metric)
    }

    private fun row(vararg values: WppValue): MeasurementEntity = MeasurementMapper.toEntity(
        WppMeasurement(
            uid = 1,
            validUserIdCount = 1,
            userIds = listOf(7L),
            attribution = 0,
            algorithm = 3,
            timestampSeconds = 1_800_000_000,
            values = values.toList(),
        ),
    )

    private fun value(type: Int, raw: Int, exponent: Int) = WppValue(type, raw, exponent)
}
