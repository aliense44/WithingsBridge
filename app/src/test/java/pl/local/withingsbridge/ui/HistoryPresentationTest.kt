package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementHistoryGrouper
import pl.local.withingsbridge.data.MeasurementMapper

class HistoryPresentationTest {
    @Test
    fun combinedWeighInProducesOneEntryWithValuesFromBothRecords() {
        val weight = row(11, 1_800_000_000, listOf(value(1, 87_300), value(8, 22_200)))
        val heart = row(12, 1_800_000_000, listOf(value(11, 64)))
        val groups = MeasurementHistoryGrouper.group(listOf(weight, heart))
        assertEquals(1, groups.size)
        val rows = MeasurementDetails.rows(groups.single().records, null)
        assertNotNull(rows.firstOrNull { it.metric == DetailMetric.WEIGHT })
        assertEquals(64.0, rows.first { it.metric == DetailMetric.HEART_RATE }.value, 0.0)
    }

    @Test
    fun missingValuesAreNotInvented() {
        val rows = MeasurementDetails.rows(listOf(row(1, 1_800_000_000, listOf(value(1, 80_000)))), null)
        assertEquals(listOf(DetailMetric.WEIGHT), rows.map { it.metric })
    }

    @Test
    fun derivedValuesAndBmiAreMarkedAsCalculated() {
        val record = row(1, 1_800_000_000, listOf(value(1, 80_000), value(8, 20_000)))
        val rows = MeasurementDetails.rows(listOf(record), 180)
        assertEquals(ValueSource.SCALE, rows.first { it.metric == DetailMetric.WEIGHT }.source)
        assertEquals(ValueSource.SCALE, rows.first { it.metric == DetailMetric.FAT_MASS }.source)
        assertEquals(ValueSource.CALCULATED, rows.first { it.metric == DetailMetric.BODY_FAT }.source)
        assertEquals(ValueSource.CALCULATED, rows.first { it.metric == DetailMetric.LEAN }.source)
        val bmi = rows.first { it.metric == DetailMetric.BMI }
        assertEquals(ValueSource.CALCULATED, bmi.source)
        assertEquals(80.0 / (1.8 * 1.8), bmi.value, 1e-9)
    }

    @Test
    fun bmiUsesTheHeightFromTheWeightRecordsOwnTimestamp() {
        val record = row(1, 1_800_000_000, listOf(value(1, 80_000)))
        // The resolver would return a different height for a later timestamp; only the record time may be used.
        val rows = MeasurementDetails.rows(listOf(record)) { at -> if (at == 1_800_000_000_000L) 160 else 180 }
        assertEquals(80.0 / (1.6 * 1.6), rows.first { it.metric == DetailMetric.BMI }.value, 1e-9)
    }

    @Test
    fun bmiNeedsHeight() {
        assertNull(MeasurementDetails.bmi(80.0, null))
        assertNull(MeasurementDetails.bmi(80.0, 0))
        assertNull(MeasurementDetails.bmi(null, 180))
        val rows = MeasurementDetails.rows(listOf(row(1, 1_800_000_000, listOf(value(1, 80_000)))), null)
        assertTrue(rows.none { it.metric == DetailMetric.BMI })
    }

    @Test
    fun selectedProfileFilterKeepsPersonalHistoryInputIsolated() {
        val anna = row(1, 1_800_000_000, listOf(value(1, 80_000))).copy(manualProfile = "Anna")
        val bartek = row(2, 1_800_000_100, listOf(value(1, 70_000))).copy(manualProfile = "Bartek")

        val selected = ProfileSelectionLogic.filter(listOf(anna, bartek), ProfileSelection.Named("Anna"))

        assertEquals(listOf(anna.id), selected.map { it.id })
    }

    @Test
    fun filtersSplitAssignedAndUnassigned() {
        val a = row(1, 1_800_000_000, listOf(value(1, 80_000))).copy(manualProfile = "Maciek")
        val b = row(2, 1_800_000_100, listOf(value(1, 70_000)))
        val groups = MeasurementHistoryGrouper.group(listOf(a, b))
        assertEquals(1, HistoryLogic.filter(groups, HistoryStatusFilter.ASSIGNED, null).size)
        assertEquals(1, HistoryLogic.filter(groups, HistoryStatusFilter.UNASSIGNED, null).size)
        assertEquals(2, HistoryLogic.filter(groups, HistoryStatusFilter.ALL, null).size)
        assertEquals(1, HistoryLogic.filter(groups, HistoryStatusFilter.ALL, "maciek").size)
        assertEquals(groups[0].key, HistoryLogic.find(groups, groups[0].key)?.key)
        assertNull(HistoryLogic.find(groups, "nope"))
    }

    private fun row(uid: Long, seconds: Long, values: List<WppValue>): MeasurementEntity = MeasurementMapper.toEntity(
        WppMeasurement(
            uid = uid,
            validUserIdCount = 1,
            userIds = listOf(9L),
            attribution = 0,
            algorithm = 3,
            timestampSeconds = seconds,
            values = values,
        ),
    )

    private fun value(type: Int, raw: Int) = WppValue(type, raw, if (type == 11) 0 else -3)
}
