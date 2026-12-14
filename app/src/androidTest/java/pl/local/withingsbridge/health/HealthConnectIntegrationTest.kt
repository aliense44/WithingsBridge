package pl.local.withingsbridge.health

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.deleteRecords
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.BoneMassRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Percentage
import androidx.health.connect.client.units.Power
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.BridgeDatabase
import pl.local.withingsbridge.data.MeasurementRepository
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.ProfileMappingStatus
import pl.local.withingsbridge.data.ProfileSaveStatus
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.ble.WppValue
import pl.local.withingsbridge.data.ProfileHeightChange
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class HealthConnectIntegrationTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun mapsAllEightSupportedMeasurementTypesWithStableClientIds() {
        val bridge = HealthConnectBridge(context)
        val records = bridge.buildRecords(sampleMeasurement(), heightChange = heightEvent()).map { it.record }

        assertEquals(8, records.size)
        assertEquals(
            setOf(
                WeightRecord::class,
                BodyFatRecord::class,
                LeanBodyMassRecord::class,
                BoneMassRecord::class,
                BodyWaterMassRecord::class,
                HeartRateRecord::class,
                BasalMetabolicRateRecord::class,
                HeightRecord::class,
            ),
            records.map { it::class }.toSet(),
        )
        assertEquals(8, records.map { it.metadata.clientRecordId }.toSet().size)
        assertTrue(records.all { !it.metadata.clientRecordId.isNullOrBlank() })
        assertEquals(
            records.map { it.metadata.clientRecordId },
            bridge.buildRecords(sampleMeasurement(), heightChange = heightEvent()).map { it.record.metadata.clientRecordId },
        )
    }

    @Test
    fun withoutAProfileHeightNoHeightRecordIsInvented() {
        val records = HealthConnectBridge(context).buildRecords(sampleMeasurement()).map { it.record }
        assertEquals(7, records.size)
        assertTrue(records.none { it is HeightRecord })
    }

    @Test
    fun heightRecordIsStablePerHistoryEventAcrossMeasurementsAndSurvivesRename() {
        val bridge = HealthConnectBridge(context)
        val event = heightEvent()
        val first = bridge.buildRecords(sampleMeasurement(), heightChange = event).map { it.record }.filterIsInstance<HeightRecord>().single()
        val second = bridge.buildRecords(sampleMeasurement().copy(id = "b".repeat(64)), heightChange = event)
            .map { it.record }.filterIsInstance<HeightRecord>().single()

        assertEquals(first.metadata.clientRecordId, second.metadata.clientRecordId)
        assertTrue(first.metadata.clientRecordId!!.startsWith("height_"))
        assertEquals(Instant.ofEpochMilli(event.effectiveFromMillis), first.time)

        // A genuinely different event is a different record even when the height value is identical.
        val restored = bridge.buildRecords(sampleMeasurement(), heightChange = heightEvent(effective = 1_700_000_500_000L, id = "restored-event"))
            .map { it.record }.filterIsInstance<HeightRecord>().single()
        assertTrue(restored.metadata.clientRecordId != first.metadata.clientRecordId)
        assertEquals(Instant.ofEpochMilli(1_700_000_500_000L), restored.time)

        // Renaming the profile keeps the event identity, so Health Connect is not given a duplicate record.
        val renamed = bridge.buildRecords(
            sampleMeasurement().copy(manualProfile = "Renamed"),
            heightChange = event.copy(profileName = "Renamed"),
        ).map { it.record }.filterIsInstance<HeightRecord>().single()
        assertEquals(first.metadata.clientRecordId, renamed.metadata.clientRecordId)
    }

    @Test
    fun restoringAnEarlierHeightCreatesDistinctRecordsForEveryHistoryEvent() {
        val bridge = HealthConnectBridge(context)
        val events = listOf(
            heightEvent(175, effective = 1_000, id = "first-175"),
            heightEvent(176, effective = 2_000, id = "middle-176"),
            heightEvent(175, effective = 3_000, id = "restored-175"),
        )
        val ids = events.map { event ->
            bridge.buildRecords(sampleMeasurement(), heightChange = event)
                .map { it.record }.filterIsInstance<HeightRecord>().single().metadata.clientRecordId
        }
        assertEquals(3, ids.toSet().size)
    }

    @Test
    fun derivedBodyFatAndLeanMassUseADistinctClientRecordIdSuffix() {
        val bridge = HealthConnectBridge(context)
        val direct = bridge.buildRecords(sampleMeasurement(), heightChange = heightEvent()).map { it.record }
        val derived = bridge.buildRecords(
            sampleMeasurement().copy(bodyFatPercentDerived = true, leanMassDerived = true),
            heightChange = heightEvent(),
        ).map { it.record }

        assertTrue(direct.filterIsInstance<BodyFatRecord>().single().metadata.clientRecordId!!.endsWith("_fat"))
        assertTrue(direct.filterIsInstance<LeanBodyMassRecord>().single().metadata.clientRecordId!!.endsWith("_lean"))
        assertTrue(derived.filterIsInstance<BodyFatRecord>().single().metadata.clientRecordId!!.endsWith("_fat_derived"))
        assertTrue(derived.filterIsInstance<LeanBodyMassRecord>().single().metadata.clientRecordId!!.endsWith("_lean_derived"))
        // One record per parameter: derived and direct never coexist for the same measurement.
        assertEquals(1, derived.count { it is BodyFatRecord })
        assertEquals(1, derived.count { it is LeanBodyMassRecord })
    }

    @Test
    fun oldExportedMeasurementCanBeBackfilledWithDerivedBodyFatAndHeight() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, BridgeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = MeasurementRepository(database)
            val dao = database.measurements()
            database.localProfiles().upsert(LocalProfile("User 1", exportConsent = true, heightCm = 180))
            database.localProfiles().insertHeightChange(
                ProfileHeightChange("User 1", 1_000L, 180, "baseline-event"),
            )
            val old = sampleMeasurement().copy(
                id = "old-exported",
                manualProfile = "User 1",
                exportApproved = true,
                bodyFatPercentDerived = true,
                leanMassDerived = true,
                exportStatus = ExportStatus.EXPORTED,
                exportMappingVersion = 1,
            )
            val alreadyBackfilled = old.copy(
                id = "already-backfilled",
                exportMappingVersion = ExportStatus.EXPORT_MAPPING_VERSION,
            )
            dao.insert(old)
            dao.insert(alreadyBackfilled)

            // The old row is skipped by every pending query, so the new records could never be added.
            assertTrue(repository.pendingForExport().isEmpty())
            assertEquals(1, repository.requeueHistoricalExports())

            val queued = dao.findById("old-exported")!!
            assertEquals(ExportStatus.PENDING, queued.exportStatus)
            assertEquals(listOf("old-exported"), repository.pendingForExport().map { it.id })
            assertEquals(ExportStatus.EXPORTED, dao.findById("already-backfilled")!!.exportStatus)

            val heightEvent = repository.resolveHeightEvents(listOf(queued)).getValue(queued.id)
            assertTrue(heightEvent != null)
            val prepared = HealthConnectBridge(context).buildRecords(queued, heightEvent).map { it.record }
            val bodyFat = prepared.filterIsInstance<BodyFatRecord>().single()
            assertTrue(bodyFat.metadata.clientRecordId!!.endsWith("_fat_derived"))
            assertEquals(1, prepared.count { it is HeightRecord })

            // Marking the export complete records the current mapping generation; a repeated backfill is a no-op.
            repository.markExported(queued.id)
            assertEquals(0, repository.requeueHistoricalExports())
            assertEquals(ExportStatus.EXPORTED, dao.findById("old-exported")!!.exportStatus)
            assertEquals(ExportStatus.EXPORT_MAPPING_VERSION, dao.findById("old-exported")!!.exportMappingVersion)
        } finally {
            database.close()
        }
    }

    @Test
    fun roomExportQueueRequiresProfileConsentAndNonGuestAndCanRetryErrors() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, BridgeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = database.measurements()
            database.localProfiles().upsert(LocalProfile("User 1", exportConsent = true))
            val unassigned = sampleMeasurement().copy(id = "unassigned", manualProfile = null, exportApproved = true)
            val noConsent = sampleMeasurement().copy(id = "no-consent", exportApproved = false)
            val guest = sampleMeasurement().copy(id = "guest", guest = true, attribution = 1)
            val eligible = sampleMeasurement().copy(id = "eligible", exportApproved = true, exportStatus = "OCZEKUJE")
            listOf(unassigned, noConsent, guest, eligible).forEach { dao.insert(it) }

            assertEquals(listOf("eligible"), dao.pendingForExport().map { it.id })
            dao.setExportStatus("eligible", "BŁĄD", "synthetic test failure")
            assertTrue(dao.pendingForExport().isEmpty())
            dao.retryFailedExports()
            assertEquals(listOf("eligible"), dao.pendingForExport().map { it.id })
            dao.setExportStatus("eligible", "WYEKSPORTOWANO", null)
            MeasurementRepository(database).assignProfiles(listOf("eligible"), "User 1", exportApproved = true)
            assertTrue(dao.pendingForExport().isEmpty())
            assertEquals("WYEKSPORTOWANO", dao.findById("eligible")?.exportStatus)
            MeasurementRepository(database).assignProfiles(listOf("eligible", "no-consent"), "User 1", exportApproved = null)
            assertTrue(dao.findById("eligible")!!.exportApproved)
            assertFalse(dao.findById("no-consent")!!.exportApproved)
            assertEquals("BRAK_ZGODY", dao.findById("no-consent")?.exportStatus)
        } finally {
            database.close()
        }
    }

    @Test
    fun fullResyncOfNineExistingAndTwoNewWppRowsKeepsAssignmentsAndExportStatus() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, BridgeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = MeasurementRepository(database)
            val dao = database.measurements()
            repository.mapSourceUser(50_569_271L, "User 1", applyToExisting = false)
            val original = (0 until 9).map { index -> wppRow(index, uid = index.toLong() + 1) }
            val first = repository.save(original)
            assertEquals(9, first.inserted)
            assertEquals(0, first.duplicates)

            val persisted = pl.local.withingsbridge.data.MeasurementMapper.toEntity(original.first())
            dao.setProfile(persisted.id, "User 1", exportApproved = true, status = "WYEKSPORTOWANO")

            val repeated = original.map { it.copy(uid = (it.uid ?: 0) + 100, userIds = listOf(50_569_271L, 77L)) } +
                listOf(wppRow(9, uid = 109), wppRow(10, uid = 110))
            val second = repository.save(repeated)

            assertEquals(11, second.received)
            assertEquals(2, second.inserted)
            assertEquals(9, second.duplicates)
            val afterResync = dao.findById(persisted.id)!!
            assertEquals("User 1", afterResync.manualProfile)
            assertEquals("WPP_MAP", afterResync.profileAssignmentSource)
            assertTrue(afterResync.exportApproved)
            assertEquals("WYEKSPORTOWANO", afterResync.exportStatus)
        } finally {
            database.close()
        }
    }

    @Test
    fun profileIdsAreUniqueMovesRequireConfirmationAndArchivingPreservesHistory() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, BridgeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = MeasurementRepository(database)
            val dao = database.measurements()
            assertEquals(ProfileSaveStatus.SAVED, repository.saveProfile(null, "User 1"))
            assertEquals(ProfileSaveStatus.SAVED, repository.saveProfile(null, "User 2"))
            assertEquals(ProfileMappingStatus.SAVED, repository.mapSourceUser(91L, "User 1", false).status)
            assertEquals(ProfileMappingStatus.MOVE_CONFIRMATION_REQUIRED, repository.mapSourceUser(91L, "User 2", false).status)
            assertEquals(ProfileMappingStatus.SAVED, repository.mapSourceUser(91L, "User 2", false, allowMove = true).status)
            assertEquals(listOf("User 2"), database.profileMappings().getAll().map { it.localProfile })

            dao.insert(sampleMeasurement().copy(
                id = "historical-user-two-row",
                sourceUserId = 91L,
                manualProfile = "User 2",
                profileAssignmentSource = "WPP_MAP",
                exportApproved = true,
                exportStatus = "WYEKSPORTOWANO",
            ))
            assertEquals(ProfileSaveStatus.SAVED, repository.saveProfile("User 2", "User 2"))
            assertTrue(repository.archiveProfile("User 2"))

            val historical = dao.findById("historical-user-two-row")!!
            assertEquals("User 2", historical.manualProfile)
            assertTrue(historical.exportApproved)
            assertEquals("WYEKSPORTOWANO", historical.exportStatus)
            assertTrue(database.profileMappings().getAll().isEmpty())
        } finally {
            database.close()
        }
    }

    @Test
    fun automaticQueueRequiresProfileConsentAutoOptInAndSingleMappedWppIdentity() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, BridgeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = MeasurementRepository(database)
            repository.mapSourceUser(50_569_271L, "User 1", applyToExisting = false)
            repository.setProfileExportOptions("User 1", consent = true, automatic = true)
            repository.save(listOf(wppRow(0, 1)))
            repository.save(listOf(
                WppMeasurement(2, 1, listOf(50_569_271L), attribution = 1, algorithm = 3, timestampSeconds = 1_800_000_100, values = listOf(WppValue(1, 87_600, -3))),
                WppMeasurement(3, 2, listOf(50_569_271L, 77L), attribution = 0, algorithm = 3, timestampSeconds = 1_800_000_101, values = listOf(WppValue(1, 87_500, -3))),
            ))

            val eligible = repository.pendingForAutomaticExport("User 1")
            assertEquals(1, eligible.size)
            assertEquals(50_569_271L, eligible.single().sourceUserId)
            assertTrue(eligible.single().exportApproved)
            repository.setProfileExportOptions("User 1", consent = false, automatic = null)
            assertTrue(repository.pendingForAutomaticExport("User 1").isEmpty())
        } finally {
            database.close()
        }
    }

    /** Real provider write-and-delete test; skipped when Health Connect or its weight grant is absent. */
    @Test
    fun insertsSyntheticWeightIntoRealHealthConnectAndRemovesThatTestRecord() = runBlocking {
        assumeTrue(HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE)
        val client = HealthConnectClient.getOrCreate(context)
        val permission = HealthPermission.getWritePermission(WeightRecord::class)
        assumeTrue(permission in client.permissionController.getGrantedPermissions())

        val clientRecordId = "withings-bridge-instrumented-${UUID.randomUUID()}"
        val now = Instant.now().minusSeconds(10)
        val record = WeightRecord(
            time = now,
            zoneOffset = ZoneOffset.UTC,
            weight = Mass.kilograms(123.456),
            metadata = Metadata.autoRecorded(
                device = Device(type = Device.TYPE_SCALE, manufacturer = "Withings Bridge Test", model = "Synthetic"),
                clientRecordId = clientRecordId,
                clientRecordVersion = 0,
            ),
        )
        var insertedIds: List<String> = emptyList()
        try {
            insertedIds = client.insertRecords(listOf(record)).recordIdsList
            assertEquals(1, insertedIds.size)
        } finally {
            if (insertedIds.isNotEmpty()) {
                client.deleteRecords<WeightRecord>(recordIdsList = insertedIds, clientRecordIdsList = emptyList())
            }
        }
    }

    private fun heightEvent(
        cm: Int = 180,
        effective: Long = 1_699_000_000_000L,
        id: String = "event-1",
        profile: String = "User 1",
    ) = ProfileHeightChange(profile, effective, cm, id)

    private fun sampleMeasurement() = MeasurementEntity(
        id = "a".repeat(64),
        measurementUid = 1,
        measuredAtMillis = 1_700_000_000_000L,
        timestampEstimated = false,
        validUserIdCount = 1,
        scaleUserIds = "1",
        sourceUserId = 1,
        profileAssignmentSource = "WPP_MAP",
        attribution = 0,
        guest = false,
        manualProfile = "User 1",
        exportApproved = false,
        weightKg = 72.5,
        fatMassKg = 14.5,
        bodyFatPercent = 20.0,
        bodyFatPercentDerived = false,
        leanMassKg = 58.0,
        leanMassDerived = false,
        muscleMassKg = 34.0,
        boneMassKg = 3.0,
        waterMassKg = 42.0,
        visceralFatIndex = 5.0,
        vascularAgeYears = 30.0,
        basalMetabolicKcalPerDay = 1_700.0,
        metabolicAgeYears = 31.0,
        heartRateBpm = 64.0,
        algorithm = 3,
        rawValues = "",
        exportStatus = "BRAK_ZGODY",
        exportError = null,
    )

    private fun wppRow(index: Int, uid: Long) = WppMeasurement(
        uid = uid,
        validUserIdCount = 1,
        userIds = listOf(50_569_271L),
        attribution = 0,
        algorithm = 3,
        timestampSeconds = 1_800_000_000L + index,
        values = listOf(WppValue(type = 1, rawValue = 87_700 - index, exponent = -3)),
    )
}
