package pl.local.withingsbridge.data

/** Presentation-only group. Source rows remain separate Room records with their own export status. */
internal data class MeasurementHistoryGroup(val records: List<MeasurementEntity>) {
    val key: String = records.map { it.id }.sorted().joinToString("_")
    val measuredAtMillis: Long = records.first().measuredAtMillis
    val primary: MeasurementEntity = records.firstOrNull { it.weightKg != null } ?: records.first()
    val isCombinedWeighIn: Boolean = records.size > 1
}

internal object MeasurementHistoryGrouper {
    fun group(records: List<MeasurementEntity>): List<MeasurementHistoryGroup> {
        val buckets = linkedMapOf<HistoryIdentity, MutableList<MeasurementEntity>>()
        val standalone = mutableListOf<MeasurementHistoryGroup>()

        records.forEach { record ->
            val sourceId = record.sourceUserId
            val identity = if (!record.timestampEstimated && !record.guest && sourceId != null) {
                HistoryIdentity(
                    time = record.measuredAtMillis,
                    sourceUserId = sourceId,
                    attribution = record.attribution,
                    profile = record.manualProfile,
                    assignmentSource = record.profileAssignmentSource,
                )
            } else null
            if (identity == null) standalone += MeasurementHistoryGroup(listOf(record))
            else buckets.getOrPut(identity, ::mutableListOf).add(record)
        }

        val grouped = buckets.values.flatMap { bucket ->
            val ordered = bucket.sortedBy { it.id }
            if (canCombine(ordered)) listOf(MeasurementHistoryGroup(ordered))
            else ordered.map { MeasurementHistoryGroup(listOf(it)) }
        }
        return (standalone + grouped).sortedByDescending { it.measuredAtMillis }
    }

    private fun canCombine(records: List<MeasurementEntity>): Boolean {
        if (records.size < 2) return false
        val weightRows = records.filter { it.weightKg != null }
        val heartRows = records.filter { it.heartRateBpm != null }
        if (weightRows.size != 1 || heartRows.size != 1 || weightRows.single() === heartRows.single()) return false

        val rawTypes = mutableSetOf<Int>()
        val displayTypes = mutableSetOf<String>()
        for (record in records) {
            val rowRawTypes = record.rawValues.split(';')
                .mapNotNull { item -> item.substringBefore(':').toIntOrNull() }
                .toSet()
            if (rowRawTypes.isEmpty() || rowRawTypes.any { it in rawTypes }) return false
            rawTypes += rowRawTypes

            val rowDisplayTypes = record.displayMetricTypes()
            if (rowDisplayTypes.isEmpty() || rowDisplayTypes.any { it in displayTypes }) return false
            displayTypes += rowDisplayTypes
        }
        return true
    }

    private fun MeasurementEntity.displayMetricTypes(): Set<String> = buildSet {
        if (weightKg != null) add("weight")
        if (fatMassKg != null) add("fat_mass")
        if (bodyFatPercent != null) add("body_fat")
        if (leanMassKg != null) add("lean_mass")
        if (muscleMassKg != null) add("muscle_mass")
        if (boneMassKg != null) add("bone_mass")
        if (waterMassKg != null) add("water_mass")
        if (visceralFatIndex != null) add("visceral_fat")
        if (vascularAgeYears != null) add("vascular_age")
        if (basalMetabolicKcalPerDay != null) add("bmr")
        if (metabolicAgeYears != null) add("metabolic_age")
        if (heartRateBpm != null) add("heart_rate")
    }

    private data class HistoryIdentity(
        val time: Long,
        val sourceUserId: Long,
        val attribution: Int?,
        val profile: String?,
        val assignmentSource: String?,
    )
}
