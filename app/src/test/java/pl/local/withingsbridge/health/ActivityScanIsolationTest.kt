package pl.local.withingsbridge.health

import java.util.concurrent.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import pl.local.withingsbridge.data.LocalProfile

/**
 * Regression tests for the split activity scan: one record type can fail alone, only successfully read types may
 * replace earlier observations, and a metadata failure never removes data-origin sources.
 */
class ActivityScanIsolationTest {
    private val environment = ActivityScanEnvironment(apiLevel = 37, extensionLevel = 22)

    private fun sample(recordType: ActivityRecordType, packageName: String) =
        ActivitySourceSample(packageName = packageName, recordType = recordType)

    private fun failure(
        type: ActivityRecordType?,
        error: Throwable = IllegalArgumentException("boom"),
        stage: ActivityScanStage = ActivityScanStage.RECORD_READ,
        method: String = "client.readRecords",
    ) = activityScanFailure(stage, method, type, error, environment)

    private fun scanOf(
        sources: List<ActivitySource> = emptyList(),
        failures: List<ActivityScanFailure> = emptyList(),
        succeeded: Set<ActivityRecordType> = emptySet(),
    ) = ActivitySourceScan(sources = sources, failures = failures, successfullyScannedTypes = succeeded)

    private fun source(packageName: String, vararg recordTypes: ActivityRecordType): ActivitySource =
        HealthActivityPolicy.discoverSources(
            samples = recordTypes.map { type -> ActivitySourceSample(packageName = packageName, recordType = type) },
        ).single()

    @Test
    fun stepsFailureKeepsExerciseRead() = runBlocking {
        val failures = mutableListOf<ActivityScanFailure>()
        val read = readActivitySamplesByType(
            selectedTypes = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION),
            environment = environment,
            readSteps = { throw IllegalArgumentException("steps rejected") },
            readExerciseSessions = { listOf(sample(ActivityRecordType.EXERCISE_SESSION, "com.example.tracker")) },
            onFailure = { recorded -> failures += recorded },
        )

