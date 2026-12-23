package pl.local.withingsbridge.data

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WppDiagnosticCaptureStoreInstrumentedTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun captureIsOptInEncryptedAndStoredOutsideBackup() {
        val scope = testScope()
        val store = newStore(scope)
        try {
            assertFalse(store.isEnabled)
            assertEquals(WppCaptureStoreResult.DISABLED, store.recordStoredList(samplePayloads(), 2, 2, 5))
            assertFalse(store.hasCapture)
            assertFalse(keyStore().containsAlias(scope.keyAlias))

            store.setEnabled(true)
            assertEquals(WppCaptureStoreResult.SAVED, store.recordStoredList(samplePayloads(), 2, 2, 5))
            assertTrue(store.hasCapture)

            val archive = archiveFile(scope)
            assertTrue(archive.isFile)
            val bytes = archive.readBytes()
            assertTrue(bytes.size > 33)
            assertArrayEquals(byteArrayOf(0x57, 0x50, 0x50, 0x44, 0x01), bytes.copyOfRange(0, 5))
            assertFalse(containsSubsequence(bytes, samplePayloads().flatMap { it.toList() }.toByteArray()))
            bytes.fill(0)
        } finally {
            cleanup(scope)
        }
    }

    @Test
    fun missingKeystoreKeyDoesNotReplaceOrRecreateAnExistingArchive() {
        val scope = testScope()
        val store = newStore(scope)
        try {
            store.setEnabled(true)
            assertEquals(WppCaptureStoreResult.SAVED, store.recordStoredList(samplePayloads(), 2, 2, 5))
            val before = archiveFile(scope).readBytes()

            keyStore().deleteEntry(scope.keyAlias)
            assertEquals(
                WppCaptureStoreResult.KEY_MISSING,
                store.recordStoredList(samplePayloads(), 3, 2, 5),
            )
            assertArrayEquals(before, archiveFile(scope).readBytes())
            assertFalse(keyStore().containsAlias(scope.keyAlias))
            before.fill(0)
        } finally {
            cleanup(scope)
        }
    }

    @Test
    fun atomicFileBackupIsRecoveredBeforeArchiveRead() {
        val scope = testScope()
        val store = newStore(scope)
        try {
            store.setEnabled(true)
            assertEquals(WppCaptureStoreResult.SAVED, store.recordStoredList(samplePayloads(), 2, 2, 5))
            val archive = archiveFile(scope)
            val validBytes = archive.readBytes()
            File(archive.path + ".bak").writeBytes(validBytes)
            archive.writeBytes(byteArrayOf(0x00, 0x01, 0x02))

            assertTrue(store.hasCapture)
            assertArrayEquals(validBytes, archive.readBytes())
            assertFalse(File(archive.path + ".bak").exists())
            validBytes.fill(0)
        } finally {
            cleanup(scope)
        }
    }

    @Test
    fun portableExportUsesWppxV1AndCanBeDecryptedWithTheChosenPassword() {
        val scope = testScope()
        val store = newStore(scope)
        try {
            store.setEnabled(true)
            assertEquals(WppCaptureStoreResult.SAVED, store.recordStoredList(samplePayloads(), 2, 2, 5))

            val tooShort = "short".toCharArray()
            assertEquals(
                WppCaptureExportResult.PASSWORD_TOO_SHORT,
                store.exportEncryptedTo(tooShort) { ByteArrayOutputStream() },
            )
            assertTrue(tooShort.all { it == '\u0000' })

            val password = "wppx-export-password-2026".toCharArray()
            val output = ByteArrayOutputStream()
            assertEquals(WppCaptureExportResult.EXPORTED, store.exportEncryptedTo(password) { output })
            assertTrue(password.all { it == '\u0000' })

            val wppx = output.toByteArray()
            val wppxHeaderSize = 5 + EXPORT_SALT_LENGTH + IV_LENGTH
            assertTrue(wppx.size > wppxHeaderSize + GCM_TAG_LENGTH_BYTES)
            assertArrayEquals(byteArrayOf(0x57, 0x50, 0x50, 0x58, 0x01), wppx.copyOfRange(0, 5))

            val salt = wppx.copyOfRange(5, 5 + EXPORT_SALT_LENGTH)
            val iv = wppx.copyOfRange(5 + EXPORT_SALT_LENGTH, wppxHeaderSize)
            val ciphertext = wppx.copyOfRange(wppxHeaderSize, wppx.size)
            val aad = wppx.copyOfRange(0, wppxHeaderSize)
            val passphrase = "wppx-export-password-2026".toCharArray()
            val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, EXPORT_KEY_BITS)
            val keyBytes = try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
                passphrase.fill('\u0000')
            }
            val clear = try {
                Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
                    updateAAD(aad)
                    doFinal(ciphertext)
                }
            } finally {
                keyBytes.fill(0)
                salt.fill(0)
                iv.fill(0)
                ciphertext.fill(0)
                aad.fill(0)
                wppx.fill(0)
            }
            try {
                val decoded = WppCapturePayloadCodec.decode(clear)
                assertEquals(2, decoded.expectedCount)
                assertEquals(2, decoded.actualCount)
                assertEquals(5, decoded.objectCount)
                assertEquals(3, decoded.payloads.size)
                samplePayloads().zip(decoded.payloads).forEach { (expected, actual) -> assertArrayEquals(expected, actual) }
                decoded.payloads.forEach { it.fill(0) }
            } finally {
                clear.fill(0)
            }
        } finally {
            cleanup(scope)
        }
    }

    @Test
    fun portableExportReportsMissingKeystoreKeyAndClearsPassword() {
        val scope = testScope()
        val store = newStore(scope)
        try {
            store.setEnabled(true)
            assertEquals(WppCaptureStoreResult.SAVED, store.recordStoredList(samplePayloads(), 2, 2, 5))
            keyStore().deleteEntry(scope.keyAlias)

            val password = "wppx-export-password".toCharArray()
            assertEquals(
                WppCaptureExportResult.KEY_MISSING,
                store.exportEncryptedTo(password) { ByteArrayOutputStream() },
            )
            assertTrue(password.all { it == '\u0000' })
            assertFalse(keyStore().containsAlias(scope.keyAlias))
            assertTrue(store.hasCapture)
        } finally {
            cleanup(scope)
        }
    }

    @Test
    fun rejectsOverLimitPayloadsWithoutCreatingArchiveOrKeystoreKey() {
        val scope = testScope()
        val store = newStore(scope)
        try {
            store.setEnabled(true)
            val oversized = listOf(ByteArray(WppCapturePayloadCodec.MAX_RAW_PAYLOAD_BYTES + 1))
            assertEquals(WppCaptureStoreResult.TOO_LARGE, store.recordStoredList(oversized, null, 0, 0))
            val tooMany = List(WppCapturePayloadCodec.MAX_PAYLOADS + 1) { byteArrayOf() }
            assertEquals(WppCaptureStoreResult.TOO_LARGE, store.recordStoredList(tooMany, null, 0, 0))
            assertFalse(store.hasCapture)
            assertFalse(keyStore().containsAlias(scope.keyAlias))
        } finally {
            cleanup(scope)
        }
    }

    @Test
    fun authenticatedCiphertextCorruptionIsReportedAsCorruptArchive() {
        val scope = testScope()
        val store = newStore(scope)
        try {
            store.setEnabled(true)
            assertEquals(WppCaptureStoreResult.SAVED, store.recordStoredList(samplePayloads(), 2, 2, 5))
            val archive = archiveFile(scope)
            val bytes = archive.readBytes()
            bytes[bytes.lastIndex] = (bytes.last().toInt() xor 0x01).toByte()
            archive.writeBytes(bytes)

            val password = "wppx-export-password".toCharArray()
            assertEquals(
                WppCaptureExportResult.ARCHIVE_CORRUPT,
                store.exportEncryptedTo(password) { ByteArrayOutputStream() },
            )
            assertTrue(password.all { it == '\u0000' })
            bytes.fill(0)
        } finally {
            cleanup(scope)
        }
    }

    private fun newStore(scope: TestScope) = WppDiagnosticCaptureStore(
        context = context,
        preferencesName = scope.preferencesName,
        directoryName = scope.directoryName,
        keyAlias = scope.keyAlias,
    )

    private fun testScope() = TestScope(
        preferencesName = "wpp-capture-prefs-${UUID.randomUUID()}",
        directoryName = "wpp-capture-test-${UUID.randomUUID()}",
        keyAlias = "withings-bridge-wpp-test-${UUID.randomUUID()}",
    )

    private fun cleanup(scope: TestScope) {
        runCatching { keyStore().deleteEntry(scope.keyAlias) }
        context.getSharedPreferences(scope.preferencesName, Context.MODE_PRIVATE).edit().clear().commit()
        context.deleteSharedPreferences(scope.preferencesName)
        File(context.noBackupFilesDir, scope.directoryName).deleteRecursively()
    }

    private fun archiveFile(scope: TestScope) = File(context.noBackupFilesDir, "${scope.directoryName}/capture.wppd")

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun samplePayloads() = listOf(
        byteArrayOf(0x01, 0x16, 0x00, 0x00),
        byteArrayOf(0x01, 0x17, 0x00, 0x03, 0x01, 0x02, 0x03),
        byteArrayOf(0x01, 0x00, 0x00, 0x00),
    )

    private fun containsSubsequence(source: ByteArray, target: ByteArray): Boolean {
        if (target.isEmpty() || target.size > source.size) return false
        return (0..source.size - target.size).any { start ->
            target.indices.all { offset -> source[start + offset] == target[offset] }
        }
    }

    private data class TestScope(
        val preferencesName: String,
        val directoryName: String,
        val keyAlias: String,
    )

    companion object {
        private const val EXPORT_SALT_LENGTH = 16
        private const val IV_LENGTH = 12
        private const val GCM_TAG_LENGTH_BYTES = 16
        private const val PBKDF2_ITERATIONS = 310_000
        private const val EXPORT_KEY_BITS = 256
    }
}
