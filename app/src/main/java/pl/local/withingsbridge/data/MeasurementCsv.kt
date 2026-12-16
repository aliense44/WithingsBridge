package pl.local.withingsbridge.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** Formats offered by the user-initiated measurement-data export. */
internal enum class MeasurementExportFormat(val mimeType: String, val extension: String) {
    CSV("text/csv", "csv"),
    JSON("application/json", "json"),
}

/**
 * Explicit allow-list for data shared outside the app.
 * Keep independent of Room entities so protocol identifiers, raw payloads and sync state cannot leak.
 */
internal data class MeasurementExportRecord(
    val measuredAtUtc: String,
    val timestampEstimated: Boolean,
    val profile: String?,
    val weightKg: Double? = null,
    val fatMassKg: Double? = null,
    val bodyFatPercent: Double? = null,
    val bodyFatPercentSource: String? = null,
    val leanMassKg: Double? = null,
    val leanMassSource: String? = null,
    val muscleMassKg: Double? = null,
    val boneMassKg: Double? = null,
    val waterMassKg: Double? = null,
    val bmi: Double? = null,
    val bmiSource: String? = null,
    val visceralFatIndex: Double? = null,
    val vascularAgeYears: Double? = null,
    val bmrKcalPerDay: Double? = null,
    val metabolicAgeYears: Double? = null,
    val heartRateBpm: Double? = null,
)

/** CSV output with fixed, locale-independent names and decimal notation. */
internal object MeasurementCsv {
    private val columns = listOf(
        "measured_at_utc", "timestamp_estimated", "profile", "weight_kg", "fat_mass_kg",
        "body_fat_percent", "body_fat_percent_source", "lean_mass_kg", "lean_mass_source",
        "muscle_mass_kg", "bone_mass_kg", "water_mass_kg", "bmi", "bmi_source",
        "visceral_fat_index", "vascular_age_years", "bmr_kcal_per_day", "metabolic_age_years", "heart_rate_bpm",
    )

    fun encode(records: List<MeasurementExportRecord>): String = buildString {
        appendLine(columns.joinToString(",") { escapeCell(it) })
        records.forEach { row ->
            val fields = listOf(
                row.measuredAtUtc,
                row.timestampEstimated.toString(),
                row.profile.orEmpty(),
                row.weightKg.csvNumber(),
                row.fatMassKg.csvNumber(),
                row.bodyFatPercent.csvNumber(),
                row.bodyFatPercentSource.orEmpty(),
                row.leanMassKg.csvNumber(),
                row.leanMassSource.orEmpty(),
                row.muscleMassKg.csvNumber(),
                row.boneMassKg.csvNumber(),
                row.waterMassKg.csvNumber(),
                row.bmi.csvNumber(),
                row.bmiSource.orEmpty(),
                row.visceralFatIndex.csvNumber(),
                row.vascularAgeYears.csvNumber(),
                row.bmrKcalPerDay.csvNumber(),
                row.metabolicAgeYears.csvNumber(),
                row.heartRateBpm.csvNumber(),
            )
            appendLine(fields.joinToString(",") { escapeCell(it) })
        }
    }


