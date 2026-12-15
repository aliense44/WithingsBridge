package pl.local.withingsbridge.ui

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileDateFieldTest {
    @Test
    fun europeanFormatIsAlwaysDayDotMonthDotYear() {
        assertEquals("15.12.1990", ProfileDateFieldLogic.format(LocalDate.of(1990, 12, 15)))
        assertEquals("05.01.2024", ProfileDateFieldLogic.format(LocalDate.of(2024, 1, 5)))
    }

    @Test
    fun pickerFieldsKeepTheExactSelectedCalendarDate() {
        val selected = ProfileDateFieldLogic.fromPicker(year = 1990, monthZeroBased = 11, dayOfMonth = 15)

        assertEquals(LocalDate.of(1990, 12, 15), selected)
        assertEquals("1990-12-15", selected.toString())
        assertEquals("15.12.1990", ProfileDateFieldLogic.format(selected))
    }

    @Test
    fun storedIsoIsFormattedButInvalidStoredTextIsNeverShownAsIso() {
        assertEquals("15.12.1990", ProfileDateFieldLogic.displayValue("1990-12-15"))
        assertEquals("", ProfileDateFieldLogic.displayValue("1990-13-40"))
        assertEquals("", ProfileDateFieldLogic.displayValue(""))
    }

    @Test
    fun emptyAndPastDatesAreAllowedButFutureDatesAreNot() {
        val today = LocalDate.of(2026, 12, 15)

        assertTrue(ProfileDateFieldLogic.isSelectable("", today))
        assertTrue(ProfileDateFieldLogic.isSelectable("1990-12-15", today))
        assertFalse(ProfileDateFieldLogic.isSelectable("2026-12-16", today))
        assertFalse(ProfileDateFieldLogic.isSelectable("not-a-date", today))
    }
}
