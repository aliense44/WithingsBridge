package pl.local.withingsbridge.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MeasurementsDao {
    @Query("SELECT * FROM measurements ORDER BY measuredAtMillis DESC")
    fun observeAll(): Flow<List<MeasurementEntity>>

    @Query("SELECT * FROM measurements ORDER BY measuredAtMillis DESC")
    suspend fun getAll(): List<MeasurementEntity>

    /** Profile names still referenced by local history; used to keep restores from orphaning measurements. */
    @Query("SELECT DISTINCT manualProfile FROM measurements WHERE manualProfile IS NOT NULL AND trim(manualProfile) <> ''")
    suspend fun assignedProfileNames(): List<String>

    /** Rewrites case-only profile-name differences when a restored configuration supplies canonical spelling. */
    @Query("UPDATE measurements SET manualProfile = :newName WHERE manualProfile = :oldName COLLATE NOCASE")
    suspend fun renameManualProfileCaseInsensitive(oldName: String, newName: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replaceAll(rows: List<MeasurementEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(rows: List<MeasurementEntity>): List<Long>

    @Query("SELECT * FROM measurements ORDER BY measuredAtMillis DESC LIMIT 1")
    fun observeLatest(): Flow<MeasurementEntity?>

    @Query("SELECT COUNT(*) FROM measurements")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM measurements WHERE exportStatus = 'WYEKSPORTOWANO'")
    fun observeExportedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM measurements WHERE exportStatus = 'BŁĄD'")
    fun observeExportErrorCount(): Flow<Int>

    @Query("DELETE FROM measurements")
    suspend fun deleteAll()

    @Query("DELETE FROM measurements WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>): Int

    @Query("SELECT * FROM deleted_measurements WHERE id IN (:ids)")
    suspend fun deletedAmong(ids: List<String>): List<DeletedMeasurement>

    @Query("SELECT id FROM deleted_measurements")
    suspend fun deletedIds(): List<String>

    @Query("SELECT * FROM deleted_measurements ORDER BY deletedAtMillis")
    suspend fun getAllDeleted(): List<DeletedMeasurement>

    @Query("DELETE FROM deleted_measurements")
    suspend fun clearDeleted()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDeleted(rows: List<DeletedMeasurement>)

    @Query("SELECT DISTINCT sourceUserId FROM measurements WHERE sourceUserId IS NOT NULL ORDER BY sourceUserId")
    fun observeKnownSourceUserIds(): Flow<List<Long>>

    @Query("SELECT COUNT(*) FROM measurements m INNER JOIN local_profiles p ON p.name = m.manualProfile WHERE m.exportStatus = 'OCZEKUJE' AND m.manualProfile IS NOT NULL AND m.exportApproved = 1 AND m.guest = 0 AND p.exportConsent = 1 AND p.archived = 0")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT m.* FROM measurements m INNER JOIN local_profiles p ON p.name = m.manualProfile WHERE m.exportStatus = 'OCZEKUJE' AND m.manualProfile IS NOT NULL AND m.exportApproved = 1 AND m.guest = 0 AND p.exportConsent = 1 AND p.archived = 0 ORDER BY m.measuredAtMillis ASC")
    suspend fun pendingForExport(): List<MeasurementEntity>

    @Query("SELECT m.* FROM measurements m INNER JOIN local_profiles p ON p.name = m.manualProfile WHERE m.exportStatus = 'OCZEKUJE' AND m.manualProfile = :profile AND m.exportApproved = 1 AND m.guest = 0 AND m.sourceUserId IS NOT NULL AND m.timestampEstimated = 0 AND p.exportConsent = 1 AND p.autoExportEnabled = 1 AND p.archived = 0 ORDER BY m.measuredAtMillis ASC")
    suspend fun pendingForAutomaticExport(profile: String): List<MeasurementEntity>

    @Query("SELECT m.* FROM measurements m INNER JOIN local_profiles p ON p.name = m.manualProfile WHERE m.exportStatus IN ('OCZEKUJE', 'POMINIĘTO_AUTOMATYCZNIE') AND m.manualProfile IS NOT NULL AND m.exportApproved = 1 AND m.guest = 0 AND p.exportConsent = 1 AND p.archived = 0 ORDER BY m.measuredAtMillis ASC")
    suspend fun pendingForManualExportIncludingSkipped(): List<MeasurementEntity>

    @Query("SELECT * FROM measurements WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): MeasurementEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(measurement: MeasurementEntity): Long

    @Update
    suspend fun update(measurement: MeasurementEntity)

    @Query("UPDATE measurements SET profileAssignmentSource = CASE WHEN :profile IS NULL THEN NULL WHEN manualProfile = :profile AND profileAssignmentSource = 'WPP_MAP' THEN 'WPP_MAP' ELSE 'MANUAL' END, manualProfile = :profile, exportApproved = :exportApproved, exportStatus = :status, exportError = NULL WHERE id = :id")
    suspend fun setProfile(id: String, profile: String?, exportApproved: Boolean, status: String)

    @Query("UPDATE measurements SET manualProfile = :profile, profileAssignmentSource = 'WPP_MAP', exportApproved = 0, exportStatus = CASE WHEN exportStatus = 'NIEOBSŁUGIWANY' THEN 'NIEOBSŁUGIWANY' ELSE 'BRAK_ZGODY' END, exportError = NULL WHERE sourceUserId = :sourceUserId AND guest = 0 AND manualProfile IS NULL")
    suspend fun assignUnassignedToSourceUser(sourceUserId: Long, profile: String): Int

    @Query("UPDATE measurements SET exportStatus = :status, exportError = :error WHERE id = :id")
    suspend fun setExportStatus(id: String, status: String, error: String?)

    /** Records a complete export together with the mapping generation that produced it. */
    @Query("UPDATE measurements SET exportStatus = 'WYEKSPORTOWANO', exportError = NULL, exportMappingVersion = :version WHERE id = :id")
    suspend fun markExported(id: String, version: Int)

    /**
     * Requeues measurements exported by an older record mapping so an explicit user action can add newly supported
     * records. Stable Health Connect ids make the subsequent export an idempotent upsert, never a duplicate.
     */
    @Query("UPDATE measurements SET exportStatus = 'OCZEKUJE', exportError = NULL WHERE exportStatus = 'WYEKSPORTOWANO' AND exportMappingVersion < :version AND manualProfile IS NOT NULL AND exportApproved = 1 AND guest = 0 AND EXISTS (SELECT 1 FROM local_profiles p WHERE p.name = measurements.manualProfile AND p.exportConsent = 1 AND p.archived = 0)")
    suspend fun requeueHistoricalExports(version: Int): Int

    @Query("UPDATE measurements SET manualProfile = :newName WHERE manualProfile = :oldName")
    suspend fun renameManualProfile(oldName: String, newName: String)

    @Query("UPDATE measurements SET exportStatus = 'POMINIĘTO_AUTOMATYCZNIE', exportError = 'Pominięto zgodnie z polityką kolejnych ważeń.' WHERE id = :id AND exportStatus = 'OCZEKUJE'")
    suspend fun markAutomaticallySkipped(id: String)

    @Query("UPDATE measurements SET exportStatus = 'OCZEKUJE', exportError = NULL WHERE exportStatus = 'POMINIĘTO_AUTOMATYCZNIE' AND manualProfile IS NOT NULL AND exportApproved = 1 AND guest = 0")
    suspend fun requeueAutomaticallySkipped()

    @Query("UPDATE measurements SET exportStatus = 'OCZEKUJE', exportError = NULL WHERE exportStatus = 'BŁĄD' AND manualProfile IS NOT NULL AND exportApproved = 1 AND EXISTS (SELECT 1 FROM local_profiles p WHERE p.name = measurements.manualProfile AND p.exportConsent = 1 AND p.archived = 0)")
    suspend fun retryFailedExports()
}

@Dao
interface WppProfileMappingsDao {
    @Query("SELECT * FROM wpp_profile_mappings ORDER BY sourceUserId")
    fun observeAll(): Flow<List<WppProfileMapping>>

    @Query("SELECT * FROM wpp_profile_mappings ORDER BY sourceUserId")
    suspend fun getAll(): List<WppProfileMapping>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rows: List<WppProfileMapping>)

    @Query("DELETE FROM wpp_profile_mappings")
    suspend fun deleteAll()

    @Query("SELECT * FROM wpp_profile_mappings WHERE sourceUserId = :sourceUserId LIMIT 1")
    suspend fun find(sourceUserId: Long): WppProfileMapping?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(mapping: WppProfileMapping)

    @Query("UPDATE wpp_profile_mappings SET localProfile = :newName WHERE localProfile = :oldName")
    suspend fun renameProfile(oldName: String, newName: String)

    @Query("DELETE FROM wpp_profile_mappings WHERE localProfile = :name")
    suspend fun deleteForProfile(name: String)
}

@Dao
interface LocalProfilesDao {
    @Query("SELECT * FROM local_profiles ORDER BY archived, name COLLATE NOCASE")
    fun observeAll(): Flow<List<LocalProfile>>

    @Query("SELECT * FROM local_profiles WHERE archived = 0 ORDER BY name COLLATE NOCASE")
    fun observeActive(): Flow<List<LocalProfile>>

    @Query("SELECT * FROM local_profiles WHERE archived = 0 ORDER BY name COLLATE NOCASE")
    suspend fun getActive(): List<LocalProfile>

    @Query("SELECT * FROM local_profiles ORDER BY archived, name COLLATE NOCASE")
    suspend fun getAll(): List<LocalProfile>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rows: List<LocalProfile>)

    @Query("DELETE FROM local_profiles")
    suspend fun deleteAll()

    @Query("SELECT name FROM local_profiles")
    suspend fun getAllNames(): List<String>

    @Query("SELECT * FROM local_profiles WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun find(name: String): LocalProfile?

    @Query("SELECT * FROM local_profiles WHERE name = :name COLLATE NOCASE AND name <> :exceptName COLLATE NOCASE LIMIT 1")
    suspend fun findConflict(name: String, exceptName: String): LocalProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: LocalProfile)

    @Query("UPDATE local_profiles SET name = :newName WHERE name = :oldName")
    suspend fun rename(oldName: String, newName: String)

    @Query("UPDATE local_profiles SET archived = 1, autoExportEnabled = 0 WHERE name = :name")
    suspend fun archive(name: String)

    @Query("UPDATE local_profiles SET exportConsent = COALESCE(:consent, exportConsent), autoExportEnabled = COALESCE(:autoEnabled, autoExportEnabled) WHERE name = :name")
    suspend fun setExportOptions(name: String, consent: Boolean?, autoEnabled: Boolean?)

    @Query("UPDATE local_profiles SET heightCm = :heightCm WHERE name = :name AND archived = 0")
    suspend fun setHeight(name: String, heightCm: Int?): Int

    @Query("UPDATE local_profiles SET dateOfBirth = :dateOfBirth, biologicalSex = :biologicalSex WHERE name = :name AND archived = 0")
    suspend fun setDemographics(name: String, dateOfBirth: String?, biologicalSex: String?): Int

    @Query("SELECT * FROM profile_height_history ORDER BY profileName, effectiveFromMillis")
    fun observeHeightHistory(): Flow<List<ProfileHeightChange>>

    @Query("SELECT * FROM profile_height_history WHERE profileName = :profileName ORDER BY effectiveFromMillis")
    suspend fun heightHistoryFor(profileName: String): List<ProfileHeightChange>

    @Query("SELECT * FROM profile_height_history ORDER BY profileName, effectiveFromMillis")
    suspend fun getAllHeightHistory(): List<ProfileHeightChange>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHeightChanges(rows: List<ProfileHeightChange>)

    @Query("DELETE FROM profile_height_history")
    suspend fun deleteAllHeightHistory()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHeightChange(change: ProfileHeightChange)

    @Query("UPDATE profile_height_history SET profileName = :newName WHERE profileName = :oldName")
    suspend fun renameHeightHistory(oldName: String, newName: String)
}

@Database(
    entities = [MeasurementEntity::class, WppProfileMapping::class, LocalProfile::class, ProfileHeightChange::class, DeletedMeasurement::class],
    version = 9,
    exportSchema = true,
)
abstract class BridgeDatabase : RoomDatabase() {
    abstract fun measurements(): MeasurementsDao
    abstract fun profileMappings(): WppProfileMappingsDao
    abstract fun localProfiles(): LocalProfilesDao

    companion object {
        @Volatile private var instance: BridgeDatabase? = null

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE measurements ADD COLUMN sourceUserId INTEGER")
                db.execSQL("ALTER TABLE measurements ADD COLUMN profileAssignmentSource TEXT")
                // Existing records already contain the complete users array. A single valid ID is safe to backfill.
                db.execSQL("UPDATE measurements SET sourceUserId = CAST(substr(scaleUserIds, 1, instr(scaleUserIds || ',', ',') - 1) AS INTEGER) WHERE declaredUserCount = 1 AND guest = 0 AND scaleUserIds IS NOT NULL AND scaleUserIds <> '' AND instr(scaleUserIds || ',', ',') > 1")
                db.execSQL("UPDATE measurements SET profileAssignmentSource = 'MANUAL' WHERE manualProfile IS NOT NULL")
                db.execSQL("CREATE TABLE IF NOT EXISTS wpp_profile_mappings (sourceUserId INTEGER NOT NULL, localProfile TEXT NOT NULL, createdAtMillis INTEGER NOT NULL, PRIMARY KEY(sourceUserId))")
            }
        }

        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS local_profiles (" +
                        "name TEXT NOT NULL PRIMARY KEY, " +
                        "exportConsent INTEGER NOT NULL DEFAULT 0, " +
                        "autoExportEnabled INTEGER NOT NULL DEFAULT 0, " +
                        "archived INTEGER NOT NULL DEFAULT 0, " +
                        "createdAtMillis INTEGER NOT NULL)"
                )
                val createdAt = System.currentTimeMillis()
                db.execSQL(
                    "INSERT OR IGNORE INTO local_profiles(name, exportConsent, autoExportEnabled, archived, createdAtMillis) " +
                        "SELECT localProfile, 0, 0, 0, $createdAt FROM wpp_profile_mappings " +
                        "WHERE trim(localProfile) <> '' UNION SELECT manualProfile, 0, 0, 0, $createdAt " +
                        "FROM measurements WHERE manualProfile IS NOT NULL AND trim(manualProfile) <> ''"
                )
            }
        }

        /** Optional profile height is only used for local BMI calculations; existing records are untouched. */
        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_profiles ADD COLUMN heightCm INTEGER DEFAULT NULL")
            }
        }

        /**
         * Height history lets a historical measurement keep the height that applied when it was taken. Existing
         * profiles get one entry at their creation time, so their current behaviour and BMI values do not change.
         */
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS profile_height_history (" +
                        "profileName TEXT NOT NULL, " +
                        "effectiveFromMillis INTEGER NOT NULL, " +
                        "heightCm INTEGER, " +
                        "PRIMARY KEY(profileName, effectiveFromMillis))"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO profile_height_history(profileName, effectiveFromMillis, heightCm) " +
                        "SELECT name, createdAtMillis, heightCm FROM local_profiles WHERE heightCm IS NOT NULL"
                )
            }
        }

        /**
         * Adds the export mapping generation and a stable identity for each height-history event. Existing rows are
         * mapping generation 1: they were written before derived body fat, lean mass and height were supported.
         * Height events created by the previous schema get a random identity without changing their effective date;
         * no historical timestamp is invented.
         */
        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE measurements ADD COLUMN exportMappingVersion INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE profile_height_history ADD COLUMN eventId TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE profile_height_history SET eventId = lower(hex(randomblob(16))) WHERE eventId = ''")
            }
        }

        /**
         * Tombstones record measurements the user explicitly deleted. Existing measurements and profiles are copied
         * unchanged; the new table starts empty, so an upgrade never hides or removes any current row.
         */
        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS deleted_measurements (" +
                        "id TEXT NOT NULL PRIMARY KEY, " +
                        "deletedAtMillis INTEGER NOT NULL)"
                )
            }
        }

        /** Additive demographics columns; all existing profiles, measurements and height history stay untouched. */
        val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_profiles ADD COLUMN dateOfBirth TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE local_profiles ADD COLUMN biologicalSex TEXT DEFAULT NULL")
            }
        }

        /** Keeps the original WPP extension objects for measurement provenance and algorithm auditing. */
        val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE measurements ADD COLUMN wppDiagnostics TEXT NOT NULL DEFAULT ''")
            }
        }

        fun get(context: Context): BridgeDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, BridgeDatabase::class.java, "withings_bridge.db")
                .addMigrations(MIGRATION_1_2)
                .addMigrations(MIGRATION_2_3)
                .addMigrations(MIGRATION_3_4)
                .addMigrations(MIGRATION_4_5)
                .addMigrations(MIGRATION_5_6)
                .addMigrations(MIGRATION_6_7)
                .addMigrations(MIGRATION_7_8)
                .addMigrations(MIGRATION_8_9)
                .build().also { instance = it }
        }
    }
}
