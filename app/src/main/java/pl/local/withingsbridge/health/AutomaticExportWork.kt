package pl.local.withingsbridge.health

import pl.local.withingsbridge.ls
import pl.local.withingsbridge.R
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.local.withingsbridge.data.BridgeDatabase
import pl.local.withingsbridge.data.Diagnostics
import pl.local.withingsbridge.data.MeasurementRepository
import pl.local.withingsbridge.ble.BackgroundBleTrace
import java.util.concurrent.TimeUnit

internal object AutomaticExportScheduler {
    fun scheduleEnabledProfiles(context: Context, correlationId: String? = null) {
        val app = context.applicationContext
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            try {
            val settings = AutomaticExportSettingsStore(app).read()
            if (!settings.enabled) {
                correlationId?.let { BackgroundBleTrace.log(app, it, "BG_AUTO_EXPORT_RESULT", "status=not_requested; reason=automatic_export_disabled") }
                return@launch
            }
            val repository = MeasurementRepository(BridgeDatabase.get(app))
            var queued = 0
            repository.profilesForAutomaticExport().forEach { profile ->
                if (repository.pendingForAutomaticExport(profile.name).isEmpty()) return@forEach
                val delay = if (settings.policy == RepeatedWeighInPolicy.LATEST_IN_WINDOW) {
                    TimeUnit.MINUTES.toMillis(settings.windowMinutes.toLong())
                } else 0L
                val data = Data.Builder().putString(AutomaticExportWorker.KEY_PROFILE, profile.name)
                correlationId?.let { data.putString(AutomaticExportWorker.KEY_CORRELATION_ID, it) }
                val request = OneTimeWorkRequestBuilder<AutomaticExportWorker>()
                    .setInputData(data.build())
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .addTag(AutomaticExportWorker.TAG)
                    .build()
                WorkManager.getInstance(app).enqueueUniqueWork(
                    "withings-auto-export-${profile.name.lowercase()}",
                    // A delayed request restarts its quiet window; an immediate one queues behind a running export
                    // instead of cancelling it half-way.
                    if (delay > 0L) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE,
                    request,
                )
                queued++
            }
            correlationId?.let {
                BackgroundBleTrace.log(app, it, "BG_AUTO_EXPORT_RESULT", "status=${if (queued > 0) "queued" else "no_pending_profiles"}; workRequests=$queued")
            }
            } catch (e: Exception) {
                correlationId?.let {
                    BackgroundBleTrace.log(app, it, "BG_AUTO_EXPORT_RESULT", "status=schedule_failed; exception=${e.javaClass.simpleName}")
                }
            }
        }
    }
}

class AutomaticExportWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val correlationId = inputData.getString(KEY_CORRELATION_ID)
        fun trace(status: String) {
            correlationId?.let { BackgroundBleTrace.log(applicationContext, it, "BG_AUTO_EXPORT_RESULT", status) }
        }
        val settings = AutomaticExportSettingsStore(applicationContext).read()
        if (!settings.enabled) {
            trace("status=not_requested; reason=automatic_export_disabled")
            return@withContext Result.success()
        }
        val profile = inputData.getString(KEY_PROFILE) ?: run {
            trace("status=failed; reason=profile_missing")
            return@withContext Result.failure()
        }
        val database = BridgeDatabase.get(applicationContext)
        val repository = MeasurementRepository(database)
        val candidates = repository.pendingForAutomaticExport(profile)
        if (candidates.isEmpty()) {
            trace("status=no_pending_records")
            return@withContext Result.success()
        }

        val plan = AutomaticExportPolicy.plan(
            candidates,
            settings.policy,
            TimeUnit.MINUTES.toMillis(settings.windowMinutes.toLong()),
        )
        plan.recordsSkippedByPolicy.forEach { repository.markAutomaticallySkipped(it.id) }
        val exporter = HealthExportService(applicationContext)
        val outcome = exporter.export(plan.groupsToExport.flatten())
        val exportState = BackgroundExportState(applicationContext)
        if (outcome.healthConnectUnavailable) {
            exportState.recordError(applicationContext.ls(R.string.hc_auto_unavailable))
            trace("status=waiting; reason=health_connect_unavailable")
            return@withContext Result.success()
        }
        if (outcome.permissionsUnreadable) {
            exportState.recordError(applicationContext.ls(R.string.hc_auto_permissions_unreadable))
            trace("status=retry; reason=permission_read_failed")
            return@withContext Result.retry()
        }
        val completed = outcome.exportedValues
        val errors = outcome.errors
        val waiting = outcome.waitingForPermissions
        if (completed > 0) exportState.recordSuccess(completed)
        if (errors > 0 || waiting > 0) {
            exportState.recordError(
                when {
                    errors > 0 && waiting > 0 -> applicationContext.ls(R.string.hc_auto_partial, errors, waiting)
                    errors > 0 -> applicationContext.ls(R.string.hc_auto_failed, errors)
                    else -> applicationContext.ls(R.string.hc_auto_waiting, waiting)
                },
            )
        }
        Diagnostics(applicationContext).add(
            "Health Connect auto: profile_len=${profile.length}; saved=$completed; errors=$errors; no_HC_permission=$waiting; " +
                "skipped_by_rule=${plan.recordsSkippedByPolicy.size}; analyzed=${outcome.analyzedMeasurements}; " +
                "prepared=${outcome.recordsPrepared}; skipped_missing_permission=${outcome.recordsSkippedByPermission}; " +
                "missing_types=${outcome.missingPermissionTypes.sorted().joinToString(",").ifEmpty { "none" }}; " +
                "invalid_values=${outcome.invalidRecordTypes.sorted().joinToString(",").ifEmpty { "none" }}; " +
                "failure_reasons=${outcome.failureReasons.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value}" }.ifEmpty { "none" }}.",
        )
        trace("status=${if (errors == 0 && waiting == 0) "completed" else "partial"}; saved=$completed; errors=$errors; waitingPermissions=$waiting; policySkipped=${plan.recordsSkippedByPolicy.size}")
        Result.success()
    }

    companion object {
        const val KEY_PROFILE = "profile_name"
        const val KEY_CORRELATION_ID = "ble_correlation_id"
        const val TAG = "withings-auto-export"
    }
}

internal class BackgroundExportState(context: Context) {
    private val ctx = context.applicationContext
    private val prefs = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun recordSuccess(recordCount: Int) {
        prefs.edit()
            .putLong(KEY_LAST_SUCCESS, System.currentTimeMillis())
            .putString(KEY_LAST_EXPORT_SUMMARY, ctx.ls(R.string.hc_auto_saved, recordCount))
            .remove(KEY_LAST_ERROR)
            .apply()
    }

    fun recordError(message: String) { prefs.edit().putString(KEY_LAST_ERROR, message.take(240)).apply() }

    fun lastSuccessMillis(): Long? = prefs.getLong(KEY_LAST_SUCCESS, 0L).takeIf { it > 0L }
    fun lastError(): String? = prefs.getString(KEY_LAST_ERROR, null)
    fun lastExportSummary(): String? = prefs.getString(KEY_LAST_EXPORT_SUMMARY, null)

    private companion object {
        const val PREFERENCES = "background_export_state"
        const val KEY_LAST_SUCCESS = "last_success_at"
        const val KEY_LAST_ERROR = "last_error"
        const val KEY_LAST_EXPORT_SUMMARY = "last_export_summary"
    }
}
