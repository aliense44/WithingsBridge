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

    @Test fun optionalStepsOfferSkipUntilDone() {
        assertTrue(SetupWizardProgress.offersSkipLabel(WizardStep.BACKGROUND.index, stepDone = false))
        assertFalse(SetupWizardProgress.offersSkipLabel(WizardStep.BACKGROUND.index, stepDone = true))
        assertFalse(SetupWizardProgress.offersSkipLabel(WizardStep.WELCOME.index, stepDone = false))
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
}
