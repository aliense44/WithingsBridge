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
    fun migration8To9PreservesExistingRowsAndAllowsDiagnosticRoundTrip() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "migration-v8-v9-test-${System.nanoTime()}.db"
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(databaseName)
                .callback(object : SupportSQLiteOpenHelper.Callback(8) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE measurements (" +
                                "id TEXT NOT NULL PRIMARY KEY, weightKg REAL NOT NULL)",
                        )
                        db.execSQL(
                            "INSERT INTO measurements(id, weightKg) VALUES('existing-v8-row', 81.25)",
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        try {
            val db = helper.writableDatabase
            BridgeDatabase.MIGRATION_8_9.migrate(db)

            db.query("SELECT id, weightKg, wppDiagnostics FROM measurements WHERE id = 'existing-v8-row'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("existing-v8-row", cursor.getString(0))
                assertEquals(81.25, cursor.getDouble(1), 0.0)
                assertEquals("", cursor.getString(2))
            }

            db.execSQL(
                "UPDATE measurements SET wppDiagnostics = 'Value[0]: type=177; raw=451' WHERE id = 'existing-v8-row'",
            )
            db.query("SELECT wppDiagnostics FROM measurements WHERE id = 'existing-v8-row'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Value[0]: type=177; raw=451", cursor.getString(0))
            }
        } finally {
            helper.close()
            context.deleteDatabase(databaseName)
        }
    }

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
                .addMigrations(BridgeDatabase.MIGRATION_1_2, BridgeDatabase.MIGRATION_2_3, BridgeDatabase.MIGRATION_3_4, BridgeDatabase.MIGRATION_4_5, BridgeDatabase.MIGRATION_5_6, BridgeDatabase.MIGRATION_6_7, BridgeDatabase.MIGRATION_7_8, BridgeDatabase.MIGRATION_8_9)
                .build()
            try {
                val migrated = database.measurements().findById("synthetic-migration-row")
                assertNotNull(migrated)
                assertEquals(789L, migrated!!.sourceUserId)
                assertEquals("MANUAL", migrated.profileAssignmentSource)
                assertEquals("User 1", migrated.manualProfile)
                assertEquals("WYEKSPORTOWANO", migrated.exportStatus)
                assertEquals("", migrated.wppDiagnostics)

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
    fun migrationFromVersionFourKeepsMeasurementsAssignmentsConsentsStatusesAndHeights() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "migration-v4-test-${System.nanoTime()}.db"
        try {
            VersionFourDatabase(context, databaseName).apply {
                writableDatabase.close()
                close()
            }
            val database = Room.databaseBuilder(context, BridgeDatabase::class.java, databaseName)
                .addMigrations(BridgeDatabase.MIGRATION_4_5, BridgeDatabase.MIGRATION_5_6, BridgeDatabase.MIGRATION_6_7, BridgeDatabase.MIGRATION_7_8, BridgeDatabase.MIGRATION_8_9)
                .build()
            try {
                val measurement = database.measurements().findById("v4-measurement")
                assertNotNull(measurement)
                assertEquals(80.0, measurement!!.weightKg!!, 0.0)
                assertEquals("User 1", measurement.manualProfile)
                assertEquals(1L, measurement.sourceUserId)
                assertEquals("WPP_MAP", measurement.profileAssignmentSource)
                assertTrue(measurement.exportApproved)
                assertEquals("WYEKSPORTOWANO", measurement.exportStatus)
                assertEquals(1, measurement.exportMappingVersion)

                val profile = database.localProfiles().find("User 1")
                assertNotNull(profile)
                assertTrue(profile!!.exportConsent)
                assertTrue(profile.autoExportEnabled)
                assertEquals(176, profile.heightCm)
                assertEquals(12_345L, profile.createdAtMillis)
                assertEquals("User 1", database.profileMappings().find(1L)?.localProfile)

                val history = database.localProfiles().heightHistoryFor("User 1")
                assertEquals(1, history.size)
                assertEquals(12_345L, history.single().effectiveFromMillis)
                assertEquals(176, history.single().heightCm)
                assertTrue(history.single().eventId.isNotBlank())

                // The row exported by the old mapping is discoverable for an explicit, idempotent backfill.
                assertEquals(1, MeasurementRepository(database).requeueHistoricalExports())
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

    @Test
    fun migration6To7KeepsExistingMeasurementsAndProfilesAndStartsWithoutTombstones() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "migration-v6-test-${System.nanoTime()}.db"
        try {
            VersionFourDatabase(context, databaseName).apply {
                writableDatabase.close()
                close()
            }
            // Bring the fixture to the real version 6 schema with the production migrations, then let Room apply 6 to 7.
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(databaseName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build(),
            )
            try {
                val db = helper.writableDatabase
                BridgeDatabase.MIGRATION_4_5.migrate(db)
                BridgeDatabase.MIGRATION_5_6.migrate(db)
                db.execSQL("PRAGMA user_version = 6")
            } finally {
                helper.close()
            }

            val database = Room.databaseBuilder(context, BridgeDatabase::class.java, databaseName)
                .addMigrations(BridgeDatabase.MIGRATION_6_7, BridgeDatabase.MIGRATION_7_8, BridgeDatabase.MIGRATION_8_9)
                .build()
            try {
                val measurement = database.measurements().findById("v4-measurement")
                assertNotNull(measurement)
                assertEquals(80.0, measurement!!.weightKg!!, 0.0)
                assertEquals("User 1", measurement.manualProfile)
                assertEquals(1L, measurement.sourceUserId)
                assertEquals("WYEKSPORTOWANO", measurement.exportStatus)

                val profile = database.localProfiles().find("User 1")
                assertNotNull(profile)
                assertTrue(profile!!.exportConsent)
                assertEquals(176, profile.heightCm)
                assertEquals("User 1", database.profileMappings().find(1L)?.localProfile)
                assertEquals(0, database.measurements().deletedIds().size)
            } finally {
                database.close()
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    @Test
    fun migration7To8AddsNullableLocalDemographicsWithoutChangingExistingProfiles() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val databaseName = "migration-v7-test-${System.nanoTime()}.db"
        try {
            VersionFourDatabase(context, databaseName).apply {
                writableDatabase.close()
                close()
            }
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(databaseName)
                    .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                        override fun onCreate(db: SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build(),
            )
            try {
                val db = helper.writableDatabase
                BridgeDatabase.MIGRATION_4_5.migrate(db)
                BridgeDatabase.MIGRATION_5_6.migrate(db)
                BridgeDatabase.MIGRATION_6_7.migrate(db)
                db.execSQL("PRAGMA user_version = 7")
            } finally {
                helper.close()
            }
            val database = Room.databaseBuilder(context, BridgeDatabase::class.java, databaseName)
                .addMigrations(BridgeDatabase.MIGRATION_7_8, BridgeDatabase.MIGRATION_8_9)
                .build()
            try {
                val profile = database.localProfiles().find("User 1")
                assertNotNull(profile)
                assertEquals(176, profile!!.heightCm)
                assertEquals(null, profile.dateOfBirth)
                assertEquals(null, profile.biologicalSex)
                assertNotNull(database.measurements().findById("v4-measurement"))
            } finally {
                database.close()
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
    }

    private class VersionFourDatabase(context: Context, name: String) : SQLiteOpenHelper(context, name, null, 4) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `measurements` (`id` TEXT NOT NULL, `measurementUid` INTEGER, " +
                    "`measuredAtMillis` INTEGER NOT NULL, `timestampEstimated` INTEGER NOT NULL, " +
                    "`declaredUserCount` INTEGER, `scaleUserIds` TEXT NOT NULL, `sourceUserId` INTEGER, " +
                    "`profileAssignmentSource` TEXT, `attribution` INTEGER, `guest` INTEGER NOT NULL, " +
                    "`manualProfile` TEXT, `exportApproved` INTEGER NOT NULL, `weightKg` REAL, `fatMassKg` REAL, " +
                    "`bodyFatPercent` REAL, `bodyFatPercentDerived` INTEGER NOT NULL, `leanMassKg` REAL, " +
                    "`leanMassDerived` INTEGER NOT NULL, `muscleMassKg` REAL, `boneMassKg` REAL, `waterMassKg` REAL, " +
                    "`visceralFatIndex` REAL, `vascularAgeYears` REAL, `basalMetabolicKcalPerDay` REAL, " +
                    "`metabolicAgeYears` REAL, `heartRateBpm` REAL, `algorithm` INTEGER, `rawValues` TEXT NOT NULL, " +
                    "`exportStatus` TEXT NOT NULL, `exportError` TEXT, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_measurements_measurementUid_measuredAtMillis` ON `measurements` (`measurementUid`, `measuredAtMillis`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_measurements_exportStatus` ON `measurements` (`exportStatus`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `wpp_profile_mappings` (`sourceUserId` INTEGER NOT NULL, " +
                    "`localProfile` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, PRIMARY KEY(`sourceUserId`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `local_profiles` (`name` TEXT NOT NULL, `exportConsent` INTEGER NOT NULL DEFAULT 0, " +
                    "`autoExportEnabled` INTEGER NOT NULL DEFAULT 0, `archived` INTEGER NOT NULL DEFAULT 0, " +
                    "`heightCm` INTEGER DEFAULT NULL, `createdAtMillis` INTEGER NOT NULL, PRIMARY KEY(`name`))",
            )
            db.execSQL(
                "INSERT INTO measurements(id, measurementUid, measuredAtMillis, timestampEstimated, declaredUserCount, " +
                    "scaleUserIds, sourceUserId, profileAssignmentSource, attribution, guest, manualProfile, exportApproved, " +
                    "weightKg, bodyFatPercentDerived, leanMassDerived, rawValues, exportStatus) " +
                    "VALUES('v4-measurement', 9, 1700000000000, 0, 1, '1', 1, 'WPP_MAP', 0, 0, 'User 1', 1, " +
                    "80.0, 0, 0, '1:80000:-3', 'WYEKSPORTOWANO')",
            )
            db.execSQL("INSERT INTO wpp_profile_mappings(sourceUserId, localProfile, createdAtMillis) VALUES(1, 'User 1', 12000)")
            db.execSQL(
                "INSERT INTO local_profiles(name, exportConsent, autoExportEnabled, archived, heightCm, createdAtMillis) " +
                    "VALUES('User 1', 1, 1, 0, 176, 12345)",
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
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
