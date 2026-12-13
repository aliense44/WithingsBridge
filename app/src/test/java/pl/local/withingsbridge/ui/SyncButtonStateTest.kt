package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.security.KlStoreStage
import pl.local.withingsbridge.security.KlStoreStatus

class SyncButtonStateTest {
    @Test
    fun missingKlKeepsActionAvailableAndExplainsHowToFixIt() {
        val state = syncButtonState(busy = false, klStatus = KlStoreStatus(KlStoreStage.NOT_SAVED))

        assertTrue(state.enabled)
        assertEquals("Skanuj i synchronizuj", state.label)
        assertTrue(state.hint.orEmpty().contains("Zapisz klucz"))
    }

    @Test
    fun usableKlKeepsSyncActionEnabledWithoutExportSetup() {
        val state = syncButtonState(busy = false, klStatus = KlStoreStatus(KlStoreStage.VERIFIED))

        assertTrue(state.enabled)
        assertEquals("Skanuj i synchronizuj", state.label)
        assertEquals(null, state.hint)
    }

    @Test
    fun busyActionRemainsEnabledAsCancel() {
        val state = syncButtonState(busy = true, klStatus = KlStoreStatus(KlStoreStage.VERIFIED))

        assertTrue(state.enabled)
        assertEquals("Przerwij", state.label)
        assertEquals(null, state.hint)
    }
}
