package pl.local.withingsbridge.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.flow.first

@RunWith(AndroidJUnit4::class)
class RoomMigrationInstrumentedTest {
    @Test
    fun freshDatabaseHasNoSeedProfilesOrMeasurementRows() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, BridgeDatabase::class.java).build()
        try {
            assertTrue(database.localProfiles().getActive().isEmpty())
            assertTrue(database.measurements().observeAll().first().isEmpty())
        } finally {
            database.close()
        }
    }

    @Test
    fun migratesVersionOneRowsAndAssignmentsToCurrentSchemaWithoutDroppingData() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "migration-test-${System.nanoTime()}.db"
        try {
            val legacy = VersionOneDatabase(context, databaseName)
            legacy.writableDatabase.close()
            legacy.close()

            val database = Room.databaseBuilder(context, BridgeDatabase::class.java, databaseName)
                .addMigrations(BridgeDatabase.MIGRATION_1_2, BridgeDatabase.MIGRATION_2_3, BridgeDatabase.MIGRATION_3_4, BridgeDatabase.MIGRATION_4_5)
                .build()
            try {
                val migrated = database.measurements().findById("synthetic-migration-row")
                assertNotNull(migrated)
                assertEquals(789L, migrated!!.sourceUserId)
                assertEquals("MANUAL", migrated.profileAssignmentSource)
                assertEquals("User 1", migrated.manualProfile)
                assertEquals("WYEKSPORTOWANO", migrated.exportStatus)

                val profile = database.localProfiles().find("User 1")
                assertNotNull(profile)
                assertFalse(profile!!.exportConsent)
                assertFalse(profile.autoExportEnabled)
                assertEquals(null, profile.heightCm)
                val repository = MeasurementRepository(database)
                assertTrue(repository.setProfileHeight("User 1", 182))
                assertEquals(182, database.localProfiles().find("User 1")!!.heightCm)
                assertEquals(182, repository.heightAt("User 1", System.currentTimeMillis()))
                assertEquals("WYEKSPORTOWANO", database.measurements().findById("synthetic-migration-row")!!.exportStatus)
            } finally {
                database.close()
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migration4To5BackfillsTheCurrentHeightAtProfileCreationTime() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "height-migration-test-${System.nanoTime()}.db"
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(databaseName)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE local_profiles (name TEXT NOT NULL PRIMARY KEY, " +
                                "createdAtMillis INTEGER NOT NULL, heightCm INTEGER)",
                        )
                        db.execSQL("INSERT INTO local_profiles(name, createdAtMillis, heightCm) VALUES('User 1', 12345, 176)")
                        db.execSQL("INSERT INTO local_profiles(name, createdAtMillis, heightCm) VALUES('User 2', 67890, NULL)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        try {
            val db = helper.writableDatabase
            BridgeDatabase.MIGRATION_4_5.migrate(db)
            db.query("SELECT profileName, effectiveFromMillis, heightCm FROM profile_height_history").use { cursor ->
                assertEquals(1, cursor.count)
                assertTrue(cursor.moveToFirst())
                assertEquals("User 1", cursor.getString(0))
                assertEquals(12345L, cursor.getLong(1))
                assertEquals(176, cursor.getInt(2))
            }
        } finally {
            helper.close()
            context.deleteDatabase(databaseName)
        }
    }

    private class VersionOneDatabase(context: Context, name: String) : SQLiteOpenHelper(context, name, null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE measurements (" +
                    "id TEXT NOT NULL PRIMARY KEY, " +
                    "measurementUid INTEGER, " +
                    "measuredAtMillis INTEGER NOT NULL, " +
                    "timestampEstimated INTEGER NOT NULL, " +
                    "declaredUserCount INTEGER, " +
                    "scaleUserIds TEXT NOT NULL, " +
                    "attribution INTEGER, " +
                    "guest INTEGER NOT NULL, " +
                    "manualProfile TEXT, " +
                    "exportApproved INTEGER NOT NULL, " +
                    "weightKg REAL, fatMassKg REAL, bodyFatPercent REAL, " +
                    "bodyFatPercentDerived INTEGER NOT NULL, leanMassKg REAL, " +
                    "leanMassDerived INTEGER NOT NULL, muscleMassKg REAL, boneMassKg REAL, waterMassKg REAL, " +
                    "visceralFatIndex REAL, vascularAgeYears REAL, basalMetabolicKcalPerDay REAL, " +
                    "metabolicAgeYears REAL, heartRateBpm REAL, algorithm INTEGER, " +
                    "rawValues TEXT NOT NULL, exportStatus TEXT NOT NULL, exportError TEXT)"
            )
            db.execSQL("CREATE INDEX index_measurements_measurementUid_measuredAtMillis ON measurements(measurementUid, measuredAtMillis)")
            db.execSQL("CREATE INDEX index_measurements_exportStatus ON measurements(exportStatus)")
            db.execSQL(
                "INSERT INTO measurements(id, measurementUid, measuredAtMillis, timestampEstimated, declaredUserCount, " +
                    "scaleUserIds, attribution, guest, manualProfile, exportApproved, weightKg, bodyFatPercentDerived, " +
                    "leanMassDerived, rawValues, exportStatus) " +
                    "VALUES('synthetic-migration-row', 41, 1700000000000, 0, 1, '789', 0, 0, 'User 1', 1, 80.0, 0, 0, '1:80000:-3', 'WYEKSPORTOWANO')"
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
}
