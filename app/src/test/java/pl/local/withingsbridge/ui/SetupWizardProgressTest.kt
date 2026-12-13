package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SetupWizardProgressTest {
    @Test
    fun navigationMovesWithinTheWizardBounds() {
        assertEquals(0, SetupWizardProgress.previous(0))
        assertEquals(1, SetupWizardProgress.next(0))
        assertEquals(7, SetupWizardProgress.previous(8))
        assertEquals(8, SetupWizardProgress.next(8))
        assertEquals(8, SetupWizardProgress.LAST_STEP)
    }
}
