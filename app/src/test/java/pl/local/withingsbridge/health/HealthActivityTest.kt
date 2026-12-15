package pl.local.withingsbridge.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.data.LocalProfile

class HealthActivityTest {
    private val profiles = listOf(
        LocalProfile(name = "Mati"),
        LocalProfile(name = "Ania"),
        LocalProfile(name = "Archived", archived = true),
    )

    @Test
    fun permissionsAreOptionalAndHistoryIsOnlyNeededBeyondThirtyDays() {
        assertEquals(setOf(HealthActivityPolicy.PERMISSION_STEPS, HealthActivityPolicy.PERMISSION_EXERCISE), HealthActivityPolicy.permissionsFor(ActivityWindow.DAYS_7))
        assertEquals(HealthActivityPolicy.basePermissions, HealthActivityPolicy.permissionsFor(ActivityWindow.DAYS_30))
        assertTrue(HealthActivityPolicy.permissionsFor(ActivityWindow.DAYS_90).contains(HealthActivityPolicy.PERMISSION_HISTORY))
        assertFalse(HealthActivityPolicy.basePermissions.contains(HealthActivityPolicy.PERMISSION_HISTORY))
    }

    @Test
    fun onlyOneExplicitExistingProfileCanReceiveTheMapping() {
        assertEquals("Mati", HealthActivityPolicy.mappedProfile("mati", profiles))
        assertEquals("Ania", HealthActivityPolicy.mappedProfile("Ania", profiles))
        assertNull(HealthActivityPolicy.mappedProfile(null, profiles))
        assertNull(HealthActivityPolicy.mappedProfile("", profiles))
        assertNull(HealthActivityPolicy.mappedProfile("Unknown", profiles))
        assertNull(HealthActivityPolicy.mappedProfile("Archived", profiles))
    }

    @Test
    fun duplicateExerciseSessionsAreCountedOnce() {
        val session = ActivitySessionKey(1_000, 61_000, 79)
        val summary = HealthActivityPolicy.summarize(
            window = ActivityWindow.DAYS_7,
            totalSteps = 49_000,
            activeDays = 6,
            sessions = listOf(session, session),
            workoutMinutes = 1,
        )
        assertEquals(1, summary.exerciseSessions)
        assertEquals(7_000, summary.averageStepsPerDay)
        assertEquals(6, summary.activeDays)
        assertNull(summary.moderateVigorousMinutes)
    }

    @Test
    fun summaryHasNoMedicalCategoryOrPositiveJudgement() {
        val summary = HealthActivityPolicy.summarize(
            window = ActivityWindow.DAYS_30,
            totalSteps = 210_000,
            activeDays = 20,
            sessions = emptyList(),
            workoutMinutes = 0,
        )
        assertEquals(7_000, summary.averageStepsPerDay)
        assertEquals(0, summary.exerciseSessions)
        // The data type deliberately has no category, diagnosis or causal field.
        assertFalse(ActivityWindowSummary::class.java.declaredFields.any { it.name.contains("category", true) || it.name.contains("diagnos", true) })
    }
}
