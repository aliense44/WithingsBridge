package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MeasurementCsvTest {
    @Test
    fun exportsQuotedHeaderAndExcludesSecrets() {
        val csv = MeasurementCsv.encode(emptyList())
        assertEquals("\"measured_at\",\"timestamp_estimated\",\"profile\",\"source_user_id\",\"guest\",\"weight_kg\",\"fat_mass_kg\",\"body_fat_percent\",\"lean_mass_kg\",\"muscle_mass_kg\",\"bone_mass_kg\",\"water_mass_kg\",\"visceral_fat_index\",\"vascular_age_years\",\"bmr_kcal_per_day\",\"metabolic_age_years\",\"heart_rate_bpm\",\"health_connect_status\"\n", csv)
        assertFalse(csv.contains("KL"))
        assertFalse(csv.contains("rawValues"))
    }

    @Test
    fun escapesCsvSeparatorsQuotesAndNewlines() {
        assertEquals("\"A, \"\"quoted\"\"\nname\"", MeasurementCsv.escapeCell("A, \"quoted\"\nname"))
    }
}
