package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.data.LocalProfile
import pl.local.withingsbridge.data.ProfileHeightChange

class BackupProfilePolicyTest {
    @Test
    fun restoreRetainsProfilesAndHeightHistoryStillUsedByExistingMeasurements() {
        val existing = LocalProfile(
            name = "Old profile",
            exportConsent = true,
            autoExportEnabled = true,
            archived = false,
            heightCm = 176,
            createdAtMillis = 100L,
        )
        val imported = LocalProfile(name = "New profile", createdAtMillis = 200L)
        val oldHeight = ProfileHeightChange("Old profile", 1_000L, 176, "old-height-event")
        val unrelatedHeight = ProfileHeightChange("Unrelated", 2_000L, 180, "unrelated-height-event")

        val result = BackupProfilePolicy.retainHistoricalProfiles(
            referencedNames = listOf("Old profile", "Missing profile", "New profile", "Old profile"),
            existingProfiles = listOf(existing),
            importedProfiles = listOf(imported),
            existingHeightHistory = listOf(oldHeight, unrelatedHeight),
        )

        val retainedOld = result.profiles.single { it.name == "Old profile" }
        val retainedMissing = result.profiles.single { it.name == "Missing profile" }
        assertTrue(retainedOld.archived)
        assertFalse(retainedOld.exportConsent)
        assertFalse(retainedOld.autoExportEnabled)
        assertTrue(retainedMissing.archived)
        assertFalse(retainedMissing.exportConsent)
        assertFalse(retainedMissing.autoExportEnabled)
        assertEquals(listOf(oldHeight), result.heightChanges)
        assertFalse(result.profiles.any { it.name == "New profile" })
    }

    @Test
    fun measurementReferencesResolveCaseInsensitivelyAndMissingProfilesAreArchived() {
        val existing = LocalProfile(name = "Mati", archived = false, createdAtMillis = 1L)

        val plan = BackupProfilePolicy.planMeasurementReferences(
            referencedNames = listOf("mati", "Old profile", null, "Old profile"),
            existingProfiles = listOf(existing),
        )

        assertEquals("Mati", plan.canonicalName("mati"))
        assertEquals("Old profile", plan.canonicalName("Old profile"))
        assertEquals(null, plan.canonicalName(null))
        val created = plan.profilesToCreate.single()
        assertEquals("Old profile", created.name)
        assertTrue(created.archived)
        assertFalse(created.exportConsent)
        assertFalse(created.autoExportEnabled)
    }

    @Test
    fun malformedMeasurementProfileReferencesAreRejected() {
        listOf("", "   ", "x".repeat(81)).forEach { invalidName ->
            org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                BackupProfilePolicy.planMeasurementReferences(
                    referencedNames = listOf(invalidName),
                    existingProfiles = emptyList(),
                )
            }
        }
    }
}
