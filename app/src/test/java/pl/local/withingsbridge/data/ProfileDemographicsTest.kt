package pl.local.withingsbridge.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileDemographicsTest {
    @Test
    fun dateOfBirthMustBeAPastIsoDate() {
        assertEquals(LocalDate.of(1990, 5, 2), ProfileAge.parseDateOfBirth("1990-05-02", LocalDate.of(2026, 12, 15)))
        assertNull(ProfileAge.parseDateOfBirth("02.05.1990", LocalDate.of(2026, 12, 15)))
        assertNull(ProfileAge.parseDateOfBirth("2027-01-01", LocalDate.of(2026, 12, 15)))
        assertNull(ProfileAge.parseDateOfBirth("", LocalDate.of(2026, 12, 15)))
    }

    @Test
    fun completedYearsUseTheMeasurementDateAndLocalCalendar() {
        val dob = LocalDate.of(1980, 6, 10)
        val zone = ZoneId.of("Europe/Warsaw")
        val beforeBirthday = java.time.ZonedDateTime.of(2024, 6, 9, 23, 0, 0, 0, zone).toInstant().toEpochMilli()
        val onBirthday = java.time.ZonedDateTime.of(2024, 6, 10, 0, 30, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(43, ProfileAge.completedYearsAt(dob, beforeBirthday, zone))
        assertEquals(44, ProfileAge.completedYearsAt(dob, onBirthday, zone))
        assertNull(ProfileAge.completedYearsAt(dob, java.time.ZonedDateTime.of(1979, 1, 1, 0, 0, 0, 0, zone).toInstant().toEpochMilli(), zone))
    }

    @Test
    fun leapDayBirthdayUsesFebruary28InANonLeapYear() {
        val zone = ZoneId.of("UTC")
        val dob = LocalDate.of(2000, 2, 29)
        val feb27 = java.time.ZonedDateTime.of(2023, 2, 27, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        val feb28 = java.time.ZonedDateTime.of(2023, 2, 28, 12, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(22, ProfileAge.completedYearsAt(dob, feb27, zone))
        assertEquals(23, ProfileAge.completedYearsAt(dob, feb28, zone))
    }

    @Test
    fun onlyFemaleAndMaleSexValuesAreAccepted() {
        assertEquals(BiologicalSex.FEMALE, BiologicalSex.fromStorage("female"))
        assertEquals(BiologicalSex.MALE, BiologicalSex.fromStorage(" MALE "))
        assertNull(BiologicalSex.fromStorage("other"))
        assertNull(BiologicalSex.fromStorage(null))
    }
}
