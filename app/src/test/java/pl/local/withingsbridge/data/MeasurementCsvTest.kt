package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeasurementCsvTest {
    private fun sample(profile: String? = "Profile, \"A\"\nsecond line") = MeasurementExportRecord(
        measuredAtUtc = "2026-12-16T08:30:00Z",
        timestampEstimated = false,
        profile = profile,
        weightKg = 87.25,
        fatMassKg = 22.1,
        bodyFatPercent = 25.3,
        bodyFatPercentSource = "scale",
        leanMassKg = 65.15,
        leanMassSource = "calculated",
        muscleMassKg = 60.2,
        boneMassKg = 3.1,
        waterMassKg = 44.8,
        bmi = 28.49,
        bmiSource = "calculated",
        visceralFatIndex = 8.0,
        vascularAgeYears = 34.0,
        bmrKcalPerDay = 1760.0,
        metabolicAgeYears = 35.0,
        heartRateBpm = 62.0,
    )

    @Test
    fun csvUsesAllowListedFieldsAndInvariantDecimalNumbers() {
        val csv = MeasurementCsv.encode(listOf(sample()))

        assertTrue(csv.startsWith("\"measured_at_utc\",\"timestamp_estimated\",\"profile\","))
        assertTrue(csv.contains("\"87.25\""))
        assertTrue(csv.contains("\"25.3\",\"scale\",\"65.15\",\"calculated\""))
        assertTrue(csv.contains("\"Profile, \"\"A\"\"\nsecond line\""))
        assertFalse(csv.contains("source_user_id"))
        assertFalse(csv.contains("health_connect_status"))
        assertFalse(csv.contains("guest"))
        assertFalse(csv.contains("rawValues"))
        assertFalse(csv.contains("measurementUid"))
        assertFalse(csv.contains("exportStatus"))
        assertFalse(csv.contains("KL"))
    }

    @Test
    fun csvRoundTripsQuotedMultilineProfileAndEveryPortableMetric() {
        val original = sample()
        val decoded = MeasurementCsv.decode(MeasurementCsv.encode(listOf(original)))

        assertEquals(listOf(original), decoded)
    }

    @Test
    fun csvRejectsUnrecognizedHeadersAndInvalidTimestamps() {
        val unknown = "\\"date\\",\\"weight\\"\\n"
        assertTrue(runCatching { MeasurementCsv.decode(unknown) }.isFailure)

        val invalidTimestamp = "\\"measured_at_utc\\",\\"timestamp_estimated\\",\\"profile\\"\\n\\"not-a-date\\",\\"false\\",\\"Mati\\"\\n"
        assertTrue(runCatching { MeasurementCsv.decode(invalidTimestamp) }.isFailure)
    }

    @Test
    fun csvKeepsMissingValuesEmptyAndQuotesEveryCell() {
        val csv = MeasurementCsv.encode(listOf(sample(profile = null)))
        assertTrue(csv.contains("\"2026-12-16T08:30:00Z\",\"false\",\"\","))
        assertTrue(csv.lines().first().split(',').all { it.startsWith('"') && it.endsWith('"') })
    }

    @Test
    fun jsonIsVersionedAndPreservesSourceFlagsAndEscapedProfileNames() {
        val json = MeasurementJson.encode(listOf(sample()))

        assertTrue(json.contains("\"schema_version\": 1"))
        assertTrue(json.contains("\"data_type\": \"body_measurements\""))
        assertTrue(json.contains("\"weight_kg\": 87.25"))
        assertTrue(json.contains("\"body_fat_percent_source\": \"scale\""))
        assertTrue(json.contains("\"lean_mass_source\": \"calculated\""))
        assertTrue(json.contains("\"bmi_source\": \"calculated\""))
        assertTrue(json.contains("\"profile\": \"Profile, \\\"A\\\"\\nsecond line\""))
        assertTrue(json.contains("\"water_mass_kg\": 44.8"))
        assertTrue(json.trim().startsWith("{"))
        assertTrue(json.trim().endsWith("}"))
        assertFalse(json.contains("source_user_id"))
        assertFalse(json.contains("health_connect_status"))
        assertFalse(json.contains("\"guest\""))
        assertFalse(json.contains("rawValues"))
        assertFalse(json.contains("measurementUid"))
        assertFalse(json.contains("exportStatus"))
        assertFalse(json.contains("KL"))
    }

    @Test
    fun jsonUsesNullForMissingNumbersAndUnassignedProfiles() {
        val json = MeasurementJson.encode(
            listOf(MeasurementExportRecord("2026-12-16T08:30:00Z", true, null)),
        )
        assertTrue(json.contains("\"profile\": null"))
        assertTrue(json.contains("\"weight_kg\": null"))
        assertTrue(json.contains("\"timestamp_estimated\": true"))
    }
}
