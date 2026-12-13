package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.R
import pl.local.withingsbridge.security.KlStoreStage
import pl.local.withingsbridge.security.KlStoreStatus

class SyncButtonStateTest {
    @Test
    fun missingKlKeepsActionAvailableAndExplainsHowToFixIt() {
        val state = syncButtonState(busy = false, klStatus = KlStoreStatus(KlStoreStage.NOT_SAVED))

        assertTrue(state.enabled)
        assertEquals(R.string.sync_action_start, state.labelRes)
        assertEquals(KlStoreStage.NOT_SAVED, state.hintStatus?.stage)
    }

    @Test
    fun usableKlKeepsSyncActionEnabledWithoutExportSetup() {
        val state = syncButtonState(busy = false, klStatus = KlStoreStatus(KlStoreStage.VERIFIED))

        assertTrue(state.enabled)
        assertEquals(R.string.sync_action_start, state.labelRes)
        assertEquals(null, state.hintStatus)
    }

    @Test
    fun busyActionRemainsEnabledAsCancel() {
        val state = syncButtonState(busy = true, klStatus = KlStoreStatus(KlStoreStage.VERIFIED))

        assertTrue(state.enabled)
        assertEquals(R.string.sync_action_cancel, state.labelRes)
        assertEquals(null, state.hintStatus)
    }
}