        assertEquals(listOf(ActivityRecordType.EXERCISE_SESSION), read.samples.map { it.recordType })
        assertEquals(setOf(ActivityRecordType.EXERCISE_SESSION), read.succeededTypes)
        assertEquals(1, failures.size)
        assertEquals(ActivityScanStage.RECORD_READ, failures[0].stage)
        assertEquals(ActivityRecordType.STEPS, failures[0].recordType)
        assertEquals("client.aggregate(StepsRecord.COUNT_TOTAL)", failures[0].method)
    }

    @Test
    fun exerciseFailureKeepsStepsRead() = runBlocking {
        val failures = mutableListOf<ActivityScanFailure>()
        val read = readActivitySamplesByType(
            selectedTypes = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION),
            environment = environment,
            readSteps = { listOf(sample(ActivityRecordType.STEPS, "com.example.steps")) },
            readExerciseSessions = { throw IllegalArgumentException("exercise rejected") },
            onFailure = { recorded -> failures += recorded },
        )

        assertEquals(listOf(ActivityRecordType.STEPS), read.samples.map { it.recordType })
        assertEquals(setOf(ActivityRecordType.STEPS), read.succeededTypes)
        assertEquals(1, failures.size)
        assertEquals(ActivityRecordType.EXERCISE_SESSION, failures[0].recordType)
    }

    @Test
    fun bothTypesFailingReportTwoFailuresAndNoSuccess() = runBlocking {
        val failures = mutableListOf<ActivityScanFailure>()
        val read = readActivitySamplesByType(
            selectedTypes = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION),
            environment = environment,
            readSteps = { throw IllegalArgumentException("steps rejected") },
            readExerciseSessions = { throw IllegalStateException("exercise rejected") },
            onFailure = { recorded -> failures += recorded },
        )

        assertTrue(read.samples.isEmpty())
        assertTrue(read.succeededTypes.isEmpty())
        assertEquals(2, failures.size)
        assertEquals(
            setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION),
            failures.mapNotNull { it.recordType }.toSet(),
        )
    }

    @Test
    fun unselectedRecordTypeIsNeverRead() = runBlocking {
        var exerciseReads = 0
        val read = readActivitySamplesByType(
            selectedTypes = setOf(ActivityRecordType.STEPS),
            environment = environment,
            readSteps = { listOf(sample(ActivityRecordType.STEPS, "com.example.steps")) },
            readExerciseSessions = {
                exerciseReads += 1
                listOf(sample(ActivityRecordType.EXERCISE_SESSION, "com.example.tracker"))
            },
        )

        assertEquals(1, read.samples.size)
        assertEquals(setOf(ActivityRecordType.STEPS), read.succeededTypes)
        assertEquals(0, exerciseReads)
    }

    @Test
    fun emptySelectionReadsNothing() = runBlocking {
        var reads = 0
        val read = readActivitySamplesByType(
            selectedTypes = emptySet(),
            environment = environment,
            readSteps = {
                reads += 1
                emptyList()
            },
            readExerciseSessions = {
                reads += 1
                emptyList()
            },
        )

        assertTrue(read.samples.isEmpty())
        assertTrue(read.succeededTypes.isEmpty())
        assertEquals(0, reads)
    }

    @Test
    fun cancellationIsRethrownAndNeverRecordedAsFailure() = runBlocking {
        val failures = mutableListOf<ActivityScanFailure>()
        try {
            readActivitySamplesByType(
                selectedTypes = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION),
                environment = environment,
                readSteps = { throw CancellationException("stop") },
                readExerciseSessions = { listOf(sample(ActivityRecordType.EXERCISE_SESSION, "com.example.tracker")) },
                onFailure = { recorded -> failures += recorded },
            )
            fail("CancellationException must be rethrown")
        } catch (expected: CancellationException) {
            assertTrue(failures.isEmpty())
        }
    }

    @Test
    fun failedReadKeepsEarlierSourcesAndMappingsOfThatType() {
        val previous = listOf(
            source("com.example.steps", ActivityRecordType.STEPS),
            source("com.example.tracker", ActivityRecordType.EXERCISE_SESSION),
        )
        val outcomes = applyActivityScan(
            previous = previous,
            scan = scanOf(
                sources = listOf(source("com.example.watch", ActivityRecordType.EXERCISE_SESSION)),
                failures = listOf(failure(ActivityRecordType.STEPS)),
                succeeded = setOf(ActivityRecordType.EXERCISE_SESSION),
            ),
        )
        val mappings = listOf(
            ActivitySourceMapping("app:com.example.steps", ActivityRecordType.STEPS, "Ania"),
        )

        assertTrue(outcomes.sources.any { it.key == "app:com.example.steps" })
        assertTrue(outcomes.sources.any { it.key == "app:com.example.watch" })
        assertFalse(outcomes.sources.any { it.key == "app:com.example.tracker" })
        assertEquals(ActivityScanStatus.PARTIAL_WITH_ERROR, outcomes.status)
        assertEquals(
            "Ania",
            HealthActivityPolicy.mappingFor(mappings, "app:com.example.steps", ActivityRecordType.STEPS),
        )
        assertFalse(HealthActivityPolicy.unresolvedMapping(mappings[0], listOf(LocalProfile(name = "Ania"))))
    }

    @Test
    fun successfulReadReplacesOnlyItsOwnRecordType() {
        val previous = listOf(
            source("com.example.old", ActivityRecordType.STEPS),
            source("com.example.tracker", ActivityRecordType.EXERCISE_SESSION),
        )

        val outcomes = applyActivityScan(
            previous = previous,
            scan = scanOf(
                sources = listOf(source("com.example.new", ActivityRecordType.STEPS)),
                succeeded = setOf(ActivityRecordType.STEPS),
            ),
        )

        assertFalse(outcomes.sources.any { it.key == "app:com.example.old" })
        assertTrue(outcomes.sources.any { it.key == "app:com.example.new" })
        assertTrue(outcomes.sources.any { it.key == "app:com.example.tracker" })
        assertEquals(ActivityScanStatus.PARTIAL_TYPES, outcomes.status)
    }

    @Test
    fun partialPermissionsKeepUnreadTypeSources() {
        val previous = listOf(source("com.example.tracker", ActivityRecordType.EXERCISE_SESSION))

        val outcomes = applyActivityScan(
            previous = previous,
            scan = scanOf(
                sources = listOf(source("com.example.steps", ActivityRecordType.STEPS)),
                succeeded = setOf(ActivityRecordType.STEPS),
            ),
        )

        assertTrue(outcomes.sources.any { it.key == "app:com.example.tracker" })
        assertTrue(outcomes.sources.any { it.key == "app:com.example.steps" })
        assertEquals(ActivityScanStatus.PARTIAL_TYPES, outcomes.status)
    }

    @Test
    fun sourceMetadataFailureKeepsDataOriginSources() {
        val dataOriginSources = HealthActivityPolicy.discoverSources(
            samples = listOf(sample(ActivityRecordType.STEPS, "com.example.steps")),
        )
        val outcomes = applyActivityScan(
            previous = emptyList(),
            scan = scanOf(
                sources = dataOriginSources,
                failures = listOf(
                    failure(
                        type = null,
                        stage = ActivityScanStage.SOURCE_METADATA,
                        method = "getDeviceDataSources (onError)",
                    ),
                ),
                succeeded = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION),
            ),
        )

        assertEquals(1, outcomes.sources.size)
        assertEquals("app:com.example.steps", outcomes.sources[0].key)
        assertEquals(setOf(ActivityRecordType.STEPS), outcomes.sources[0].recordTypes)
        assertEquals(ActivityScanStatus.PARTIAL_WITH_ERROR, outcomes.status)
    }

    @Test
    fun scanStatusReflectsReadsAndFailures() {
        val both = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION)

        assertEquals(ActivityScanStatus.FULL_SUCCESS, applyActivityScan(emptyList(), scanOf(succeeded = both)).status)
        assertEquals(
            ActivityScanStatus.PARTIAL_WITH_ERROR,
            applyActivityScan(
                emptyList(),
                scanOf(
                    failures = listOf(failure(ActivityRecordType.STEPS)),
                    succeeded = setOf(ActivityRecordType.EXERCISE_SESSION),
                ),
            ).status,
        )
        assertEquals(
            ActivityScanStatus.TOTAL_FAILURE,
            applyActivityScan(
                emptyList(),
                scanOf(
                    failures = listOf(failure(ActivityRecordType.STEPS), failure(ActivityRecordType.EXERCISE_SESSION)),
                ),
            ).status,
        )
        assertEquals(ActivityScanStatus.NOTHING_AVAILABLE, applyActivityScan(emptyList(), scanOf()).status)
    }

    @Test
    fun diagnosticsDescribeStageMethodRecordTypeAndEnvironment() {
        val failure = activityScanFailure(
            stage = ActivityScanStage.RECORD_READ,
            method = "client.readRecords(StepsRecord)",
            recordType = ActivityRecordType.STEPS,
            error = IllegalArgumentException("boom"),
            environment = environment,
        )

        val summary = ActivityScanDiagnostics.lines(failure).first()
        assertTrue(summary.contains("stage=RECORD_READ"))
        assertTrue(summary.contains("method=client.readRecords(StepsRecord)"))
        assertTrue(summary.contains("record_type=STEPS"))
        assertTrue(summary.contains("api=37"))
        assertTrue(summary.contains("u_extension=22"))
        assertTrue(summary.contains("exception=java.lang.IllegalArgumentException"))
        assertTrue(summary.contains("message=boom"))
    }

    @Test
    fun diagnosticsKeepStackFramesWithoutTheExceptionMessage() {
        val failure = activityScanFailure(
            stage = ActivityScanStage.SOURCE_METADATA,
            method = "getCurrentDeviceDataSource (invoke)",
            recordType = null,
            error = IllegalStateException("value 86.71 rejected"),
            environment = ActivityScanEnvironment(apiLevel = 36, extensionLevel = null),
        )
        val expectedFrames = failure.stackTrace.lineSequence().count { line -> line.isNotBlank() }

        val lines = ActivityScanDiagnostics.lines(failure)
        assertEquals(1 + expectedFrames, lines.size)
        assertTrue(lines.first().contains("record_type=none"))
        assertTrue(lines.first().contains("u_extension=unknown"))
        assertTrue(lines.drop(1).all { line -> line.contains("record_type=none") })
        assertFalse(failure.stackTrace.contains("rejected"))
    }

    @Test
    fun stepsSourcesAreRecognisedFromAggregateDataOrigins() {
        val samples = activityStepSamplesFromDataOrigins(
            listOf("com.example.tracker", "com.other", "com.example.tracker"),
        )

        assertEquals(2, samples.size)
        assertTrue(samples.all { sample -> sample.recordType == ActivityRecordType.STEPS })
        assertTrue(samples.all { sample -> sample.deviceType == null })
        assertTrue(samples.all { sample -> sample.manufacturer == null && sample.model == null })

        val sources = HealthActivityPolicy.discoverSources(samples)
        assertEquals(
            setOf("app:com.example.tracker", "app:com.other"),
            sources.map { source -> source.key }.toSet(),
        )
    }

    @Test
    fun aggregateOriginsKeepTheSameSourceKeysAsRecordSamples() {
        val fromOrigins = HealthActivityPolicy.discoverSources(
            activityStepSamplesFromDataOrigins(listOf("com.example.tracker")),
        )
        val fromRecords = HealthActivityPolicy.discoverSources(
            listOf(
                ActivitySourceSample(
                    packageName = "com.example.tracker",
                    recordType = ActivityRecordType.STEPS,
                    deviceType = 1,
                    manufacturer = "Acme",
                    model = "Tracker",
                ),
            ),
        )

        assertEquals(fromRecords.map { source -> source.key }, fromOrigins.map { source -> source.key })
        assertEquals(fromRecords.map { source -> source.recordTypes }, fromOrigins.map { source -> source.recordTypes })
    }

    @Test
    fun emptyAggregateOriginsProduceNoStepsSources() {
        assertTrue(activityStepSamplesFromDataOrigins(emptyList()).isEmpty())
        assertTrue(HealthActivityPolicy.discoverSources(activityStepSamplesFromDataOrigins(emptyList())).isEmpty())
    }

    @Test
    fun aggregateFailureLeavesStepsUnscannedAndKeepsItsPreviousMappings() = runBlocking {
        val failures = mutableListOf<ActivityScanFailure>()
        val read = readActivitySamplesByType(
            selectedTypes = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION),
            environment = environment,
            readSteps = { throw IllegalStateException("aggregate failed") },
            readExerciseSessions = { listOf(sample(ActivityRecordType.EXERCISE_SESSION, "com.example.exercise")) },
            onFailure = { recorded -> failures += recorded },
        )

        assertEquals(setOf(ActivityRecordType.EXERCISE_SESSION), read.succeededTypes)
        assertFalse(read.succeededTypes.contains(ActivityRecordType.STEPS))
        assertEquals(1, failures.size)
        assertEquals("client.aggregate(StepsRecord.COUNT_TOTAL)", failures[0].method)

        val previousSteps = source("com.oldsteps", ActivityRecordType.STEPS)
        val scan = ActivitySourceScan(
            sources = HealthActivityPolicy.discoverSources(read.samples),
            failures = failures,
            successfullyScannedTypes = read.succeededTypes,
        )
        val outcome = applyActivityScan(previous = listOf(previousSteps), scan = scan)

        assertTrue(outcome.sources.any { source -> source.key == previousSteps.key })
        val stale = staleActivityMappings(
            mappings = listOf(ActivitySourceMapping(previousSteps.key, ActivityRecordType.STEPS, "Profil A")),
            sources = outcome.sources,
            scannedTypes = scan.successfullyScannedTypes,
            sourcesScanned = true,
        )
        assertTrue(stale.isEmpty())
    }

    @Test
    fun failedTypeDoesNotInvalidateItsMappingsWhileSuccessfulTypeUpdatesAlone() {
        val previousSteps = source("com.oldsteps", ActivityRecordType.STEPS)
        val previousExercise = source("com.exercise", ActivityRecordType.EXERCISE_SESSION)
        val previous = listOf(previousSteps, previousExercise)
        val stepsMapping = ActivitySourceMapping(previousSteps.key, ActivityRecordType.STEPS, "Profil A")
        val exerciseMapping = ActivitySourceMapping(previousExercise.key, ActivityRecordType.EXERCISE_SESSION, "Profil A")
        val exerciseRemovedMapping = ActivitySourceMapping(
            "app:com.exercise.gone",
            ActivityRecordType.EXERCISE_SESSION,
            "Profil A",
        )
        val mappings = listOf(stepsMapping, exerciseMapping, exerciseRemovedMapping)

        val refreshedSteps = source("com.steps.new", ActivityRecordType.STEPS)
        val scan = scanOf(
            sources = listOf(refreshedSteps),
            failures = listOf(failure(ActivityRecordType.EXERCISE_SESSION)),
            succeeded = setOf(ActivityRecordType.STEPS),
        )
        val outcome = applyActivityScan(previous = previous, scan = scan)

        assertTrue(outcome.sources.any { source -> source.key == previousExercise.key })
        assertTrue(outcome.sources.any { source -> source.key == refreshedSteps.key })

        val staleFromReadTypes = staleActivityMappings(
            mappings = mappings,
            sources = outcome.sources,
            scannedTypes = scan.successfullyScannedTypes,
            sourcesScanned = true,
        )
        assertTrue(staleFromReadTypes.contains(stepsMapping))
        assertFalse(staleFromReadTypes.any { mapping -> mapping.recordType == ActivityRecordType.EXERCISE_SESSION })

        val staleFromSelectedTypes = staleActivityMappings(
            mappings = mappings,
            sources = outcome.sources,
            scannedTypes = setOf(ActivityRecordType.STEPS, ActivityRecordType.EXERCISE_SESSION),
            sourcesScanned = true,
        )
        assertTrue(staleFromSelectedTypes.contains(exerciseRemovedMapping))
    }

    @Test
    fun stackTraceIncludesCauseAndSuppressedClassesWithoutTheirMessages() {
        val cause = IllegalArgumentException("weight 86.71")
        val suppressed = RuntimeException("mail jan@example.com")
        val error = IllegalStateException("primary 123456", cause)
        error.addSuppressed(suppressed)

        val failure = activityScanFailure(
            stage = ActivityScanStage.RECORD_READ,
            method = "client.readRecords(StepsRecord)",
            recordType = ActivityRecordType.STEPS,
            error = error,
            environment = environment,
        )

        assertTrue(failure.stackTrace.contains("exception.class=java.lang.IllegalStateException"))
        assertTrue(failure.stackTrace.contains("cause[1].class=java.lang.IllegalArgumentException"))
        assertTrue(failure.stackTrace.contains("exception.suppressed[1].class=java.lang.RuntimeException"))
        assertTrue(failure.stackTrace.contains("cause[1].frame: "))
        assertFalse(failure.stackTrace.contains("primary 123456"))
        assertFalse(failure.stackTrace.contains("86.71"))
        assertFalse(failure.stackTrace.contains("jan@example.com"))
        assertTrue(failure.message.orEmpty().contains("<n>"))
    }

    @Test
    fun stackTraceStopsOnCyclicCauseChain() {
        val first = IllegalStateException("first secret")
        val second = IllegalArgumentException("second secret", first)
        first.initCause(second)

        val failure = activityScanFailure(
            stage = ActivityScanStage.RECORD_READ,
            method = "client.readRecords(StepsRecord)",
            recordType = ActivityRecordType.STEPS,
            error = first,
            environment = environment,
        )

        assertTrue(failure.stackTrace.contains("<cycle>"))
        assertFalse(failure.stackTrace.contains("first secret"))
        assertFalse(failure.stackTrace.contains("second secret"))
        assertTrue(failure.stackTrace.lineSequence().count() < 200)
    }

    @Test
    fun diagnosticMessageMasksValuesAndIdentifiers() {
        val failure = activityScanFailure(
            stage = ActivityScanStage.RECORD_READ,
            method = "client.readRecords(StepsRecord)",
            recordType = ActivityRecordType.STEPS,
            error = IllegalArgumentException("weight 86.71 uid 3f2a9b1c mail jan@example.com steps 123456"),
            environment = environment,
        )

        val message = failure.message.orEmpty()
        assertFalse(message.contains("86.71"))
        assertFalse(message.contains("3f2a9b1c"))
        assertFalse(message.contains("jan@example.com"))
        assertFalse(message.contains("123456"))
        assertTrue(message.contains("<n>"))
    }

    @Test
    fun missingPlatformMetadataStillYieldsDataOriginSource() {
        val sources = HealthActivityPolicy.discoverSources(
            samples = listOf(sample(ActivityRecordType.STEPS, "com.example.steps")),
            platformDeviceSources = emptyMap(),
            currentDevicePackage = null,
        )

        assertEquals(1, sources.size)
        assertEquals(ActivitySourceKind.APP_ORIGIN, sources[0].identity.kind)
        assertEquals("app:com.example.steps", sources[0].key)
        assertEquals(setOf(ActivityRecordType.STEPS), sources[0].recordTypes)
    }

    @Test
    fun platformMetadataForAnotherPackageNeverDropsOrReassignsSource() {
        val sources = HealthActivityPolicy.discoverSources(
            samples = listOf(sample(ActivityRecordType.STEPS, "com.example.steps")),
            platformDeviceSources = mapOf(
                "com.example.other" to PlatformDeviceSourceInfo(packageName = "com.example.other", model = "Other"),
            ),
            currentDevicePackage = "com.example.steps",
        )

        assertEquals(1, sources.size)
        assertEquals("app:com.example.steps", sources[0].key)
        assertTrue(sources[0].isCurrentDevice)
        assertNull(HealthActivityPolicy.mappingFor(emptyList(), sources[0].key, ActivityRecordType.STEPS))
    }
}
