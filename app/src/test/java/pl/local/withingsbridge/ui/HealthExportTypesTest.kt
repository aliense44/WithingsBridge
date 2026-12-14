package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.R
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue
import pl.local.withingsbridge.data.HealthMetric
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementMapper

class HealthExportTypesTest {
    private fun entity(timestamp: Long? = 1_700_000_100, values: List<WppValue>): MeasurementEntity =
        MeasurementMapper.toEntity(WppMeasurement(1, 1, listOf(3), 0, 3, timestamp, values))

    private val direct = listOf(WppValue(1, 72_000, -3), WppValue(6, 20_000, -3), WppValue(5, 57_600, -3))
    private val derived = listOf(WppValue(1, 72_000, -3), WppValue(8, 14_400, -3))

    @Test
    fun directValuesAreListed() {
        assertEquals(
            listOf(R.string.export_type_weight, R.string.export_type_body_fat, R.string.export_type_lean),
            HealthExportTypes.labelRes(listOf(entity(values = direct))),
        )
    }

    @Test
    fun derivedBodyFatAndLeanMassAreListed() {
        assertEquals(
            listOf(R.string.export_type_weight, R.string.export_type_body_fat, R.string.export_type_lean),
            HealthExportTypes.labelRes(listOf(entity(values = derived))),
        )
    }

    @Test
    fun listMatchesTheExporterMetrics() {
        val rows = listOf(entity(values = direct), entity(values = derived))
        val expected = rows.flatMap { MeasurementMapper.healthConnectMetrics(it) }.toSet()
        assertEquals(expected, HealthExportTypes.metrics(rows))
    }

    @Test
    fun guestRecordsAreExcluded() {
        val guest = entity(values = direct).copy(guest = true)
        assertTrue(HealthExportTypes.exportableRecords(listOf(guest)).isEmpty())
        assertTrue(HealthExportTypes.labelRes(listOf(guest)).isEmpty())
    }

    @Test
    fun timestampEstimatedRecordsAreExcluded() {
        val estimated = entity(timestamp = null, values = direct)
        assertTrue(estimated.timestampEstimated)
        assertTrue(HealthExportTypes.labelRes(listOf(estimated)).isEmpty())
    }

    @Test
    fun excludedRecordsDoNotContributeTypesToAMixedGroup() {
        val ok = entity(values = listOf(WppValue(1, 72_000, -3)))
        val guestWithHeart = entity(values = listOf(WppValue(11, 64, 0))).copy(guest = true)
        val estimatedWithWater = entity(timestamp = null, values = listOf(WppValue(77, 42_000, -3)))

        val rows = listOf(ok, guestWithHeart, estimatedWithWater)

        assertEquals(listOf(ok), HealthExportTypes.exportableRecords(rows))
        assertEquals(setOf(HealthMetric.WEIGHT), HealthExportTypes.metrics(rows))
    }
}
