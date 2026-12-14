package pl.local.withingsbridge.health

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.local.withingsbridge.R
import pl.local.withingsbridge.ls
import pl.local.withingsbridge.data.BridgeDatabase
import pl.local.withingsbridge.data.Diagnostics
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementMapper
import pl.local.withingsbridge.data.MeasurementRepository
import pl.local.withingsbridge.data.ProfileHeightChange

/** Result of one export run, independent of how it is presented (UI text or background state). */
internal data class ExportOutcome(
    val exportedValues: Int = 0,
    val exportedMeasurements: Int = 0,
    val errors: Int = 0,
    val waitingForPermissions: Int = 0,
    val unsupported: Int = 0,
    /** Measurements dropped because they were no longer eligible when the export lock was acquired. */
    val ineligible: Int = 0,
    val healthConnectUnavailable: Boolean = false,
    val permissionsUnreadable: Boolean = false,
    /** Candidate measurements inspected after re-reading them from the database. */
    val analyzedMeasurements: Int = 0,
    /** Distinct Health Connect parameters detected across the candidates, before permission filtering. */
    val parametersDetected: Int = 0,
    /** Records the mapper was able to build, including ones later skipped for a missing permission. */
    val recordsPrepared: Int = 0,
    /** Records not written because the matching Health Connect permission was not granted. */
    val recordsSkippedByPermission: Int = 0,
    /** Record types skipped for a missing permission, named without the Android permission prefix. */
    val missingPermissionTypes: Set<String> = emptySet(),
    /** Record types dropped because the value was not physically plausible. */
    val invalidRecordTypes: Set<String> = emptySet(),
    /** Failure categories (exception class names) seen while writing, so a repeated cause is visible. */
    val failureReasons: Map<String, Int> = emptyMap(),
    /** Record types checked by reading them back after a manual export; 0 when verification was not requested. */
    val readbackSampled: Int = 0,
    val readbackConfirmed: Int = 0,
    val readbackUnavailable: Boolean = false,
) {
    val isClean: Boolean get() = errors == 0 && waitingForPermissions == 0 && !healthConnectUnavailable && !permissionsUnreadable
}

/**
 * The single export implementation used by both the manual button and the background worker.
 *
 * All runs are serialized by one process-wide [Mutex]. After the lock is taken every measurement is re-read from Room
 * and re-checked against [HealthExportPolicy.isEligible], so approval revoked or a status changed by another run since
 * the caller built its list is honoured; nothing unapproved is exported.
 *
 * The height valid at each measurement's own timestamp is resolved before writing, so BMI-based derived values and
 * the exported height record use historical profile data rather than today's height.
 */
