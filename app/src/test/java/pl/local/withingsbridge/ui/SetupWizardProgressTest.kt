package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SetupWizardProgressTest {
    @Test
    fun navigationMovesWithinTheWizardBounds() {
        assertEquals(0, SetupWizardProgress.previous(0))
        assertEquals(1, SetupWizardProgress.next(0))
        assertEquals(5, SetupWizardProgress.previous(6))
        assertEquals(6, SetupWizardProgress.next(6))
    }
}
