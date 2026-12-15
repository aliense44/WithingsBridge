package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class MeasurementFormatTest {
    private val polish = Locale.forLanguageTag("pl-PL")
    private val english = Locale.US

    @Test
    fun physicalMeasurementsUseTwoDecimalsWithThePolishSeparator() {
        assertEquals("86,70", MeasurementFormat.decimal(86.7, locale = polish))
        assertEquals("21,60", MeasurementFormat.decimal(21.6, locale = polish))
        assertEquals("24,90", MeasurementFormat.decimal(24.9, locale = polish))
        assertEquals("20,10", MeasurementFormat.decimal(20.1, locale = polish))
    }

    @Test
    fun physicalMeasurementsUseTwoDecimalsWithTheEnglishSeparator() {
        assertEquals("86.70", MeasurementFormat.decimal(86.7, locale = english))
        assertEquals("20.10", MeasurementFormat.decimal(20.1, locale = english))
    }

    @Test
    fun precisionCanStayIntegralForCountsAndAges() {
        assertEquals("72", MeasurementFormat.decimal(72.4, digits = 0, locale = polish))
        assertEquals("73", MeasurementFormat.decimal(72.6, digits = 0, locale = polish))
    }

    @Test
    fun signedValuesKeepAnExplicitSign() {
        assertEquals("+0,55", MeasurementFormat.signed(0.55, locale = polish))
        assertEquals("-1,20", MeasurementFormat.signed(-1.2, locale = polish))
        assertEquals("+0.00", MeasurementFormat.signed(0.0, locale = english))
    }

    @Test
    fun missingAndNonFiniteValuesDoNotBecomeMisleadingZeroes() {
        assertNull(MeasurementFormat.decimalOrNull(null, locale = polish))
        assertNull(MeasurementFormat.decimalOrNull(Double.NaN, locale = polish))
        assertNull(MeasurementFormat.decimalOrNull(Double.POSITIVE_INFINITY, locale = polish))
        assertNull(MeasurementFormat.signedOrNull(null, locale = polish))
        assertEquals("0,00", MeasurementFormat.decimalOrNull(0.0, locale = polish))
    }

    @Test
    fun roundingHappensOnlyWhileFormatting() {
        val value = 86.6666666667
        assertEquals("86,67", MeasurementFormat.decimal(value, locale = polish))
        assertEquals(value, 86.6666666667, 0.0)
    }
}