internal class HealthExportService(
    private val context: Context,
    private val bridge: HealthConnectBridge,
    private val repository: MeasurementRepository,
    private val diagnostics: Diagnostics,
) {
    constructor(context: Context) : this(
        context.applicationContext,
        HealthConnectBridge(context.applicationContext),
        MeasurementRepository(BridgeDatabase.get(context.applicationContext)),
        Diagnostics(context.applicationContext),
    )

    /**
     * @param verifyReadback when true, a bounded sample of the written records is read back from Health Connect and
     *   counted separately. This is a best-effort confirmation, not a replacement for [HealthConnectBridge.readBack]
     *   being reviewed by the user; inserts may not be indexed immediately.
     */
    suspend fun export(candidates: List<MeasurementEntity>, verifyReadback: Boolean = false): ExportOutcome = lock.withLock {
        if (candidates.isEmpty()) return@withLock ExportOutcome()
        if (bridge.sdkStatus != androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE) {
            return@withLock ExportOutcome(healthConnectUnavailable = true)
        }
        val fresh = candidates.mapNotNull { repository.findById(it.id) }.filter(HealthExportPolicy::isEligible)
        val ineligible = candidates.size - fresh.size
        if (fresh.isEmpty()) return@withLock ExportOutcome(ineligible = ineligible)
        val granted = try {
            bridge.grantedPermissions()
        } catch (e: Exception) {
            diagnostics.add("Health Connect: could not read the permissions (${e.javaClass.simpleName}); export deferred.")
            return@withLock ExportOutcome(permissionsUnreadable = true, ineligible = ineligible)
        }
        val heights = repository.resolveHeightEvents(fresh)
        var outcome = ExportOutcome(
            ineligible = ineligible,
            analyzedMeasurements = fresh.size,
            parametersDetected = fresh.flatMap { MeasurementMapper.healthConnectMetrics(it) }.distinct().size,
        )
        val exported = mutableListOf<MeasurementEntity>()
        fresh.chunked(BATCH_SIZE).forEach { chunk ->
            val result = exportChunk(chunk, granted, heights)
            outcome = outcome.plus(result.outcome)
            exported += result.exported
        }
        if (verifyReadback && exported.isNotEmpty()) {
            outcome = outcome.plus(verifySample(exported.take(READBACK_SAMPLE), granted, heights))
        }
        outcome
    }

    private data class ChunkResult(val outcome: ExportOutcome, val exported: List<MeasurementEntity>)

    private suspend fun exportChunk(
        chunk: List<MeasurementEntity>,
        granted: Set<String>,
        heights: Map<String, ProfileHeightChange?>,
    ): ChunkResult {
        val batch = try {
            bridge.exportBatch(chunk, granted, heights)
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            diagnostics.add("Health Connect: batch write failed (${e.javaClass.simpleName}); retrying one by one.")
            null
        }
        var outcome = ExportOutcome()
        val exported = mutableListOf<MeasurementEntity>()
        if (batch != null) {
            chunk.zip(batch).forEach { (measurement, result) ->
                outcome = outcome.plus(record(measurement, result))
                if (result.insertedRecordCount > 0) exported += measurement
            }
            return ChunkResult(outcome, exported)
        }
        chunk.forEach { measurement ->
            val single = try {
                record(measurement, bridge.export(measurement, granted, heights[measurement.id]))
            } catch (_: SecurityException) {
                repository.setExportStatus(measurement.id, ExportStatus.ERROR, context.ls(R.string.hc_err_no_permission))
                ExportOutcome(errors = 1, failureReasons = mapOf("SecurityException" to 1))
            } catch (e: Exception) {
                repository.setExportStatus(measurement.id, ExportStatus.ERROR, context.ls(R.string.hc_err_rejected, e.javaClass.simpleName))
                ExportOutcome(errors = 1, failureReasons = mapOf(e.javaClass.simpleName to 1))
            }
            outcome = outcome.plus(single)
            if (single.exportedValues > 0) exported += measurement
        }
        return ChunkResult(outcome, exported)
    }

    private suspend fun record(measurement: MeasurementEntity, result: HealthExportResult): ExportOutcome {
        val disposition = HealthExportPolicy.disposition(result.insertedRecordCount, result.supportedRecordCount, result.missingPermissions)
        val prepared = result.supportedRecordCount
        val skipped = (prepared - result.insertedRecordCount).coerceAtLeast(0)
        val base = ExportOutcome(
            recordsPrepared = prepared,
            recordsSkippedByPermission = if (result.missingPermissions.isEmpty()) 0 else skipped,
            missingPermissionTypes = result.missingPermissions.mapTo(mutableSetOf()) { permissionLabel(it) },
            invalidRecordTypes = result.invalidRecordTypes,
        )
        if (prepared == 0 && result.invalidRecordTypes.isNotEmpty()) {
            // Nothing valid could be built, so this is a data problem rather than an unsupported measurement.
            repository.setExportStatus(
                measurement.id,
                ExportStatus.ERROR,
                context.ls(R.string.hc_err_invalid_value, result.invalidRecordTypes.sorted().joinToString(", ")),
            )
            return base.copy(errors = 1, failureReasons = mapOf("InvalidValue" to 1))
        }
        return when (disposition.status) {
            ExportStatus.EXPORTED -> {
                repository.markExported(measurement.id)
                base.copy(exportedValues = result.insertedRecordCount, exportedMeasurements = 1)
            }
            ExportStatus.PENDING -> {
                repository.setExportStatus(
                    measurement.id,
                    ExportStatus.PENDING,
                    context.ls(R.string.hc_err_missing_types, result.missingPermissions.size, result.insertedRecordCount, result.supportedRecordCount),
                )
                base.copy(waitingForPermissions = 1, exportedValues = result.insertedRecordCount)
            }
            ExportStatus.UNSUPPORTED -> {
                repository.setExportStatus(measurement.id, ExportStatus.UNSUPPORTED)
                base.copy(unsupported = 1)
            }
            else -> {
                repository.setExportStatus(measurement.id, ExportStatus.ERROR, context.ls(R.string.hc_err_not_confirmed))
                base.copy(errors = 1, failureReasons = mapOf("UnconfirmedWrite" to 1))
            }
        }
    }

    /** Reads a small sample back. Counts each record type check separately; missing read permission is not confirmed. */
    private suspend fun verifySample(
        sample: List<MeasurementEntity>,
        granted: Set<String>,
        heights: Map<String, ProfileHeightChange?>,
    ): ExportOutcome {
        var sampled = 0
        var confirmed = 0
        var unavailable = false
        sample.forEach { measurement ->
            try {
                val result = bridge.readBack(measurement, granted, heights[measurement.id])
                sampled += result.byType.size
                confirmed += result.byType.values.count { it == "read confirmed" }
            } catch (_: SecurityException) {
                unavailable = true
            } catch (_: Exception) {
                unavailable = true
            }
        }
        return ExportOutcome(readbackSampled = sampled, readbackConfirmed = confirmed, readbackUnavailable = unavailable)
    }

    private fun permissionLabel(permission: String): String =
        permission.substringAfterLast('.').removePrefix("WRITE_").removePrefix("READ_")

    private fun ExportOutcome.plus(other: ExportOutcome) = ExportOutcome(
        exportedValues = exportedValues + other.exportedValues,
        exportedMeasurements = exportedMeasurements + other.exportedMeasurements,
        errors = errors + other.errors,
        waitingForPermissions = waitingForPermissions + other.waitingForPermissions,
        unsupported = unsupported + other.unsupported,
        ineligible = ineligible + other.ineligible,
        healthConnectUnavailable = healthConnectUnavailable || other.healthConnectUnavailable,
        permissionsUnreadable = permissionsUnreadable || other.permissionsUnreadable,
        analyzedMeasurements = maxOf(analyzedMeasurements, other.analyzedMeasurements),
        parametersDetected = maxOf(parametersDetected, other.parametersDetected),
        recordsPrepared = recordsPrepared + other.recordsPrepared,
        recordsSkippedByPermission = recordsSkippedByPermission + other.recordsSkippedByPermission,
        missingPermissionTypes = missingPermissionTypes + other.missingPermissionTypes,
        invalidRecordTypes = invalidRecordTypes + other.invalidRecordTypes,
        failureReasons = (failureReasons.keys + other.failureReasons.keys).associateWith {
            (failureReasons[it] ?: 0) + (other.failureReasons[it] ?: 0)
        },
        readbackSampled = readbackSampled + other.readbackSampled,
        readbackConfirmed = readbackConfirmed + other.readbackConfirmed,
        readbackUnavailable = readbackUnavailable || other.readbackUnavailable,
    )

    private companion object {
        /** Process-wide: manual and background exports can never overlap. */
        val lock = Mutex()
        const val BATCH_SIZE = 25

        /** Bounded so verification never turns one export into hundreds of Health Connect reads. */
        const val READBACK_SAMPLE = 10
    }
}
