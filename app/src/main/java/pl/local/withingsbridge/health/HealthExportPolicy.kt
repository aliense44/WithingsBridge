package pl.local.withingsbridge.health

import pl.local.withingsbridge.data.MeasurementEntity

/** Record paired with the specific Health Connect permission required to insert it. */
internal data class PermissionBoundRecord<T>(val permission: String, val record: T)

internal data class PermissionSelection<T>(
    val permitted: List<T>,
    val missingPermissions: Set<String>,
    val supportedRecordCount: Int,
)

internal data class ExportDisposition(val status: String, val complete: Boolean)

/** Selects each permitted type independently so one missing grant cannot suppress unrelated data. */
internal object HealthExportPolicy {
    fun isEligible(record: MeasurementEntity): Boolean =
        !record.guest && !record.manualProfile.isNullOrBlank() && record.exportApproved && record.exportStatus == ExportStatus.PENDING

    fun <T> select(records: List<PermissionBoundRecord<T>>, granted: Set<String>): PermissionSelection<T> {
        val permitted = records.filter { it.permission in granted }.map { it.record }
        val missing = records.asSequence().map { it.permission }.filterNot(granted::contains).toSet()
        return PermissionSelection(permitted, missing, records.size)
    }

    fun disposition(inserted: Int, supported: Int, missingPermissions: Set<String>): ExportDisposition = when {
        supported == 0 -> ExportDisposition(ExportStatus.UNSUPPORTED, complete = false)
        missingPermissions.isNotEmpty() -> ExportDisposition(ExportStatus.PENDING, complete = false)
        inserted == supported -> ExportDisposition(ExportStatus.EXPORTED, complete = true)
        else -> ExportDisposition(ExportStatus.ERROR, complete = false)
    }

    fun writeFailureDisposition() = ExportDisposition(ExportStatus.ERROR, complete = false)
}
