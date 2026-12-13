package pl.local.withingsbridge.security

import android.app.Application
import android.content.Context
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import pl.local.withingsbridge.ui.BridgeViewModel
import java.security.KeyStore
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LocalSecretStoreInstrumentedTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun savesAndReadsWithRealAndroidKeystoreOnSameInstance() {
        val scope = testScope()
        val store = LocalSecretStore(context, scope.preferences, scope.alias)
        try {
            val input = testKl()
            val saveStatus = store.save(input)
            input.fill('\u0000')

            assertEquals(KlStoreStage.VERIFIED, saveStatus.stage)
            val restored = store.read()
            try {
                assertTrue(restored.contentEquals(testKl()))
            } finally {
                restored.fill('\u0000')
            }
            assertEquals(KlStoreStage.VERIFIED, store.inspect().stage)
        } finally {
            store.remove()
        }
    }

    @Test
    fun newStoreInstanceReadsPersistedCiphertextAndReloadsVerifiedState() {
        val scope = testScope()
        val firstInstance = LocalSecretStore(context, scope.preferences, scope.alias)
        val secondInstance = LocalSecretStore(context, scope.preferences, scope.alias)
        try {
            val input = testKl()
            val result = firstInstance.save(input)
            input.fill('\u0000')

            assertEquals(KlStoreStage.VERIFIED, result.stage)
            assertEquals(KlStoreStage.VERIFIED, secondInstance.inspect().stage)
            val restored = secondInstance.read()
            try {
                assertTrue(restored.contentEquals(testKl()))
            } finally {
                restored.fill('\u0000')
            }
        } finally {
            firstInstance.remove()
        }
    }

    @Test
    fun missingKeystoreAliasIsReportedWithoutRegeneratingOrDeletingCiphertext() {
        val scope = testScope()
        val store = LocalSecretStore(context, scope.preferences, scope.alias)
        val preferences = context.getSharedPreferences(scope.preferences, Context.MODE_PRIVATE)
        try {
            val input = testKl()
            assertEquals(KlStoreStage.VERIFIED, store.save(input).stage)
            input.fill('\u0000')
            val ciphertextBefore = preferences.getString("encrypted_kl", null)
            assertNotNull(ciphertextBefore)

            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            keyStore.deleteEntry(scope.alias)
            val result = store.inspect()

            assertEquals(KlStoreStage.KEYSTORE_KEY_MISSING, result.stage)
            assertEquals(ciphertextBefore, preferences.getString("encrypted_kl", null))
            assertFalse(KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.containsAlias(scope.alias))
        } finally {
            store.remove()
        }
    }

    @Test
    fun rejectsInvalidFormatBeforeWriting() {
        val storage = MemoryCiphertextStorage()
        val store = LocalSecretStore(storage, "test-invalid-${UUID.randomUUID()}")
        val result = store.save("not-a-valid-kl".toCharArray())

        assertEquals(KlStoreStage.INVALID_FORMAT, result.stage)
        assertFalse(storage.wasWritten)
    }

    @Test
    fun reportsSuccessfulWriteWhoseControlReadFails() {
        val scope = testScope()
        val storage = CorruptOnReadCiphertextStorage()
        val store = LocalSecretStore(storage, scope.alias)
        try {
            val input = testKl()
            val result = store.save(input)
            input.fill('\u0000')

            assertEquals(KlStoreStage.READ_BACK_FAILED, result.stage)
            assertEquals(KlStoreStage.DECRYPTION_FAILED, result.readBackStage)
            assertTrue(result.exceptionType in setOf("AEADBadTagException", "BadPaddingException"))
            assertNotNull(storage.persistedCiphertext)
            assertEquals(KlStoreStage.DECRYPTION_FAILED, store.inspect().stage)
        } finally {
            store.remove()
        }
    }

    @Test
    fun viewModelPublishesVerifiedStateImmediatelyAfterSave() {
        val scope = testScope()
        val store = LocalSecretStore(context, scope.preferences, scope.alias)
        val application = context.applicationContext as Application
        val viewModel = BridgeViewModel(application, store)
        try {
            assertEquals(KlStoreStage.NOT_SAVED, viewModel.klStatus.value.stage)
            viewModel.saveKl(testKl())

            assertEquals(KlStoreStage.VERIFIED, viewModel.klStatus.value.stage)
            assertTrue(viewModel.klStatus.value.usable)
            assertTrue(viewModel.keyMessage.value.orEmpty().contains("zweryfikowano"))
        } finally {
            store.remove()
        }
    }

    @Test
    fun recreatedViewModelLoadsPreviouslyVerifiedState() {
        val scope = testScope()
        val originalStore = LocalSecretStore(context, scope.preferences, scope.alias)
        val application = context.applicationContext as Application
        try {
            val input = testKl()
            assertEquals(KlStoreStage.VERIFIED, originalStore.save(input).stage)
            input.fill('\u0000')

            val recreatedViewModel = BridgeViewModel(
                application,
                LocalSecretStore(context, scope.preferences, scope.alias),
            )
            assertEquals(KlStoreStage.VERIFIED, recreatedViewModel.klStatus.value.stage)
            assertTrue(recreatedViewModel.klStatus.value.usable)
        } finally {
            originalStore.remove()
        }
    }

    @Test
    fun viewModelDoesNotReportSuccessWhenReadBackFails() {
        val scope = testScope()
        val store = LocalSecretStore(CorruptOnReadCiphertextStorage(), scope.alias)
        val application = context.applicationContext as Application
        val viewModel = BridgeViewModel(application, store)
        try {
            viewModel.saveKl(testKl())

            assertFalse(viewModel.klStatus.value.usable)
            assertEquals(KlStoreStage.DECRYPTION_FAILED, viewModel.klStatus.value.stage)
            assertTrue(viewModel.keyMessage.value.orEmpty().contains("kontrolny odczyt"))
        } finally {
            store.remove()
        }
    }

    private fun testScope(): TestScope = TestScope(
        preferences = "kl-test-prefs-${UUID.randomUUID()}",
        alias = "withings-bridge-test-${UUID.randomUUID()}",
    )

    private fun testKl(): CharArray = ("aB9sZ!".repeat(5) + "Q7").toCharArray()

    private data class TestScope(val preferences: String, val alias: String)

    private open class MemoryCiphertextStorage : KlCiphertextStorage {
        var persistedCiphertext: String? = null
        var wasWritten: Boolean = false
            private set

        override fun read(): String? = persistedCiphertext
        override fun write(value: String): Boolean {
            wasWritten = true
            persistedCiphertext = value
            return true
        }
        override fun remove(): Boolean {
            persistedCiphertext = null
            return true
        }
    }

    private class CorruptOnReadCiphertextStorage : MemoryCiphertextStorage() {
        override fun read(): String? {
            val encoded = persistedCiphertext ?: return null
            val bytes = Base64.decode(encoded, Base64.NO_WRAP)
            bytes[12] = (bytes[12].toInt() xor 1).toByte()
            return Base64.encodeToString(bytes, Base64.NO_WRAP)
        }
    }
}
