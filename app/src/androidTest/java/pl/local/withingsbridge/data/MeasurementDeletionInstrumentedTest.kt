package pl.local.withingsbridge.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue

@RunWith(AndroidJUnit4::class)
class MeasurementDeletionInstrumentedTest {
    @Test
    fun deletingACombinedReadingRemovesOnlyItsRecordsAndKeepsTheRest() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, BridgeDatabase::class.java).build()
        try {
            val repository = MeasurementRepository(database)
            val weight = MeasurementMapper.toEntity(wpp(uid = 11, values = listOf(WppValue(1, 80_000, -3))))
            val heart = MeasurementMapper.toEntity(wpp(uid = 12, values = listOf(WppValue(11, 72, 0))))
            val other = MeasurementMapper.toEntity(
                wpp(uid = 13, seconds = 1_800_000_060, values = listOf(WppValue(1, 79_000, -3))),
            )
            database.measurements().insert(weight)
            database.measurements().insert(heart)
            database.measurements().insert(other)
            val group = MeasurementHistoryGrouper.group(listOf(weight, heart)).single()
            assertTrue(group.isCombinedWeighIn)

            val deleted = repository.deleteMeasurements(MeasurementDeletion.idsFor(group.records))

            assertEquals(2, deleted)
            assertNull(database.measurements().findById(weight.id))
            assertNull(database.measurements().findById(heart.id))
            assertEquals(other, database.measurements().findById(other.id))
            assertEquals(2, database.measurements().deletedAmong(listOf(weight.id, heart.id)).size)
            assertEquals(listOf(other.id), database.measurements().observeAll().first().map { it.id })
        } finally {
            database.close()
        }
    }

    @Test
    fun resentDeletedReadingIsNotSavedAgainButANewReadingIs() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, BridgeDatabase::class.java).build()
        try {
            val repository = MeasurementRepository(database)
            val source = wpp(uid = 11, values = listOf(WppValue(1, 80_000, -3)))
            val entity = MeasurementMapper.toEntity(source)
            database.measurements().insert(entity)
            repository.deleteMeasurements(listOf(entity.id))
            assertNull(database.measurements().findById(entity.id))

            // The scale still holds the reading and sends it again with a different, unstable WPP uid.
            val resent = repository.save(listOf(source.copy(uid = 99)))
            assertEquals(0, resent.inserted)
            assertNull(database.measurements().findById(entity.id))
            assertEquals(1, database.measurements().deletedAmong(listOf(entity.id)).size)

            val freshSource = wpp(uid = 12, seconds = 1_800_000_060, values = listOf(WppValue(1, 79_000, -3)))
            val fresh = repository.save(listOf(freshSource))
            assertEquals(1, fresh.inserted)
            assertNotNull(database.measurements().findById(MeasurementMapper.toEntity(freshSource).id))
            assertEquals(1, database.measurements().observeAll().first().size)
        } finally {
            database.close()
        }
    }

    private fun wpp(uid: Long, seconds: Long = 1_800_000_000, values: List<WppValue>): WppMeasurement = WppMeasurement(
        uid = uid,
        validUserIdCount = 1,
        userIds = listOf(9L),
        attribution = 0,
        algorithm = 3,
        timestampSeconds = seconds,
        values = values,
    )
}
