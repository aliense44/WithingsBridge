package pl.local.withingsbridge.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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

        assertTrue(status.userMessage().contains("kontrolny odczyt"))
        assertTrue(status.diagnosticMessage().contains("AEADBadTagException"))
        assertFalse(status.diagnosticMessage().contains("0123456789ABCDEF"))
    }
}
