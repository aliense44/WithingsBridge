package pl.local.withingsbridge.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        val both = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION)
        assertEquals(setOf(HealthActivityPolicy.PERMISSION_STEPS), HealthActivityPolicy.permissionsFor(ActivityWindow.DAYS_7, setOf(ActivityRecordType.STEPS)))
        assertEquals(setOf(HealthActivityPolicy.PERMISSION_EXERCISE), HealthActivityPolicy.permissionsFor(ActivityWindow.DAYS_30, setOf(ActivityRecordType.EXERCISE_SESSION)))
        assertEquals(HealthActivityPolicy.basePermissions, HealthActivityPolicy.permissionsFor(ActivityWindow.DAYS_30, both))
        assertEquals(
            HealthActivityPolicy.basePermissions + HealthActivityPolicy.PERMISSION_HISTORY,
            HealthActivityPolicy.permissionsFor(ActivityWindow.DAYS_90, both, historyFeatureAvailable = true),
        )
        assertFalse(HealthActivityPolicy.permissionsFor(ActivityWindow.DAYS_7, both).contains(HealthActivityPolicy.PERMISSION_HISTORY))
        assertFalse(HealthActivityPolicy.permissionsFor(ActivityWindow.DAYS_90, both, historyFeatureAvailable = false).contains(HealthActivityPolicy.PERMISSION_HISTORY))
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
    fun distinctPackagesAreNeverMergedByLookAlikeNames() {
        val sources = HealthActivityPolicy.discoverSources(
            listOf(
                ActivitySourceSample("com.samsung.health", ActivityRecordType.STEPS),
                ActivitySourceSample("com.example.watch", ActivityRecordType.EXERCISE_SESSION),
            ),
        )
        assertEquals(2, sources.size)
        assertNotEquals(sources[0].key, sources[1].key)
        assertTrue(sources.all { it.identity.kind == ActivitySourceKind.APP_ORIGIN })
    }

    @Test
    fun oneAppWithTwoDeviceMetadataValuesStaysAtAppLevel() {
        val source = HealthActivityPolicy.discoverSources(
            listOf(
                ActivitySourceSample("com.example.health", ActivityRecordType.STEPS, 2, "Example", "Watch"),
                ActivitySourceSample("com.example.health", ActivityRecordType.STEPS, 1, "Example", "Phone"),
            ),
        ).single()
        assertEquals("app:com.example.health", source.key)
        assertTrue(source.mixedDeviceMetadata)
        assertEquals(2, source.distinctDeviceMetadataCount)
        assertNull(source.identity.model)
    }

    @Test
    fun sameAppWithoutDeviceMetadataStaysOneAppSource() {
        val source = HealthActivityPolicy.discoverSources(
            listOf(
                ActivitySourceSample("com.example.health", ActivityRecordType.STEPS),
                ActivitySourceSample("com.example.health", ActivityRecordType.EXERCISE_SESSION),
            ),
        ).single()
        assertEquals(setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION), source.recordTypes)
        assertFalse(source.mixedDeviceMetadata)
        assertEquals(0, source.distinctDeviceMetadataCount)
    }

    @Test
    fun oneMissingDeviceReportKeepsTheWholeAppSourceAtAppLevel() {
        val source = HealthActivityPolicy.discoverSources(
            listOf(
                ActivitySourceSample("com.example.health", ActivityRecordType.STEPS, 2, "Example", "Watch"),
                ActivitySourceSample("com.example.health", ActivityRecordType.EXERCISE_SESSION),
            ),
        ).single()
        assertTrue(source.deviceMetadataIncomplete)
        assertNull(source.identity.model)
    }

    @Test
    fun syntheticDevicePackagesRemainDistinctAndAreNotHardcoded() {
        val first = ActivitySourceIdentity(ActivitySourceKind.DEVICE_PROVIDER, "generated.device.one")
        val second = ActivitySourceIdentity(ActivitySourceKind.DEVICE_PROVIDER, "generated.device.two")
        assertNotEquals(first.key, second.key)
        assertEquals("generated.device.one", first.filterablePackage)
    }

    @Test
    fun legacyOnDeviceAndUnknownSourcesAreClassifiedSafely() {
        val sources = HealthActivityPolicy.discoverSources(
            listOf(
                ActivitySourceSample("android", ActivityRecordType.STEPS),
                ActivitySourceSample(null, ActivityRecordType.EXERCISE_SESSION),
            ),
        )
        assertEquals(ActivitySourceKind.LEGACY_ON_DEVICE, sources.first { it.identity.packageName == "android" }.identity.kind)
        val unknown = sources.first { it.identity.kind == ActivitySourceKind.UNKNOWN }
        assertNull(unknown.filterablePackage)
        assertEquals("unknown", unknown.key)
    }

    @Test
    fun packageNotVisibleOrInstalledLeavesLabelFallbackForTheUi() {
        val source = HealthActivityPolicy.discoverSources(
            listOf(ActivitySourceSample("missing.package", ActivityRecordType.STEPS)),
        )
        val labelled = HealthActivityPolicy.withInstalledLabels(source) { null }.single()
        assertNull(labelled.installedLabel)
        assertEquals("missing.package", labelled.identity.packageName)
    }

    @Test
    fun newMappingsAreExplicitAndRecordTypesAreIndependent() {
        var mappings = HealthActivityPolicy.assignMapping(
            emptyList(),
            "app:com.samsung.health",
            ActivityRecordType.STEPS,
            "Mati",
        )
        assertEquals(1, mappings.size)
        mappings = HealthActivityPolicy.assignMapping(
            mappings,
            "app:com.samsung.health",
            ActivityRecordType.EXERCISE_SESSION,
            "Ania",
        )
        assertEquals("Mati", HealthActivityPolicy.mappingFor(mappings, "app:com.samsung.health", ActivityRecordType.STEPS))
        assertEquals("Ania", HealthActivityPolicy.mappingFor(mappings, "app:com.samsung.health", ActivityRecordType.EXERCISE_SESSION))
    }

    @Test
    fun oneSourceTypeCannotStayAssignedToTwoProfiles() {
        val mappings = HealthActivityPolicy.assignMapping(
            HealthActivityPolicy.assignMapping(emptyList(), "app:com.example", ActivityRecordType.STEPS, "Mati"),
            "app:com.example",
            ActivityRecordType.STEPS,
            "Ania",
        )
        assertEquals(1, mappings.count { it.sourceKey == "app:com.example" && it.recordType == ActivityRecordType.STEPS })
        assertEquals("Ania", HealthActivityPolicy.mappingFor(mappings, "app:com.example", ActivityRecordType.STEPS))
    }

    @Test
    fun oneProfileHasOnlyOneStepsSourceAndReplacingIsExplicit() {
        var mappings = HealthActivityPolicy.assignMapping(emptyList(), "app:phone", ActivityRecordType.STEPS, "Mati")
        mappings = HealthActivityPolicy.assignMapping(mappings, "app:watch", ActivityRecordType.STEPS, "Mati")
        assertEquals(1, mappings.count { it.recordType == ActivityRecordType.STEPS && it.profileName == "Mati" })
        assertEquals("app:watch", mappings.single { it.recordType == ActivityRecordType.STEPS }.sourceKey)
    }

    @Test
    fun unassignedInAssignmentRemovesOnlyThatIdentity() {
        val initial = listOf(
            ActivitySourceMapping("app:phone", ActivityRecordType.STEPS, "Mati"),
            ActivitySourceMapping("app:phone", ActivityRecordType.EXERCISE_SESSION, "Mati"),
        )
        val mappings = HealthActivityPolicy.assignMapping(initial, "app:phone", ActivityRecordType.STEPS, null)
        assertNull(HealthActivityPolicy.mappingFor(mappings, "app:phone", ActivityRecordType.STEPS))
        assertEquals("Mati", HealthActivityPolicy.mappingFor(mappings, "app:phone", ActivityRecordType.EXERCISE_SESSION))
    }

    @Test
    fun archivedProfileMakesMappingUnresolvedWithoutReassigningIt() {
        val mapping = ActivitySourceMapping("app:phone", ActivityRecordType.STEPS, "Archived")
        assertTrue(HealthActivityPolicy.unresolvedMapping(mapping, profiles))
        assertNull(HealthActivityPolicy.mappedProfile(mapping.profileName, profiles))
    }

    @Test
    fun crossProfileStepsWarningIsOnlyAFlagNotOwnershipInference() {
        val mappings = listOf(
            ActivitySourceMapping("app:phone", ActivityRecordType.STEPS, "Mati"),
            ActivitySourceMapping("app:watch", ActivityRecordType.STEPS, "Ania"),
        )
        assertTrue(HealthActivityPolicy.hasPotentialCrossProfileStepDuplicates(mappings, profiles))
        assertFalse(HealthActivityPolicy.hasPotentialCrossProfileStepDuplicates(mappings.take(1), profiles))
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
    fun overlappingButDifferentSessionsAreNotMerged() {
        val first = ActivitySessionKey(1_000, 3_601_000, 79)
        val overlapping = ActivitySessionKey(1_500, 3_700_000, 8)
        val summary = HealthActivityPolicy.summarize(
            window = ActivityWindow.DAYS_7,
            totalSteps = 10_000,
            activeDays = 1,
            sessions = listOf(first, overlapping),
            workoutMinutes = 120,
        )
        assertEquals(2, summary.exerciseSessions)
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