    /** Imports only the allow-listed columns emitted by [encode]; protocol IDs and Health Connect state are absent. */
    fun decode(content: String): List<MeasurementExportRecord> {
        require(content.length <= 20_000_000) { "Measurement file is too large." }
        val rows = parseCsv(content)
        require(rows.isNotEmpty()) { "CSV file is empty." }
        val header = rows.first()
        val required = setOf("measured_at_utc", "timestamp_estimated", "profile")
        require(header.toSet().containsAll(required)) { "Unrecognized measurement CSV format." }
        val indexes = header.withIndex().associate { it.value to it.index }
        fun cell(row: List<String>, name: String): String =
            row.getOrNull(indexes[name] ?: -1).orEmpty()
        fun number(row: List<String>, name: String): Double? =
            cell(row, name).takeIf(String::isNotBlank)?.toDoubleOrNull()?.takeIf(Double::isFinite)
        fun optional(row: List<String>, name: String): String? =
            cell(row, name).takeIf(String::isNotBlank)
        return rows.drop(1).filter { row -> row.any(String::isNotBlank) }.map { row ->
            val timestamp = cell(row, "measured_at_utc")
            Instant.parse(timestamp)
            val estimated = cell(row, "timestamp_estimated").toBooleanStrictOrNull()
                ?: error("Invalid timestamp_estimated value in CSV.")
            MeasurementExportRecord(
                measuredAtUtc = timestamp,
                timestampEstimated = estimated,
                profile = optional(row, "profile"),
                weightKg = number(row, "weight_kg"),
                fatMassKg = number(row, "fat_mass_kg"),
                bodyFatPercent = number(row, "body_fat_percent"),
                bodyFatPercentSource = optional(row, "body_fat_percent_source"),
                leanMassKg = number(row, "lean_mass_kg"),
                leanMassSource = optional(row, "lean_mass_source"),
                muscleMassKg = number(row, "muscle_mass_kg"),
                boneMassKg = number(row, "bone_mass_kg"),
                waterMassKg = number(row, "water_mass_kg"),
                bmi = number(row, "bmi"),
                bmiSource = optional(row, "bmi_source"),
                visceralFatIndex = number(row, "visceral_fat_index"),
                vascularAgeYears = number(row, "vascular_age_years"),
                bmrKcalPerDay = number(row, "bmr_kcal_per_day"),
                metabolicAgeYears = number(row, "metabolic_age_years"),
                heartRateBpm = number(row, "heart_rate_bpm"),
            )
        }
    }

    private fun parseCsv(content: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var index = 0
        while (index < content.length) {
            val char = content[index]
            if (quoted) {
                if (char == '"') {
                    if (index + 1 < content.length && content[index + 1] == '"') {
                        cell.append('"')
                        index++
                    } else quoted = false
                } else cell.append(char)
            } else {
                when (char) {
                    '"' -> quoted = true
                    ',' -> { row += cell.toString(); cell.setLength(0) }
                    '\n' -> {
                        row += cell.toString()
                        rows += row
                        row = mutableListOf()
                        cell.setLength(0)
                    }
                    '\r' -> Unit
                    else -> cell.append(char)
                }
            }
            index++
        }
        require(!quoted) { "CSV contains an unterminated quoted field." }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row += cell.toString()
            rows += row
        }
        return rows
    }

    internal fun escapeCell(value: String): String = "\"${value.replace("\"", "\"\"")}\""

    private fun Double?.csvNumber(): String = this?.takeIf { it.isFinite() }?.toString().orEmpty()
}

/** Versioned JSON output. Missing measurements stay null; all numeric values use JSON numbers. */
internal object MeasurementJson {
    private val units = listOf(
        "weight_kg" to "kg",
        "fat_mass_kg" to "kg",
        "body_fat_percent" to "%",
        "lean_mass_kg" to "kg",
        "muscle_mass_kg" to "kg",
        "bone_mass_kg" to "kg",
        "water_mass_kg" to "kg",
        "bmi" to "kg/m²",
        "visceral_fat_index" to "index",
        "vascular_age_years" to "years",
        "bmr_kcal_per_day" to "kcal/day",
        "metabolic_age_years" to "years",
        "heart_rate_bpm" to "bpm",
    )

