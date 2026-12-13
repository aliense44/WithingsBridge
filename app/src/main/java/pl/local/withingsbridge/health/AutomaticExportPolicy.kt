package pl.local.withingsbridge.health

import pl.local.withingsbridge.data.MeasurementEntity
import pl.local.withingsbridge.data.MeasurementHistoryGrouper

enum class RepeatedWeighInPolicy { EVERY_WEIGH_IN, LATEST_IN_WINDOW }

internal data class AutoExportPlan(
    val groupsToExport: List<List<MeasurementEntity>>,
    val recordsSkippedByPolicy: List<MeasurementEntity>,
)

/** Groups only unambiguous WPP rows, then chooses one weigh-in per contiguous time window. */
internal object AutomaticExportPolicy {
    fun plan(
        eligible: List<MeasurementEntity>,
        policy: RepeatedWeighInPolicy,
        windowMillis: Long,
    ): AutoExportPlan {
        val groupedRows = MeasurementHistoryGrouper.group(eligible)
            .map { it.records }
            .filter { records -> records.all(::isUnambiguousCandidate) }
        val identityCounts = groupedRows.groupingBy { records ->
            Triple(records.first().measuredAtMillis, records.first().sourceUserId, records.first().manualProfile)
        }.eachCount()
        // If the presentation grouper could not resolve duplicate/overlapping source rows at the same instant,
        // leave all of them pending for a user decision instead of selecting one by ID or list order.
        val groups = groupedRows.filter { records ->
            identityCounts[Triple(records.first().measuredAtMillis, records.first().sourceUserId, records.first().manualProfile)] == 1
        }
        if (policy == RepeatedWeighInPolicy.EVERY_WEIGH_IN || windowMillis <= 0L) {
            return AutoExportPlan(groups, emptyList())
        }

        val exportGroups = mutableListOf<List<MeasurementEntity>>()
        val skippedGroups = mutableListOf<List<MeasurementEntity>>()
        groups.groupBy { records -> records.first().sourceUserId to records.first().manualProfile }
            .values.forEach { profileGroups ->
                val ordered = profileGroups.sortedBy { it.first().measuredAtMillis }
                var cluster = mutableListOf<List<MeasurementEntity>>()
                fun finishCluster() {
                    if (cluster.isEmpty()) return
                    exportGroups.add(cluster.last())
                    cluster.dropLast(1).forEach { skippedGroups.add(it) }
                    cluster = mutableListOf()
                }
                ordered.forEach { group ->
                    val gap = cluster.lastOrNull()?.first()?.let { group.first().measuredAtMillis - it.measuredAtMillis }
                    if (gap != null && gap > windowMillis) finishCluster()
                    cluster.add(group)
                }
                finishCluster()
            }
        return AutoExportPlan(
            groupsToExport = exportGroups.sortedBy { it.first().measuredAtMillis },
            recordsSkippedByPolicy = skippedGroups.flatten(),
        )
    }

    private fun isUnambiguousCandidate(record: MeasurementEntity): Boolean =
        !record.guest && !record.timestampEstimated && record.sourceUserId != null &&
            record.validUserIdCount == 1 && record.profileAssignmentSource == "WPP_MAP" &&
            !record.manualProfile.isNullOrBlank() && record.exportApproved && record.exportStatus == "OCZEKUJE"
}
