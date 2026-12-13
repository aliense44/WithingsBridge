package pl.local.withingsbridge.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import pl.local.withingsbridge.ble.WppMeasurement
import pl.local.withingsbridge.health.HealthExportPolicy

data class SaveSummary(
    val received: Int,
    val inserted: Int,
    val duplicates: Int,
    val recordsWithSourceUserId: Int = 0,
    val guestRecords: Int = 0,
    val recordsWithoutUserId: Int = 0,
    val ambiguousUserRecords: Int = 0,
    val recordsMatchedToProfile: Int = 0,
    val existingRecordsKeptAssignment: Int = 0,
    val recordsWithAnyValidUserId: Int = 0,
    val distinctScaleUserIds: Int = 0,
    val recordsWithUnmappedSourceId: Int = 0,
)

internal object ProfileHeight {
    const val MIN_CM = 100
    const val MAX_CM = 250

    fun parse(text: String): Int? {
        val normalized = text.trim()
        if (normalized.isEmpty()) return null
        val value = normalized.toIntOrNull() ?: return null
        return value.takeIf { it in MIN_CM..MAX_CM }
    }
}

internal enum class ProfileMappingStatus { SAVED, MOVE_CONFIRMATION_REQUIRED, PROFILE_ARCHIVED }
internal data class ProfileMappingResult(val status: ProfileMappingStatus, val existingRecordsUpdated: Int = 0)
internal enum class ProfileSaveStatus { SAVED, NAME_ALREADY_EXISTS, PROFILE_NOT_FOUND, INVALID_NAME }

internal class MeasurementRepository(private val database: BridgeDatabase) {
    private val dao = database.measurements()
    private val mappingsDao = database.profileMappings()
    private val profilesDao = database.localProfiles()
    val measurements: Flow<List<MeasurementEntity>> = dao.observeAll()
    val latest: Flow<MeasurementEntity?> = dao.observeLatest()
    val count: Flow<Int> = dao.observeCount()
    val pendingCount: Flow<Int> = dao.observePendingCount()
    val exportedCount: Flow<Int> = dao.observeExportedCount()
    val exportErrorCount: Flow<Int> = dao.observeExportErrorCount()
    val knownSourceUserIds: Flow<List<Long>> = dao.observeKnownSourceUserIds()
    val profileMappings: Flow<List<WppProfileMapping>> = mappingsDao.observeAll()
    val profiles: Flow<List<LocalProfile>> = profilesDao.observeAll()
    val activeProfiles: Flow<List<LocalProfile>> = profilesDao.observeActive()

    suspend fun save(records: List<WppMeasurement>): SaveSummary = database.withTransaction {
        var inserted = 0
        var duplicates = 0
        var recordsWithSourceUserId = 0
        var guestRecords = 0
        var recordsWithoutUserId = 0
        var ambiguousUserRecords = 0
        var recordsMatchedToProfile = 0
        var existingRecordsKeptAssignment = 0
        var recordsWithAnyValidUserId = 0
        var recordsWithUnmappedSourceId = 0
        val distinctScaleUserIds = mutableSetOf<Long>()
        records.forEach { raw ->
            if (raw.validUserIds.isNotEmpty()) recordsWithAnyValidUserId++
            distinctScaleUserIds += raw.validUserIds
            if (raw.isGuest) guestRecords++
            else when {
                raw.sourceUserId != null -> recordsWithSourceUserId++
                raw.validUserIdCount != null && raw.validUserIdCount > 1 -> ambiguousUserRecords++
                else -> recordsWithoutUserId++
            }
            val baseCandidate = MeasurementMapper.toEntity(raw)
            val mappedProfile = baseCandidate.sourceUserId?.let { mappingsDao.find(it)?.localProfile }
            val profileConsent = mappedProfile?.let { profilesDao.find(it)?.takeUnless(LocalProfile::archived)?.exportConsent } ?: false
            if (WppProfileAssignment.unmatchedReason(baseCandidate, mappedProfile) == "unmapped_user_id") recordsWithUnmappedSourceId++
            val candidate = WppProfileAssignment.applyToNewRecord(baseCandidate, mappedProfile, profileConsent)

            // WPP uid is documented as unstable and different groups at one timestamp can be distinct data.
            // The semantic record hash deduplicates a retransmitted group without dropping sibling groups.
            val existing = dao.findById(candidate.id)
            if (existing != null) {
                val refreshed = WppProfileAssignment.refreshProtocolMetadata(existing, candidate)
                if (refreshed != existing) dao.update(refreshed)
                if (candidate.profileAssignmentSource == "WPP_MAP" && existing.manualProfile.isNullOrBlank()) {
                    existingRecordsKeptAssignment++
                }
                duplicates++
                return@forEach
            }
            if (dao.insert(candidate) == -1L) duplicates++ else {
                inserted++
                if (candidate.profileAssignmentSource == "WPP_MAP") recordsMatchedToProfile++
            }
        }
        SaveSummary(records.size, inserted, duplicates, recordsWithSourceUserId, guestRecords,
            recordsWithoutUserId, ambiguousUserRecords, recordsMatchedToProfile, existingRecordsKeptAssignment,
            recordsWithAnyValidUserId, distinctScaleUserIds.size, recordsWithUnmappedSourceId)
    }

