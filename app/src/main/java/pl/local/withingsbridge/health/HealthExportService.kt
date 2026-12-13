package pl.local.withingsbridge.health

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.local.withingsbridge.R
import pl.local.withingsbridge.ls
import pl.local.withingsbridge.data.BridgeDatabase
import pl.local.withingsbridge.data.Diagnostics
import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementRepository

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
) {
    val isClean: Boolean get() = errors == 0 && waitingForPermissions == 0 && !healthConnectUnavailable && !permissionsUnreadable
}

/**
 * The single export implementation used by both the manual button and the background worker.
 *
 * All runs are serialized by one process-wide [Mutex]. After the lock is taken every measurement is re-read from Room
 * and re-checked against [HealthExportPolicy.isEligible], so approval revoked or a status changed by another run since
 * the caller built its list is honoured; nothing unapproved is exported.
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

    suspend fun export(candidates: List<MeasurementEntity>): ExportOutcome = lock.withLock {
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
        var outcome = ExportOutcome(ineligible = ineligible)
        fresh.chunked(BATCH_SIZE).forEach { chunk ->
            outcome = outcome.plus(exportChunk(chunk, granted))
        }
        outcome
    }

    private suspend fun exportChunk(chunk: List<MeasurementEntity>, granted: Set<String>): ExportOutcome {
        val batch = try {
            bridge.exportBatch(chunk, granted)
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            diagnostics.add("Health Connect: batch write failed (${e.javaClass.simpleName}); retrying one by one.")
            null
        }
        var outcome = ExportOutcome()
        if (batch != null) {
            chunk.zip(batch).forEach { (measurement, result) -> outcome = outcome.plus(record(measurement, result)) }
            return outcome
        }
        chunk.forEach { measurement ->
            outcome = outcome.plus(
                try {
                    record(measurement, bridge.export(measurement, granted))
                } catch (_: SecurityException) {
                    repository.setExportStatus(measurement.id, ExportStatus.ERROR, context.ls(R.string.hc_err_no_permission))
                    ExportOutcome(errors = 1)
                } catch (e: Exception) {
                    repository.setExportStatus(measurement.id, ExportStatus.ERROR, context.ls(R.string.hc_err_rejected, e.javaClass.simpleName))
                    ExportOutcome(errors = 1)
                },
            )
        }
        return outcome
    }

    private suspend fun record(measurement: MeasurementEntity, result: HealthExportResult): ExportOutcome {
        val disposition = HealthExportPolicy.disposition(result.insertedRecordCount, result.supportedRecordCount, result.missingPermissions)
        return when (disposition.status) {
            ExportStatus.EXPORTED -> {
                repository.setExportStatus(measurement.id, ExportStatus.EXPORTED)
                ExportOutcome(exportedValues = result.insertedRecordCount, exportedMeasurements = 1)
            }
            ExportStatus.PENDING -> {
                repository.setExportStatus(
                    measurement.id,
                    ExportStatus.PENDING,
                    context.ls(R.string.hc_err_missing_types, result.missingPermissions.size, result.insertedRecordCount, result.supportedRecordCount),
                )
                ExportOutcome(waitingForPermissions = 1, exportedValues = result.insertedRecordCount)
            }
            ExportStatus.UNSUPPORTED -> {
                repository.setExportStatus(measurement.id, ExportStatus.UNSUPPORTED)
                ExportOutcome(unsupported = 1)
            }
            else -> {
                repository.setExportStatus(measurement.id, ExportStatus.ERROR, context.ls(R.string.hc_err_not_confirmed))
                ExportOutcome(errors = 1)
            }
        }
    }

    private fun ExportOutcome.plus(other: ExportOutcome) = ExportOutcome(
        exportedValues = exportedValues + other.exportedValues,
        exportedMeasurements = exportedMeasurements + other.exportedMeasurements,
        errors = errors + other.errors,
        waitingForPermissions = waitingForPermissions + other.waitingForPermissions,
        unsupported = unsupported + other.unsupported,
        ineligible = ineligible + other.ineligible,
        healthConnectUnavailable = healthConnectUnavailable || other.healthConnectUnavailable,
        permissionsUnreadable = permissionsUnreadable || other.permissionsUnreadable,
    )

    private companion object {
        /** Process-wide: manual and background exports can never overlap. */
        val lock = Mutex()
        const val BATCH_SIZE = 25
    }
}
