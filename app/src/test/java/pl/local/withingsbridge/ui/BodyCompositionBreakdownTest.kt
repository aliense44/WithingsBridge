package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BodyCompositionBreakdownTest {
    @Test
    fun wholeBodyPercentagesComeOnlyFromReportedValues() {
        val result = BodyCompositionBreakdownLogic.calculate(
            weightKg = 79.18,
            bodyFatPercent = 16.80,
            muscleMassKg = 49.12,
        )

        assertEquals(16.80, result!!.fatPercent, 0.0001)
        assertEquals(62.04, result.musclePercent, 0.02)
        assertEquals(21.16, result.remainingPercent, 0.02)
        assertEquals(100.0, result.fatPercent + result.musclePercent + result.remainingPercent, 0.0001)
    }

    @Test
    fun missingOrInconsistentValuesHideTheDerivedBar() {
        assertNull(BodyCompositionBreakdownLogic.calculate(86.71, null, 62.04))
        assertNull(BodyCompositionBreakdownLogic.calculate(86.71, 16.80, null))
        assertNull(BodyCompositionBreakdownLogic.calculate(null, 16.80, 62.04))
        assertNull(BodyCompositionBreakdownLogic.calculate(0.0, 16.80, 62.04))
        assertNull(BodyCompositionBreakdownLogic.calculate(60.0, 50.0, 40.0))
        assertNull(BodyCompositionBreakdownLogic.calculate(60.0, -1.0, 20.0))
    }
}
