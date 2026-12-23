package pl.local.withingsbridge.ui

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pl.local.withingsbridge.data.BridgeDatabase
import pl.local.withingsbridge.data.DeletedMeasurement
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.security.EncryptedBackupCodec
import pl.local.withingsbridge.security.LocalSecretStore
import java.nio.charset.StandardCharsets

internal data class PortableBackupExportSummary(
    val measurements: Int,
    val deletedMeasurementMarkers: Int,
    val profiles: Int,
    val includesKl: Boolean,
)

internal data class PortableBackupImportSummary(
    val measurementsAdded: Int,
    val measurementsInBackup: Int,
    val deletedMeasurementMarkers: Int,
    val configuration: ConfigurationImportSummary?,
    val klRestored: Boolean,
)

/**
 * Full-fidelity portable backup. The complete JSON payload (including the optional KL) is encrypted as
 * one authenticated AES-GCM envelope; plaintext is never written to the selected document.
 */
internal class PortableBackupStore(
    context: Context,
    private val database: BridgeDatabase,
    private val configurationBackup: ConfigurationBackupStore,
    private val secretStore: LocalSecretStore,
) {
    private val resolver = context.applicationContext.contentResolver

    suspend fun export(
        uri: Uri,
        password: CharArray,
        includeKl: Boolean,
    ): PortableBackupExportSummary = withContext(Dispatchers.IO) {
        try {
            val configuration = JSONObject(configurationBackup.export())
            val rows = database.measurements().getAll()
            val deleted = database.measurements().getAllDeleted()

            val payload = JSONObject()
                .put("backup_type", BACKUP_TYPE)
                .put("schema_version", SCHEMA_VERSION)
                .put("created_at_millis", System.currentTimeMillis())
                .put("configuration", configuration)
                .put("measurements", JSONObject()
                    .put("schema_version", MEASUREMENT_SCHEMA_VERSION)
                    .put("records", JSONArray().apply { rows.forEach { put(it.toJson()) } })
                    .put("deleted_records", JSONArray().apply {
                        deleted.forEach { put(JSONObject()
                            .put("id", it.id)
                            .put("deleted_at_millis", it.deletedAtMillis)) }
                    }))

            var kl: CharArray? = null
            try {
                if (includeKl) {
                    kl = secretStore.read()
                    require(LocalSecretStore.isValidKl(kl)) { "The stored KL key is invalid." }
                    payload.put("kl", String(kl))
                }

                val clearBytes = payload.toString().toByteArray(StandardCharsets.UTF_8)
                try {
                    val passwordCopy = password.copyOf()
                    val encrypted = try {
                        EncryptedBackupCodec.encrypt(clearBytes, passwordCopy)
                    } finally {
                        passwordCopy.fill('\u0000')
                    }
                    try {
                        require(encrypted.size <= MAX_ENVELOPE_BYTES) { "Backup file is too large." }
                        resolver.openOutputStream(uri)?.use { output ->
                            output.write(encrypted)
                            output.flush()
                        } ?: error("Could not open the selected backup destination.")
                    } finally {
                        encrypted.fill(0)
                    }
                } finally {
                    clearBytes.fill(0)
                }
            } finally {
                kl?.fill('\u0000')
            }

            PortableBackupExportSummary(
                measurements = rows.size,
                deletedMeasurementMarkers = deleted.size,
                profiles = configuration.optJSONArray("profiles")?.length() ?: 0,
                includesKl = includeKl,
            )
        } finally {
            password.fill('\u0000')
        }
    }

    /**
     * All sections are fully parsed and validated before the first write. Room data is restored in one
     * transaction. Keystore is a separate system and therefore cannot participate in the Room transaction;
     * when KL restore is requested it is saved first and rolled back if the database transaction fails.
     */
    suspend fun import(
        uri: Uri,
        password: CharArray,
        mode: ConfigurationImportMode,
        restoreConfiguration: Boolean,
        restoreMeasurements: Boolean,
        restoreKl: Boolean,
    ): PortableBackupImportSummary = withContext(Dispatchers.IO) {
        var clearBytes: ByteArray? = null
        var importedKl: CharArray? = null
        try {
            val encrypted = resolver.openInputStream(uri)?.use { input ->
                input.readBounded(MAX_ENVELOPE_BYTES)
            } ?: error("Could not open the selected backup file.")
            val passwordCopy = password.copyOf()
            val decrypted = try {
                EncryptedBackupCodec.decrypt(encrypted, passwordCopy)
            } finally {
                passwordCopy.fill('\u0000')
                encrypted.fill(0)
            }
            clearBytes = decrypted

            val root = JSONObject(String(decrypted, StandardCharsets.UTF_8))
            require(root.requiredString("backup_type") == BACKUP_TYPE) { "This is not a Withings Bridge backup." }
            require(root.requiredInt("schema_version") == SCHEMA_VERSION) { "Unsupported backup version." }
            require(root.requiredLong("created_at_millis") > 0L) { "Invalid backup creation timestamp." }

            val configurationJson = root.optJSONObject("configuration")?.toString()
            val measurementSnapshot = root.optJSONObject("measurements")?.let(::parseMeasurements)
            require(configurationJson != null || measurementSnapshot != null) { "The backup contains no restorable data." }
            require(!restoreConfiguration || configurationJson != null) { "The backup does not contain configuration data." }
            require(!restoreMeasurements || measurementSnapshot != null) { "The backup does not contain measurement history." }

            if (restoreConfiguration) configurationBackup.validate(configurationJson!!)
            val selectedMeasurements = if (restoreMeasurements) measurementSnapshot else null

            if (restoreKl) {
                val keyText = root.optString("kl", "")
                require(keyText.isNotEmpty()) { "This backup does not contain a KL key." }
                importedKl = keyText.toCharArray()
                require(LocalSecretStore.isValidKl(importedKl!!)) { "The KL key in this backup is invalid." }
            }

            var previousKl: CharArray? = null
            var previousKlWasAbsent = false
            var klSaveAttempted = false
            var addedMeasurements = 0
            var configurationCommit: ConfigurationImportCommit? = null
            try {
                try {
                    if (importedKl != null) {
                        val before = secretStore.inspectOffMain()
                        when (before.stage) {
                            pl.local.withingsbridge.security.KlStoreStage.NOT_SAVED -> previousKlWasAbsent = true
                            pl.local.withingsbridge.security.KlStoreStage.VERIFIED -> previousKl = secretStore.read()
                            else -> error("The existing KL key cannot be safely replaced (" + before.stage + ").")
                        }
                        klSaveAttempted = true
                        val keyToSave = importedKl!!.copyOf()
                        val saveStatus = try {
                            secretStore.saveOffMain(keyToSave)
                        } finally {
                            keyToSave.fill('\u0000')
                        }
                        require(saveStatus.usable) { "Could not securely save the KL key (" + saveStatus.stage + ")." }
                    }

                    database.withTransaction {
                        configurationCommit = if (restoreConfiguration) {
                            configurationBackup.importBackupInTransaction(
                                configurationJson!!,
                                mode,
                                preserveReferencedProfiles = selectedMeasurements == null || mode == ConfigurationImportMode.MERGE,
                            )
                        } else null

                        selectedMeasurements?.let { snapshot ->
                            val dao = database.measurements()
                            if (mode == ConfigurationImportMode.RESTORE) {
                                dao.deleteAll()
                                dao.clearDeleted()
                                val suppressed = snapshot.deleted.map { it.id }.toSet()
                                val safeRows = snapshot.records.filterNot { it.id in suppressed }
                                val reconciledRows = ensureMeasurementProfileReferences(safeRows)
                                addedMeasurements = dao.replaceAll(reconciledRows).size
                                dao.insertDeleted(snapshot.deleted)
                            } else {
                                val existingTombstones = dao.deletedIds().toHashSet()
                                val incomingTombstones = snapshot.deleted.map { it.id }.toSet()
                                dao.insertDeleted(snapshot.deleted)
                                val suppressed = existingTombstones + incomingTombstones
                                val safeRows = snapshot.records.filterNot { it.id in suppressed }
                                val reconciledRows = ensureMeasurementProfileReferences(safeRows)
                                val insertedRows = dao.insertAllIgnore(reconciledRows)
                                if (incomingTombstones.isNotEmpty()) dao.deleteByIds(incomingTombstones.toList())
                                addedMeasurements = insertedRows.count { it != -1L }
                            }
                        }
                    }
                } catch (failure: Exception) {
                    if (klSaveAttempted) {
                        try {
                            when {
                                previousKl != null -> {
                                    val restore = previousKl!!.copyOf()
                                    val status = try { secretStore.saveOffMain(restore) } finally { restore.fill('\u0000') }
                                    require(status.usable) { "Could not restore the previous KL key." }
                                }
                                previousKlWasAbsent -> secretStore.removeOffMain()
                            }
                        } catch (rollbackFailure: Exception) {
                            failure.addSuppressed(rollbackFailure)
                        }
                    }
                    throw failure
                }

                // This executes only after the outer Room transaction has committed successfully.
                configurationCommit?.applyPostCommit()
            } finally {
                previousKl?.fill('\u0000')
            }

            PortableBackupImportSummary(
                measurementsAdded = addedMeasurements,
                measurementsInBackup = selectedMeasurements?.records?.size ?: 0,
                deletedMeasurementMarkers = selectedMeasurements?.deleted?.size ?: 0,
                configuration = configurationCommit?.summary,
                klRestored = importedKl != null,
            )
        } finally {
            importedKl?.fill('\u0000')
            clearBytes?.fill(0)
            password.fill('\u0000')
        }
    }

    /**
     * Historical measurement rows may legitimately outlive their profile configuration. Keep their association
     * resolvable, but create any missing profile as archived and non-exportable rather than granting consent.
     */
    private suspend fun ensureMeasurementProfileReferences(
        rows: List<MeasurementEntity>,
    ): List<MeasurementEntity> {
        val profilesDao = database.localProfiles()
        val plan = BackupProfilePolicy.planMeasurementReferences(
            referencedNames = rows.map { it.manualProfile },
            existingProfiles = profilesDao.getAll(),
        )
        if (plan.profilesToCreate.isNotEmpty()) {
            profilesDao.upsertAll(plan.profilesToCreate)
        }
        return rows.map { row ->
            row.copy(manualProfile = plan.canonicalName(row.manualProfile))
        }
    }

    private fun parseMeasurements(root: JSONObject): MeasurementSnapshot {
        require(root.requiredInt("schema_version") == MEASUREMENT_SCHEMA_VERSION) {
            "Unsupported measurement backup version."
        }
        val rows = root.getJSONArray("records").objects().map(::parseMeasurement)
        require(rows.size <= MAX_MEASUREMENTS) { "The backup contains too many measurements." }
        require(rows.map { it.id }.distinct().size == rows.size) { "The backup contains duplicate measurement IDs." }

        val deleted = root.getJSONArray("deleted_records").objects().map { row ->
            val id = row.requiredString("id")
            require(id.isNotBlank() && id.length <= MAX_ID_LENGTH) { "Invalid deleted measurement marker." }
            DeletedMeasurement(id, row.requiredLong("deleted_at_millis").also {
                require(it > 0L) { "Invalid deleted measurement timestamp." }
            })
        }
        require(deleted.map { it.id }.distinct().size == deleted.size) {
            "The backup contains duplicate deleted measurement markers."
        }
        require(rows.none { measurement -> deleted.any { marker -> marker.id == measurement.id } }) {
            "A measurement cannot be both present and marked as deleted in the same backup."
        }
        return MeasurementSnapshot(rows, deleted)
    }

    private fun parseMeasurement(row: JSONObject): MeasurementEntity {
        fun number(key: String): Double? = row.nullableDouble(key).also {
            require(it == null || it.isFinite()) { "Invalid numeric value in measurement backup." }
        }

        val id = row.requiredString("id")
        require(id.isNotBlank() && id.length <= MAX_ID_LENGTH) { "Invalid measurement ID in backup." }
        val measuredAt = row.requiredLong("measured_at_millis")
        require(measuredAt > 0L) { "Invalid measurement timestamp in backup." }
        val userCount = row.nullableInt("valid_user_id_count")
        require(userCount == null || userCount >= 0) { "Invalid user count in measurement backup." }
        val sourceUserId = row.nullableLong("source_user_id")
        require(sourceUserId == null || sourceUserId > 0L) { "Invalid source user ID in measurement backup." }
        val exportMappingVersion = row.requiredInt("export_mapping_version")
        require(exportMappingVersion >= 1) { "Invalid export mapping version in backup." }

        return MeasurementEntity(
            id = id,
            measurementUid = row.nullableLong("measurement_uid"),
            measuredAtMillis = measuredAt,
            timestampEstimated = row.requiredBoolean("timestamp_estimated"),
            validUserIdCount = userCount,
            scaleUserIds = row.requiredString("scale_user_ids").also { require(it.length <= 2_000) },
            sourceUserId = sourceUserId,
            profileAssignmentSource = row.nullableString("profile_assignment_source"),
            attribution = row.nullableInt("attribution"),
            guest = row.requiredBoolean("guest"),
            manualProfile = row.nullableString("manual_profile")?.trim()?.also {
                require(it.isNotEmpty() && it.length <= 80) { "Invalid profile assignment in measurement backup." }
            },
            exportApproved = row.requiredBoolean("export_approved"),
            weightKg = number("weight_kg"),
            fatMassKg = number("fat_mass_kg"),
            bodyFatPercent = number("body_fat_percent"),
            bodyFatPercentDerived = row.requiredBoolean("body_fat_percent_derived"),
            leanMassKg = number("lean_mass_kg"),
            leanMassDerived = row.requiredBoolean("lean_mass_derived"),
            muscleMassKg = number("muscle_mass_kg"),
            boneMassKg = number("bone_mass_kg"),
            waterMassKg = number("water_mass_kg"),
            visceralFatIndex = number("visceral_fat_index"),
            vascularAgeYears = number("vascular_age_years"),
            basalMetabolicKcalPerDay = number("basal_metabolic_kcal_per_day"),
            metabolicAgeYears = number("metabolic_age_years"),
            heartRateBpm = number("heart_rate_bpm"),
            algorithm = row.nullableInt("algorithm"),
            rawValues = row.requiredString("raw_values").also { require(it.length <= MAX_RAW_FIELD_CHARS) },
            exportStatus = row.requiredString("export_status").also { require(it.isNotBlank() && it.length <= 100) },
            exportError = row.nullableString("export_error"),
            exportMappingVersion = exportMappingVersion,
            wppDiagnostics = row.requiredString("wpp_diagnostics").also { require(it.length <= MAX_RAW_FIELD_CHARS) },
        )
    }

    private fun MeasurementEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .putNullable("measurement_uid", measurementUid)
        .put("measured_at_millis", measuredAtMillis)
        .put("timestamp_estimated", timestampEstimated)
        .putNullable("valid_user_id_count", validUserIdCount)
        .put("scale_user_ids", scaleUserIds)
        .putNullable("source_user_id", sourceUserId)
        .putNullable("profile_assignment_source", profileAssignmentSource)
        .putNullable("attribution", attribution)
        .put("guest", guest)
        .putNullable("manual_profile", manualProfile)
        .put("export_approved", exportApproved)
        .putNullable("weight_kg", weightKg)
        .putNullable("fat_mass_kg", fatMassKg)
        .putNullable("body_fat_percent", bodyFatPercent)
        .put("body_fat_percent_derived", bodyFatPercentDerived)
        .putNullable("lean_mass_kg", leanMassKg)
        .put("lean_mass_derived", leanMassDerived)
        .putNullable("muscle_mass_kg", muscleMassKg)
        .putNullable("bone_mass_kg", boneMassKg)
        .putNullable("water_mass_kg", waterMassKg)
        .putNullable("visceral_fat_index", visceralFatIndex)
        .putNullable("vascular_age_years", vascularAgeYears)
        .putNullable("basal_metabolic_kcal_per_day", basalMetabolicKcalPerDay)
        .putNullable("metabolic_age_years", metabolicAgeYears)
        .putNullable("heart_rate_bpm", heartRateBpm)
        .putNullable("algorithm", algorithm)
        .put("raw_values", rawValues)
        .put("export_status", exportStatus)
        .putNullable("export_error", exportError)
        .put("export_mapping_version", exportMappingVersion)
        .put("wpp_diagnostics", wppDiagnostics)

    private fun JSONObject.putNullable(name: String, value: Any?): JSONObject =
        put(name, value ?: JSONObject.NULL)

    private fun JSONObject.requiredString(name: String): String =
        get(name) as? String ?: error("Invalid '$name' field in measurement backup.")

    private fun JSONObject.requiredBoolean(name: String): Boolean =
        get(name) as? Boolean ?: error("Invalid '$name' field in measurement backup.")

    private fun JSONObject.requiredLong(name: String): Long {
        val value = get(name) as? Number ?: error("Invalid '$name' field in measurement backup.")
        val doubleValue = value.toDouble()
        require(doubleValue.isFinite() && doubleValue >= Long.MIN_VALUE.toDouble() && doubleValue <= Long.MAX_VALUE.toDouble()) {
            "Invalid '$name' field in measurement backup."
        }
        val longValue = value.toLong()
        require(longValue.toDouble() == doubleValue) { "Invalid '$name' field in measurement backup." }
        return longValue
    }

    private fun JSONObject.requiredInt(name: String): Int {
        val value = get(name) as? Number ?: error("Invalid '$name' field in measurement backup.")
        val doubleValue = value.toDouble()
        require(doubleValue.isFinite() && doubleValue >= Int.MIN_VALUE.toDouble() && doubleValue <= Int.MAX_VALUE.toDouble()) {
            "Invalid '$name' field in measurement backup."
        }
        val intValue = value.toInt()
        require(intValue.toDouble() == doubleValue) { "Invalid '$name' field in measurement backup." }
        return intValue
    }

    private fun JSONObject.nullableString(name: String): String? {
        val value = get(name)
        if (value === JSONObject.NULL) return null
        return value as? String ?: error("Invalid '$name' field in measurement backup.")
    }

    private fun JSONObject.nullableLong(name: String): Long? {
        val value = get(name)
        if (value === JSONObject.NULL) return null
        val number = value as? Number ?: error("Invalid '$name' field in measurement backup.")
        val doubleValue = number.toDouble()
        require(doubleValue.isFinite() && doubleValue >= Long.MIN_VALUE.toDouble() && doubleValue <= Long.MAX_VALUE.toDouble()) {
            "Invalid '$name' field in measurement backup."
        }
        val longValue = number.toLong()
        require(longValue.toDouble() == doubleValue) { "Invalid '$name' field in measurement backup." }
        return longValue
    }

    private fun JSONObject.nullableInt(name: String): Int? {
        val value = get(name)
        if (value === JSONObject.NULL) return null
        val number = value as? Number ?: error("Invalid '$name' field in measurement backup.")
        val doubleValue = number.toDouble()
        require(doubleValue.isFinite() && doubleValue >= Int.MIN_VALUE.toDouble() && doubleValue <= Int.MAX_VALUE.toDouble()) {
            "Invalid '$name' field in measurement backup."
        }
        val intValue = number.toInt()
        require(intValue.toDouble() == doubleValue) { "Invalid '$name' field in measurement backup." }
        return intValue
    }

    private fun JSONObject.nullableDouble(name: String): Double? {
        val value = get(name)
        if (value === JSONObject.NULL) return null
        val doubleValue = (value as? Number)?.toDouble()
            ?: error("Invalid '$name' field in measurement backup.")
        require(doubleValue.isFinite()) { "Invalid '$name' field in measurement backup." }
        return doubleValue
    }

    private fun JSONArray.objects(): List<JSONObject> =
        (0 until length()).map { getJSONObject(it) }

    private fun java.io.InputStream.readBounded(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        try {
            while (true) {
                val count = read(buffer)
                if (count < 0) break
                require(output.size() + count <= limit) { "Backup file is too large." }
                output.write(buffer, 0, count)
            }
            return output.toByteArray()
        } finally {
            buffer.fill(0)
            output.close()
        }
    }

    private data class MeasurementSnapshot(
        val records: List<MeasurementEntity>,
        val deleted: List<DeletedMeasurement>,
    )

    private companion object {
        const val BACKUP_TYPE = "withings_bridge_portable_backup"
        const val SCHEMA_VERSION = 1
        const val MEASUREMENT_SCHEMA_VERSION = 1
        const val MAX_MEASUREMENTS = 500_000
        const val MAX_ID_LENGTH = 200
        const val MAX_RAW_FIELD_CHARS = 1_000_000
        const val MAX_ENVELOPE_BYTES = 32 * 1024 * 1024 + 128
    }
}