    fun encode(records: List<MeasurementExportRecord>): String {
        val measurementObjects = records.joinToString(",\n") { row ->
            val fields = listOf(
                jsonField("measured_at_utc", row.measuredAtUtc.jsonQuoted()),
                jsonField("timestamp_estimated", row.timestampEstimated.toString()),
                jsonField("profile", row.profile.jsonValue()),
                jsonField("weight_kg", row.weightKg.jsonNumber()),
                jsonField("fat_mass_kg", row.fatMassKg.jsonNumber()),
                jsonField("body_fat_percent", row.bodyFatPercent.jsonNumber()),
                jsonField("body_fat_percent_source", row.bodyFatPercentSource.jsonValue()),
                jsonField("lean_mass_kg", row.leanMassKg.jsonNumber()),
                jsonField("lean_mass_source", row.leanMassSource.jsonValue()),
                jsonField("muscle_mass_kg", row.muscleMassKg.jsonNumber()),
                jsonField("bone_mass_kg", row.boneMassKg.jsonNumber()),
                jsonField("water_mass_kg", row.waterMassKg.jsonNumber()),
                jsonField("bmi", row.bmi.jsonNumber()),
                jsonField("bmi_source", row.bmiSource.jsonValue()),
                jsonField("visceral_fat_index", row.visceralFatIndex.jsonNumber()),
                jsonField("vascular_age_years", row.vascularAgeYears.jsonNumber()),
                jsonField("bmr_kcal_per_day", row.bmrKcalPerDay.jsonNumber()),
                jsonField("metabolic_age_years", row.metabolicAgeYears.jsonNumber()),
                jsonField("heart_rate_bpm", row.heartRateBpm.jsonNumber()),
            )
            "    {\n" + fields.joinToString(",\n") { "      $it" } + "\n    }"
        }
        val unitObject = units.joinToString(",\n") { (key, value) ->
            "    ${key.jsonQuoted()}: ${value.jsonQuoted()}"
        }
        return buildString {
            appendLine("{")
            appendLine("  \"schema_version\": 1,")
            appendLine("  \"data_type\": \"body_measurements\",")
            appendLine("  \"units\": {")
            appendLine(unitObject)
            appendLine("  },")
            appendLine("  \"measurements\": [")
            appendLine(measurementObjects)
            appendLine("  ]")
            appendLine("}")
        }
    }


    /** Reads schema version 1 JSON exports. Unknown or malformed files are rejected before database changes. */
    fun decode(content: String): List<MeasurementExportRecord> {
        require(content.length <= 20_000_000) { "Measurement file is too large." }
        val root = JSONObject(content)
        require(root.optInt("schema_version", -1) == 1) { "Unsupported measurement JSON version." }
        require(root.optString("data_type") == "body_measurements") { "This is not a measurement export." }
        val rows = root.getJSONArray("measurements")
        return (0 until rows.length()).map { index ->
            val row = rows.getJSONObject(index)
            val timestamp = row.getString("measured_at_utc")
            Instant.parse(timestamp)
            MeasurementExportRecord(
                measuredAtUtc = timestamp,
                timestampEstimated = row.getBoolean("timestamp_estimated"),
                profile = row.optNullableString("profile"),
                weightKg = row.optNullableDouble("weight_kg"),
                fatMassKg = row.optNullableDouble("fat_mass_kg"),
                bodyFatPercent = row.optNullableDouble("body_fat_percent"),
                bodyFatPercentSource = row.optNullableString("body_fat_percent_source"),
                leanMassKg = row.optNullableDouble("lean_mass_kg"),
                leanMassSource = row.optNullableString("lean_mass_source"),
                muscleMassKg = row.optNullableDouble("muscle_mass_kg"),
                boneMassKg = row.optNullableDouble("bone_mass_kg"),
                waterMassKg = row.optNullableDouble("water_mass_kg"),
                bmi = row.optNullableDouble("bmi"),
                bmiSource = row.optNullableString("bmi_source"),
                visceralFatIndex = row.optNullableDouble("visceral_fat_index"),
                vascularAgeYears = row.optNullableDouble("vascular_age_years"),
                bmrKcalPerDay = row.optNullableDouble("bmr_kcal_per_day"),
                metabolicAgeYears = row.optNullableDouble("metabolic_age_years"),
                heartRateBpm = row.optNullableDouble("heart_rate_bpm"),
            )
        }
    }

    private fun JSONObject.optNullableString(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf(String::isNotBlank)

    private fun JSONObject.optNullableDouble(key: String): Double? =
        if (isNull(key) || !has(key)) null else optDouble(key).takeIf(Double::isFinite)

    private fun jsonField(name: String, value: String): String = "${name.jsonQuoted()}: $value"
    private fun String?.jsonValue(): String = this?.jsonQuoted() ?: "null"
    private fun Double?.jsonNumber(): String = this?.takeIf { it.isFinite() }?.toString() ?: "null"

    private fun String.jsonQuoted(): String = buildString {
        append('"')
        this@jsonQuoted.forEach { char ->
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char.code < 0x20) append("\\u${char.code.toString(16).padStart(4, '0')}") else append(char)
            }
        }
        append('"')
    }
}