    suspend fun mapSourceUser(
        sourceUserId: Long,
        profile: String,
        applyToExisting: Boolean,
        allowMove: Boolean = false,
    ): ProfileMappingResult = database.withTransaction {
        val normalized = profile.trim().takeIf(String::isNotEmpty)
            ?: return@withTransaction ProfileMappingResult(ProfileMappingStatus.PROFILE_ARCHIVED)
        var target = profilesDao.find(normalized)
        if (target == null) {
            target = LocalProfile(name = normalized)
            profilesDao.upsert(target)
        }
        if (target.archived) return@withTransaction ProfileMappingResult(ProfileMappingStatus.PROFILE_ARCHIVED)
        // Store the profile's own spelling: measurement joins compare names case-sensitively.
        val canonicalName = target.name
        val current = mappingsDao.find(sourceUserId)
        if (current != null && !current.localProfile.equals(normalized, ignoreCase = true) && !allowMove) {
            return@withTransaction ProfileMappingResult(ProfileMappingStatus.MOVE_CONFIRMATION_REQUIRED)
        }
        mappingsDao.upsert(WppProfileMapping(sourceUserId, canonicalName, System.currentTimeMillis()))
        val updated = if (applyToExisting) dao.assignUnassignedToSourceUser(sourceUserId, canonicalName) else 0
        ProfileMappingResult(ProfileMappingStatus.SAVED, updated)
    }

    suspend fun saveProfile(oldName: String?, name: String): ProfileSaveStatus = database.withTransaction {
        val normalized = name.trim().takeIf(String::isNotEmpty)
            ?: return@withTransaction ProfileSaveStatus.INVALID_NAME
        val old = oldName?.let { profilesDao.find(it) }
        if (oldName != null && old == null) return@withTransaction ProfileSaveStatus.PROFILE_NOT_FOUND
        if (old == null && profilesDao.find(normalized) != null) return@withTransaction ProfileSaveStatus.NAME_ALREADY_EXISTS
        if (old != null && !old.name.equals(normalized, ignoreCase = true) && profilesDao.findConflict(normalized, old.name) != null) {
            return@withTransaction ProfileSaveStatus.NAME_ALREADY_EXISTS
        }
        val target = old?.copy(name = normalized, archived = false) ?: LocalProfile(normalized)
        if (old != null && old.name != normalized) {
            profilesDao.rename(old.name, normalized)
            mappingsDao.renameProfile(old.name, normalized)
            dao.renameManualProfile(old.name, normalized)
        }
        profilesDao.upsert(target)
        ProfileSaveStatus.SAVED
    }

    suspend fun setProfileExportOptions(name: String, consent: Boolean?, automatic: Boolean?): Boolean = database.withTransaction {
        val profile = profilesDao.find(name) ?: return@withTransaction false
        if (profile.archived) return@withTransaction false
        profilesDao.setExportOptions(profile.name, consent, automatic)
        true
    }

    suspend fun setProfileHeight(name: String, heightCm: Int?): Boolean {
        if (heightCm != null && heightCm !in ProfileHeight.MIN_CM..ProfileHeight.MAX_CM) return false
        return profilesDao.setHeight(name, heightCm) == 1
    }

    suspend fun archiveProfile(name: String): Boolean = database.withTransaction {
        val profile = profilesDao.find(name) ?: return@withTransaction false
        if (profile.archived) return@withTransaction true
        profilesDao.archive(profile.name)
        mappingsDao.deleteForProfile(profile.name)
        // Existing measurement labels and export state are historical data and deliberately remain untouched.
        true
    }

    suspend fun profilesForAutomaticExport(): List<LocalProfile> = profilesDao.getActive()
        .filter { it.exportConsent && it.autoExportEnabled }

    suspend fun assignProfile(id: String, profile: String?, exportApproved: Boolean) {
        assignProfiles(listOf(id), profile, exportApproved)
    }

    suspend fun assignProfiles(ids: List<String>, profile: String?, exportApproved: Boolean?) = database.withTransaction {
        val normalized = ProfileNames.canonical(profile, profilesDao.getAllNames())
        ids.distinct().forEach { id ->
            val record = dao.findById(id) ?: return@forEach
            val approved = (exportApproved ?: record.exportApproved) && normalized != null && !record.guest
            if (record.manualProfile == normalized && record.exportApproved == approved) return@forEach
            val status = when {
                !MeasurementMapper.hasKnownHealthConnectValue(record) -> "NIEOBSŁUGIWANY"
                normalized == null -> "NIEPRZYPISANY"
                record.guest -> "BRAK_ZGODY"
                !approved -> "BRAK_ZGODY"
                else -> "OCZEKUJE"
            }
            dao.setProfile(id, normalized, approved, status)
        }
    }

    suspend fun setExportStatus(id: String, status: String, error: String? = null) = dao.setExportStatus(id, status, error)

    suspend fun findById(id: String): MeasurementEntity? = dao.findById(id)

    suspend fun pendingForExport(): List<MeasurementEntity> = dao.pendingForExport().filter(HealthExportPolicy::isEligible)

    suspend fun pendingForAutomaticExport(profile: String): List<MeasurementEntity> {
        val mappedIds = mappingsDao.getAll().filter { it.localProfile == profile }.map { it.sourceUserId }.toSet()
        // DAO rows are already constrained by per-profile consent, auto-export setting, and explicit record approval.
        return dao.pendingForAutomaticExport(profile).filter { row ->
            row.sourceUserId != null && row.validUserIdCount == 1 && row.profileAssignmentSource == "WPP_MAP" &&
                row.sourceUserId in mappedIds
        }.filter(HealthExportPolicy::isEligible)
    }

    suspend fun pendingForManualExportIncludingSkipped(): List<MeasurementEntity> =
        dao.pendingForManualExportIncludingSkipped().filter(HealthExportPolicy::isEligible)

    suspend fun markAutomaticallySkipped(id: String) = dao.markAutomaticallySkipped(id)

    suspend fun requeueAutomaticallySkipped() = dao.requeueAutomaticallySkipped()

    suspend fun retryFailedExports() = dao.retryFailedExports()

    suspend fun deleteLocalHistory() = dao.deleteAll()
}
