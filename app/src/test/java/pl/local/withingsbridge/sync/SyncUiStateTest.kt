package pl.local.withingsbridge.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncUiStateTest {
    @Test
    fun busyOnlyForActivePhases() {
        val idle = setOf(SyncPhase.IDLE, SyncPhase.DONE, SyncPhase.FAILED)
        SyncPhase.values().forEach { phase ->
            assertTrue(phase.name, SyncUiState(phase = phase).isBusy == (phase !in idle))
        }
    }

    @Test
    fun failedStateReportsFailure() {
        assertTrue(SyncUiState(phase = SyncPhase.FAILED, failure = SyncFailure.TIMEOUT).isFailed)
        assertFalse(SyncUiState(phase = SyncPhase.SCANNING).isFailed)
    }
}
