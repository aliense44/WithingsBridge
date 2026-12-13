package pl.local.withingsbridge.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.R

class KlStoreStatusTest {
    @Test
    fun onlyVerifiedStatusIsUsable() {
        KlStoreStage.entries.filterNot { it == KlStoreStage.VERIFIED }.forEach { stage ->
            assertFalse(KlStoreStatus(stage).usable)
        }
        assertTrue(KlStoreStatus(KlStoreStage.VERIFIED).usable)
    }

    @Test
    fun readBackFailureNamesUnderlyingStageWithoutSecretMaterial() {
        val status = KlStoreStatus(
            stage = KlStoreStage.READ_BACK_FAILED,
            exceptionType = "AEADBadTagException",
            readBackStage = KlStoreStage.DECRYPTION_FAILED,
        )

        assertEquals(R.string.kl_status_read_back_failed, status.messageRes())
        assertTrue(status.messageDetail().contains("DECRYPTION_FAILED"))
        assertTrue(status.diagnosticMessage().contains("AEADBadTagException"))
        assertFalse(status.diagnosticMessage().contains("0123456789ABCDEF"))
    }
}
