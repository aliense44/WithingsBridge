package pl.local.withingsbridge.health

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthActivityRepairTest {
    @Test
    fun nullPageTokenEndsPaginationWithoutBeingSentAgain() = runBlocking {
        val requested = mutableListOf<String?>()
        val pages = mapOf(
            null to ActivityRecordPage(listOf("first"), "next"),
            "next" to ActivityRecordPage(listOf("second"), null),
        )
        val records = readAllActivityPages { token ->
            requested += token
            pages.getValue(token)
        }
        assertEquals(listOf("first", "second"), records)
        assertEquals(listOf(null, "next"), requested)
    }

    @Test
    fun emptyPageTokenEndsPaginationAndIsNeverSentBack() = runBlocking {
        val requested = mutableListOf<String?>()
        val records = readAllActivityPages<String> { token ->
            requested += token
            ActivityRecordPage(listOf("only-page"), "")
        }
        assertEquals(listOf("only-page"), records)
        assertEquals(listOf<String?>(null), requested)
        assertNull(nextActivityPageToken(""))
        assertNull(nextActivityPageToken(null))
        assertEquals("next", nextActivityPageToken("next"))
    }

    @Test
    fun multipleNonEmptyPageTokensAreFollowedInOrder() = runBlocking {
        val requested = mutableListOf<String?>()
        val pages = mapOf(
            null to ActivityRecordPage(listOf(1), "page-2"),
            "page-2" to ActivityRecordPage(listOf(2), "page-3"),
            "page-3" to ActivityRecordPage(listOf(3), ""),
        )
        val records = readAllActivityPages { token ->
            requested += token
            pages.getValue(token)
        }
        assertEquals(listOf(1, 2, 3), records)
        assertEquals(listOf(null, "page-2", "page-3"), requested)
    }

    @Test
    fun platformMethodsAreGatedSeparatelyAtApi34AndExtension22() {
        assertFalse(PlatformDeviceSourceGuard.supports(PlatformDeviceSourceMethod.CURRENT_DEVICE, 33, 22))
        assertFalse(PlatformDeviceSourceGuard.supports(PlatformDeviceSourceMethod.CURRENT_DEVICE, 34, 21))
        assertFalse(PlatformDeviceSourceGuard.supports(PlatformDeviceSourceMethod.CURRENT_DEVICE, 34, null))
        assertTrue(PlatformDeviceSourceGuard.supports(PlatformDeviceSourceMethod.CURRENT_DEVICE, 34, 22))
        assertFalse(PlatformDeviceSourceGuard.supports(PlatformDeviceSourceMethod.ALL_DEVICES, 34, 21))
        assertTrue(PlatformDeviceSourceGuard.supports(PlatformDeviceSourceMethod.ALL_DEVICES, 34, 22))
        assertTrue(PlatformDeviceSourceMethod.CURRENT_DEVICE.requiredExtension == 22)
        assertTrue(PlatformDeviceSourceMethod.ALL_DEVICES.requiredExtension == 22)
    }

    @Test
    fun unsupportedPlatformCallIsNotEvaluated() {
        var evaluated = false
        val result = PlatformDeviceSourceGuard.invokeIfSupported(
            PlatformDeviceSourceMethod.ALL_DEVICES,
            apiLevel = 34,
            extensionLevel = 21,
        ) {
            evaluated = true
            "should-not-run"
        }
        assertNull(result)
        assertFalse(evaluated)
    }

    @Test
    fun platformMetadataOnlyRecognizesExactObservedPackages() {
        val samples = listOf(
            ActivitySourceSample("generated.current", ActivityRecordType.STEPS),
            ActivitySourceSample("com.example.app", ActivityRecordType.EXERCISE_SESSION),
        )
        val platform = mapOf(
            "generated.current" to PlatformDeviceSourceInfo(
                packageName = "generated.current",
                deviceType = 2,
                manufacturer = "Example",
                model = "Phone",
                displayName = "Example Phone",
            ),
            "generated.unobserved" to PlatformDeviceSourceInfo("generated.unobserved"),
        )
        val sources = HealthActivityPolicy.discoverSources(
            samples = samples,
            platformDeviceSources = platform,
            currentDevicePackage = "generated.current",
        )
        assertEquals(2, sources.size)
        val current = sources.single { it.identity.packageName == "generated.current" }
        assertEquals(ActivitySourceKind.DEVICE_PROVIDER, current.identity.kind)
        assertEquals("app:generated.current", current.key)
        assertTrue(current.isCurrentDevice)
        assertEquals("Example Phone", current.identity.displayName)
        assertTrue(sources.none { it.identity.packageName == "generated.unobserved" })
        assertEquals(
            ActivitySourceKind.APP_ORIGIN,
            sources.single { it.identity.packageName == "com.example.app" }.identity.kind,
        )
    }

    @Test
    fun platformDeviceLabelNeverReplacesThePackageIdentity() {
        val source = HealthActivityPolicy.discoverSources(
            samples = listOf(ActivitySourceSample("generated.one", ActivityRecordType.STEPS)),
            platformDeviceSources = mapOf(
                "generated.one" to PlatformDeviceSourceInfo(
                    "generated.one",
                    manufacturer = "Same",
                    model = "Label",
                ),
                "generated.two" to PlatformDeviceSourceInfo(
                    "generated.two",
                    manufacturer = "Same",
                    model = "Label",
                ),
            ),
        ).single()
        assertEquals("app:generated.one", source.key)
        assertEquals("generated.one", source.filterablePackage)
    }

    @Test
    fun optionalPlatformMetadataNeverChangesThePackageMappingKey() {
        val sample = listOf(ActivitySourceSample("generated.one", ActivityRecordType.STEPS))
        val fallback = HealthActivityPolicy.discoverSources(sample).single()
        val platform = HealthActivityPolicy.discoverSources(
            samples = sample,
            platformDeviceSources = mapOf(
                "generated.one" to PlatformDeviceSourceInfo(
                    "generated.one",
                    manufacturer = "Same",
                    model = "Label",
                ),
            ),
            currentDevicePackage = "generated.one",
        ).single()
        assertEquals("app:generated.one", fallback.key)
        assertEquals(fallback.key, platform.key)
        val mapping = HealthActivityPolicy.assignMapping(
            emptyList(),
            fallback.key,
            ActivityRecordType.STEPS,
            "Mati",
        )
        assertEquals(
            "Mati",
            HealthActivityPolicy.mappingFor(mapping, platform.key, ActivityRecordType.STEPS),
        )
    }

    @Test
    fun legacyAndroidOriginStaysSeparateFromPlatformDeviceMetadata() {
        val sources = HealthActivityPolicy.discoverSources(
            samples = listOf(ActivitySourceSample("android", ActivityRecordType.STEPS)),
            platformDeviceSources = mapOf("android" to PlatformDeviceSourceInfo("android")),
            currentDevicePackage = "android",
        )
        val legacy = sources.single()
        assertEquals(ActivitySourceKind.LEGACY_ON_DEVICE, legacy.identity.kind)
        assertEquals("legacy:android", legacy.key)
        assertTrue(legacy.isCurrentDevice)
    }

    @Test
    fun partialSourceScanRetainsUnscannedTypesAndDoesNotDeleteTheirSource() {
        val previous = listOf(
            ActivitySource(
                identity = ActivitySourceIdentity(ActivitySourceKind.APP_ORIGIN, "com.example.app"),
                recordTypes = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION),
            ),
        )
        val merged = HealthActivityPolicy.mergeSourceScan(
            previous = previous,
            discovered = emptyList(),
            scannedTypes = setOf(ActivityRecordType.STEPS),
        ).single()
        assertEquals(setOf(ActivityRecordType.EXERCISE_SESSION), merged.recordTypes)
        assertEquals("app:com.example.app", merged.key)
    }

    @Test
    fun emptyScanLeavesEveryExistingSourceUntouched() {
        val previous = listOf(
            ActivitySource(
                identity = ActivitySourceIdentity(ActivitySourceKind.APP_ORIGIN, "com.example.app"),
                recordTypes = setOf(ActivityRecordType.STEPS),
            ),
        )
        assertEquals(previous, HealthActivityPolicy.mergeSourceScan(previous, emptyList(), emptySet()))
    }

    @Test
    fun onlyGrantedSourceTypeIsScannable() {
        assertEquals(
            setOf(ActivityRecordType.STEPS),
            HealthActivityPolicy.readableRecordTypes(setOf(HealthActivityPolicy.PERMISSION_STEPS)),
        )
        assertEquals(
            setOf(ActivityRecordType.EXERCISE_SESSION),
            HealthActivityPolicy.readableRecordTypes(setOf(HealthActivityPolicy.PERMISSION_EXERCISE)),
        )
        assertTrue(HealthActivityPolicy.readableRecordTypes(emptySet()).isEmpty())
    }

    @Test
    fun historyPermissionIsJustInTimeAndFeatureGated() {
        val types = setOf(ActivityRecordType.STEPS)
        assertTrue(
            HealthActivityPolicy.historyPermissionRequired(
                ActivityWindow.DAYS_90,
                types,
                historyFeatureAvailable = true,
            ),
        )
        assertFalse(
            HealthActivityPolicy.historyPermissionRequired(
                ActivityWindow.DAYS_90,
                types,
                historyFeatureAvailable = false,
            ),
        )
        assertFalse(
            HealthActivityPolicy.historyPermissionRequired(
                ActivityWindow.DAYS_30,
                types,
                historyFeatureAvailable = true,
            ),
        )
        assertFalse(HealthActivityPolicy.windowReadable(ActivityWindow.DAYS_90, historyFeatureAvailable = false))
        assertTrue(HealthActivityPolicy.windowReadable(ActivityWindow.DAYS_90, historyFeatureAvailable = true))
        assertTrue(HealthActivityPolicy.windowReadable(ActivityWindow.DAYS_30, historyFeatureAvailable = false))
    }

    @Test
    fun permissionStateDescribesTypesIndependently() {
        val stepsOnly = ActivityPermissionState(
            granted = setOf(HealthActivityPolicy.PERMISSION_STEPS),
            historyFeatureAvailable = true,
        )
        assertTrue(stepsOnly.stepsGranted)
        assertFalse(stepsOnly.exerciseGranted)
        assertFalse(stepsOnly.historyGranted)
        assertTrue(stepsOnly.hasAnyActivityPermission)

        val exerciseOnly = ActivityPermissionState(granted = setOf(HealthActivityPolicy.PERMISSION_EXERCISE))
        assertFalse(exerciseOnly.stepsGranted)
        assertTrue(exerciseOnly.exerciseGranted)
        assertFalse(ActivityPermissionState().hasAnyActivityPermission)
    }

    @Test
    fun summaryCanRepresentOnlyTheReadableType() {
        val summary = HealthActivityPolicy.summarize(
            window = ActivityWindow.DAYS_7,
            totalSteps = 12_345,
            activeDays = 5,
            sessions = emptyList(),
            workoutMinutes = 0,
            includedRecordTypes = setOf(ActivityRecordType.STEPS),
        )
        assertEquals(setOf(ActivityRecordType.STEPS), summary.includedRecordTypes)
        assertEquals(12_345, summary.totalSteps)
        assertEquals(0, summary.exerciseSessions)
    }

    @Test
    fun platformSnapshotIncludesCurrentPhoneMetadataOnlyWhenReported() {
        val current = PlatformDeviceSourceInfo("generated.current", manufacturer = "Example")
        val snapshot = PlatformDeviceSourceSnapshot(
            currentDevicePackage = "generated.current",
            currentDevice = current,
            deviceSources = mapOf("generated.watch" to PlatformDeviceSourceInfo("generated.watch")),
        )
        assertEquals(setOf("generated.watch", "generated.current"), snapshot.metadataByPackage().keys)
        assertTrue(PlatformDeviceSourceSnapshot().metadataByPackage().isEmpty())
    }
}
