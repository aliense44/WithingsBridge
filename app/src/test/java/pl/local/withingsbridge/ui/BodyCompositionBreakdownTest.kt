package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BodyCompositionBreakdownTest {
    @Test
    fun wholeBodyBarContainsOnlyFatMuscleAndBoneWithoutWater() {
        val result = BodyCompositionBreakdownLogic.calculate(
            weightKg = 86.71,
            bodyFatPercent = 24.69,
            muscleMassKg = 62.04,
            boneMassKg = 3.25,
        )

        assertEquals(
            listOf(
                BodyCompositionComponent.FAT,
                BodyCompositionComponent.MUSCLE,
                BodyCompositionComponent.BONE,
            ),
            result!!.segments.map { it.component },
        )
        assertEquals(24.69, result.fatPercent, 0.0001)
        assertEquals(71.55, result.musclePercent, 0.02)
        assertEquals(3.75, result.bonePercent, 0.02)
        assertEquals(100.0, result.fatPercent + result.musclePercent + result.bonePercent, 0.05)
    }

    @Test
    fun boneSegmentUsesTheReportedBoneMassInsteadOfTheRemainder() {
        val result = BodyCompositionBreakdownLogic.calculate(
            weightKg = 100.0,
            bodyFatPercent = 20.0,
            muscleMassKg = 77.0,
            boneMassKg = 2.0,
        )

        assertEquals(2.0, result!!.bonePercent, 0.0001)
        assertEquals(99.0, result.fatPercent + result.musclePercent + result.bonePercent, 0.0001)
    }

    @Test
    fun missingOrInconsistentValuesHideTheCompositionBar() {
        assertNull(BodyCompositionBreakdownLogic.calculate(86.71, 24.69, 62.04, null))
        assertNull(BodyCompositionBreakdownLogic.calculate(86.71, 24.69, null, 3.25))
        assertNull(BodyCompositionBreakdownLogic.calculate(86.71, null, 62.04, 3.25))
        assertNull(BodyCompositionBreakdownLogic.calculate(null, 24.69, 62.04, 3.25))
        assertNull(BodyCompositionBreakdownLogic.calculate(0.0, 24.69, 62.04, 3.25))
        assertNull(BodyCompositionBreakdownLogic.calculate(60.0, 50.0, 40.0, 5.0))
        assertNull(BodyCompositionBreakdownLogic.calculate(100.0, 20.0, 40.0, 2.0))
        assertNull(BodyCompositionBreakdownLogic.calculate(60.0, -1.0, 20.0, 3.0))
        assertNull(BodyCompositionBreakdownLogic.calculate(60.0, 20.0, 61.0, 3.0))
        assertNull(BodyCompositionBreakdownLogic.calculate(60.0, 20.0, 20.0, 61.0))
    }
}
