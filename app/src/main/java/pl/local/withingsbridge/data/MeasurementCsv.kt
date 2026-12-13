package pl.local.withingsbridge.data

import java.time.Instant

/** User-initiated CSV export of local measurements. KL, BLE payloads and WPP raw frames are excluded. */
internal object MeasurementCsv {
    private val columns = listOf(
        "measured_at", "timestamp_estimated", "profile", "source_user_id", "guest", "weight_kg", "fat_mass_kg",
        "body_fat_percent", "lean_mass_kg", "muscle_mass_kg", "bone_mass_kg", "water_mass_kg", "visceral_fat_index",
        "vascular_age_years", "bmr_kcal_per_day", "metabolic_age_years", "heart_rate_bpm", "health_connect_status",
    )

    fun encode(records: List<MeasurementEntity>): String = buildString {
        appendLine(columns.joinToString(",") { escapeCell(it) })
        records.forEach { row ->
            val fields = listOf(
                Instant.ofEpochMilli(row.measuredAtMillis).toString(), row.timestampEstimated.toString(), row.manualProfile.orEmpty(),
                row.sourceUserId?.toString().orEmpty(), row.guest.toString(), row.weightKg.csvNumber(), row.fatMassKg.csvNumber(),
                row.bodyFatPercent.csvNumber(), row.leanMassKg.csvNumber(), row.muscleMassKg.csvNumber(), row.boneMassKg.csvNumber(),
                row.waterMassKg.csvNumber(), row.visceralFatIndex.csvNumber(), row.vascularAgeYears.csvNumber(),
                row.basalMetabolicKcalPerDay.csvNumber(), row.metabolicAgeYears.csvNumber(), row.heartRateBpm.csvNumber(), row.exportStatus,
            )
            appendLine(fields.joinToString(",") { escapeCell(it) })
        }
    }

    internal fun escapeCell(value: String): String = "\"${value.replace("\"", "\"\"")}\""

    private fun Double?.csvNumber(): String = this?.toString().orEmpty()
}
