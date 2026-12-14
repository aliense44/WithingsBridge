package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue

class MeasurementDeletionTest {
    @Test
    fun deletesEveryRecordOfTheSelectedReadingOnceAndNoOtherRecord() {
        val weight = measurement(uid = 11, values = listOf(WppValue(1, 80_000, -3)))
        val heart = measurement(uid = 12, values = listOf(WppValue(11, 72, 0)))
        val other = measurement(uid = 13, seconds = 1_800_000_060, values = listOf(WppValue(1, 79_000, -3)))

        val ids = MeasurementDeletion.idsFor(listOf(weight, heart, weight))

        assertEquals(listOf(weight.id, heart.id), ids)
        assertFalse(other.id in ids)
    }

    @Test
    fun resentReadingKeepsItsIdAndStaysSuppressed() {
        val original = measurement(uid = 11, values = listOf(WppValue(1, 80_000, -3)))
        // WPP uid is documented as unstable; the same timestamp and values must still produce the deleted id.
        val resent = measurement(uid = 99, values = listOf(WppValue(1, 80_000, -3)))

        assertEquals(original.id, resent.id)
        assertTrue(MeasurementDeletion.isSuppressed(resent.id, setOf(original.id)))
    }

    @Test
    fun unrelatedNewReadingIsNotSuppressed() {
        val deleted = measurement(uid = 11, values = listOf(WppValue(1, 80_000, -3)))
        val fresh = measurement(uid = 12, seconds = 1_800_000_060, values = listOf(WppValue(1, 79_000, -3)))

        assertFalse(MeasurementDeletion.isSuppressed(fresh.id, setOf(deleted.id)))
    }

    private fun measurement(
        uid: Long,
        seconds: Long = 1_800_000_000,
        values: List<WppValue>,
    ): MeasurementEntity = MeasurementMapper.toEntity(
        WppMeasurement(
            uid = uid,
            validUserIdCount = 1,
            userIds = listOf(9L),
            attribution = 0,
            algorithm = 3,
            timestampSeconds = seconds,
            values = values,
        ),
        receivedAtMillis = 1_800_000_500_000,
    )
}
