package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupWizardLogicTest {
    @Test fun wizardHasNineStepsStartingWithLanguage() {
        assertEquals(9, SetupWizardProgress.STEP_COUNT)
        assertEquals(WizardStep.LANGUAGE, WizardStep.at(0))
        assertEquals(WizardStep.WELCOME, WizardStep.at(1))
        assertEquals(WizardStep.KL, WizardStep.at(2))
        assertEquals(WizardStep.BACKGROUND, WizardStep.at(7))
        assertEquals(WizardStep.DONE, WizardStep.at(8))
        assertEquals((0..8).toList(), WizardStep.entries.map { it.index })
    }

    @Test fun outOfRangeStepsAreClamped() {
        assertEquals(WizardStep.LANGUAGE, WizardStep.at(-3))
        assertEquals(WizardStep.DONE, WizardStep.at(99))
    }

    @Test fun languageStepHasNoNextAndNoBack() {
        assertFalse(SetupWizardProgress.showsNextButton(0))
        assertFalse(SetupWizardProgress.showsBackButton(0))
        assertTrue(SetupWizardProgress.showsNextButton(1))
        assertTrue(SetupWizardProgress.showsBackButton(1))
    }

    @Test fun skipToSummaryOnlyOnMiddleSteps() {
        assertFalse(SetupWizardProgress.showsSkipToSummary(0))
        assertTrue(SetupWizardProgress.showsSkipToSummary(1))
        assertTrue(SetupWizardProgress.showsSkipToSummary(7))
        assertFalse(SetupWizardProgress.showsSkipToSummary(8))
        assertEquals(8, SetupWizardProgress.summaryStep())
    }

    @Test fun everyOptionalStepOffersSkipOnlyWhileItHasNoProgress() {
        val empty = WizardStepCompletion()
        val configured = WizardStepCompletion(
            klVerified = true,
            scaleTested = true,
            profilesConfigured = true,
            healthConnectConfigured = true,
            autoSyncEnabled = true,
            backgroundUnrestricted = true,
        )
        val optionalSteps = listOf(
            WizardStep.KL,
            WizardStep.SCALE,
            WizardStep.PROFILES,
            WizardStep.HEALTH_CONNECT,
            WizardStep.AUTO_SYNC,
            WizardStep.BACKGROUND,
        )

        optionalSteps.forEach { step ->
            assertTrue(
                "${step.name} should offer Skip when empty",
                SetupWizardProgress.offersSkipLabel(step.index, empty.isComplete(step)),
            )
            assertFalse(
                "${step.name} should offer Next after configuration",
                SetupWizardProgress.offersSkipLabel(step.index, configured.isComplete(step)),
            )
        }
        assertFalse(SetupWizardProgress.offersSkipLabel(WizardStep.WELCOME.index, stepDone = false))
    }

    @Test fun profileAndHealthConnectStepsDetectTheirOwnProgress() {
        val withProfile = WizardStepCompletion(profilesConfigured = true)
        val withHealthPermissions = WizardStepCompletion(healthConnectConfigured = true)

        assertFalse(SetupWizardProgress.offersSkipLabel(
            WizardStep.PROFILES.index,
            withProfile.isComplete(WizardStep.PROFILES),
        ))
        assertFalse(SetupWizardProgress.offersSkipLabel(
            WizardStep.HEALTH_CONNECT.index,
            withHealthPermissions.isComplete(WizardStep.HEALTH_CONNECT),
        ))
    }

    @Test fun setupIsVerifiedOnlyWithKlAndTestedScale() {
        assertTrue(SetupSummary(true, true, false, false).setupVerified)
        assertFalse(SetupSummary(true, false, true, true).setupVerified)
        assertFalse(SetupSummary(false, true, true, true).setupVerified)
        assertEquals(listOf(SetupSummary.Missing.KL, SetupSummary.Missing.SCALE), SetupSummary(false, false, false, false).missing)
        assertEquals(emptyList<SetupSummary.Missing>(), SetupSummary(true, true, false, false).missing)
    }

    @Test fun optionalStepsDoNotAffectVerification() {
        val skipped = SetupSummary(klVerified = true, scaleTested = true, autoSyncOn = false, batteryUnrestricted = false)
        assertTrue(skipped.setupVerified)
    }

    @Test fun samsungDetectionIsCaseInsensitiveAndNullSafe() {
        assertTrue(BackgroundGuidance.isSamsung("samsung"))
        assertTrue(BackgroundGuidance.isSamsung(" SAMSUNG "))
        assertFalse(BackgroundGuidance.isSamsung("Google"))
        assertFalse(BackgroundGuidance.isSamsung(null))
    }

    @Test fun skipLabelMatrixCoversEveryStepWithAndWithoutProgress() {
        val steps = WizardStep.entries
        val progress = mapOf(
            WizardStep.KL to WizardStepCompletion(klVerified = true),
            WizardStep.SCALE to WizardStepCompletion(scaleTested = true),
            WizardStep.PROFILES to WizardStepCompletion(profilesConfigured = true),
            WizardStep.HEALTH_CONNECT to WizardStepCompletion(healthConnectConfigured = true),
            WizardStep.AUTO_SYNC to WizardStepCompletion(autoSyncEnabled = true),
            WizardStep.BACKGROUND to WizardStepCompletion(backgroundUnrestricted = true),
        )
        steps.forEach { step ->
            val untouched = WizardStepCompletion().isComplete(step)
            assertFalse("${step.name} must not look configured when untouched", untouched)
            val expectSkipWhenEmpty = step.optional
            assertEquals(step.name, expectSkipWhenEmpty, SetupWizardProgress.offersSkipLabel(step.index, untouched))
            val own = progress[step]
            if (own != null) {
                assertTrue("${step.name} must be complete after its own setup", own.isComplete(step))
                assertFalse("${step.name} must read Next once configured", SetupWizardProgress.offersSkipLabel(step.index, true))
            }
        }
    }

    @Test fun progressOfOneStepNeverMarksAnotherStepComplete() {
        val owners = mapOf(
            WizardStepCompletion(klVerified = true) to WizardStep.KL,
            WizardStepCompletion(scaleTested = true) to WizardStep.SCALE,
            WizardStepCompletion(profilesConfigured = true) to WizardStep.PROFILES,
            WizardStepCompletion(healthConnectConfigured = true) to WizardStep.HEALTH_CONNECT,
            WizardStepCompletion(autoSyncEnabled = true) to WizardStep.AUTO_SYNC,
            WizardStepCompletion(backgroundUnrestricted = true) to WizardStep.BACKGROUND,
        )
        owners.forEach { (completion, owner) ->
            WizardStep.entries.forEach { step ->
                assertEquals("$owner vs $step", step == owner, completion.isComplete(step))
            }
        }
    }

    @Test fun mandatoryStepsAlwaysReadNext() {
        val all = WizardStepCompletion(true, true, true, true, true, true)
        listOf(WizardStep.LANGUAGE, WizardStep.WELCOME, WizardStep.DONE).forEach {
            assertFalse(SetupWizardProgress.offersSkipLabel(it.index, all.isComplete(it)))
            assertFalse(SetupWizardProgress.offersSkipLabel(it.index, false))
        }
    }

    @Test fun skippingToSummaryRemainsAvailableOnEveryMiddleStep() {
        (WizardStep.WELCOME.index until WizardStep.DONE.index).forEach { assertTrue(SetupWizardProgress.showsSkipToSummary(it)) }
        assertEquals(WizardStep.DONE.index, SetupWizardProgress.summaryStep())
    }

    @Test fun healthConnectNeedsAGrantedWritePermissionNotJustAvailability() {
        val write = setOf("write.weight", "write.fat", "write.hr")
        assertFalse(HealthConnectProgress.writeAccessGranted(emptySet(), write))
        assertFalse("read grants are not export consent", HealthConnectProgress.writeAccessGranted(setOf("read.weight", "read.fat"), write))
        assertFalse(HealthConnectProgress.writeAccessGranted(setOf("android.permission.CAMERA"), write))
        assertFalse("no known write permissions", HealthConnectProgress.writeAccessGranted(setOf("write.weight"), emptySet()))
        assertTrue(HealthConnectProgress.writeAccessGranted(setOf("write.weight"), write))
        assertTrue(HealthConnectProgress.writeAccessGranted(write + "read.weight", write))
    }

    @Test fun profileStepDetectsProfileOrWppMapping() {
        assertFalse(ProfileSetupProgress.configured(0, 0))
        assertTrue(ProfileSetupProgress.configured(1, 0))
        assertTrue(ProfileSetupProgress.configured(0, 1))
        assertTrue(ProfileSetupProgress.configured(2, 3))
    }

    @Test fun withdrawingHealthConnectPermissionsReturnsTheStepToSkip() {
        val write = setOf("write.weight")
        val granted = WizardStepCompletion(healthConnectConfigured = HealthConnectProgress.writeAccessGranted(write, write))
        val revoked = WizardStepCompletion(healthConnectConfigured = HealthConnectProgress.writeAccessGranted(emptySet(), write))
        assertFalse(SetupWizardProgress.offersSkipLabel(WizardStep.HEALTH_CONNECT.index, granted.isComplete(WizardStep.HEALTH_CONNECT)))
        assertTrue(SetupWizardProgress.offersSkipLabel(WizardStep.HEALTH_CONNECT.index, revoked.isComplete(WizardStep.HEALTH_CONNECT)))
    }
}
