package pl.local.withingsbridge.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.crypto.SecretKeyFactory

/**
 * Opt-in, local-only capture of the WPP stored-measurement response.
 *
 * The archive contains raw stored-list TLV payloads, which can include sensitive measurements and scale user IDs, plus
 * session counts. It never receives a Bluetooth address, KL, challenge, authentication response, account key, or any
 * other credential.
 */
class WppDiagnosticCaptureStore(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val archive = AtomicFile(File(appContext.noBackupFilesDir, "wpp-diagnostics/capture.wppd"))

    val isEnabled: Boolean
        get() = preferences.getBoolean(KEY_ENABLED, false)

    val hasCapture: Boolean
        get() = runCatching { archive.openRead().use { it.available() > HEADER_SIZE } }.getOrDefault(false)

    fun setEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /**
     * Persists one complete stored-list session. The caller must pass only the post-authentication measurement-list
     * payloads, never general BLE notifications. A single latest capture is retained to bound storage and exposure.
     */
    @Synchronized
    fun recordStoredList(
        payloads: List<ByteArray>,
        expectedCount: Int?,
        actualCount: Int,
        objectCount: Int,
    ): Boolean {
        if (!isEnabled || payloads.isEmpty()) return false
        val payloadBytes = payloads.sumOf { it.size.toLong() }
        if (payloadBytes > MAX_CAPTURE_BYTES || payloads.size > MAX_PAYLOADS) return false

        val plain = encodePayloads(payloads, expectedCount, actualCount, objectCount)
        if (plain.size > MAX_CAPTURE_BYTES + METADATA_ALLOWANCE) {
            plain.fill(0)
            return false
        }

        var encrypted: ByteArray? = null
        var output: FileOutputStream? = null
        try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            cipher.updateAAD(HEADER)
            encrypted = cipher.doFinal(plain)
            val iv = cipher.iv
            require(iv.size == IV_LENGTH) { "Unexpected AES-GCM IV length." }

            archive.baseFile.parentFile?.mkdirs()
            output = archive.startWrite()
            output.write(HEADER)
            output.write(iv)
            output.write(encrypted)
            archive.finishWrite(output)
            output = null
            return true
        } catch (_: Exception) {
            output?.let { runCatching { archive.failWrite(it) } }
            return false
        } finally {
            plain.fill(0)
            encrypted?.fill(0)
        }
    }

    /**
     * Exports a password-encrypted, portable copy. The at-rest archive remains Keystore-encrypted; this export can be
     * decrypted on another machine only with the passphrase chosen by the user. The passphrase is never persisted.
     */
    @Synchronized
    fun exportEncrypted(uri: Uri, password: CharArray): Boolean {
        if (!hasCapture || password.size < MIN_EXPORT_PASSWORD_LENGTH) {
            password.fill('\u0000')
            return false
        }
        var internalPlain: ByteArray? = null
        var externalCiphertext: ByteArray? = null
        var passwordKey: ByteArray? = null
        try {
            val stored = archive.openRead().use { it.readBytes() }
            require(stored.size > HEADER_SIZE && stored.size <= MAX_CAPTURE_BYTES + METADATA_ALLOWANCE + HEADER_SIZE)
            require(stored.copyOfRange(0, HEADER.size).contentEquals(HEADER))
            val internalIv = stored.copyOfRange(HEADER.size, HEADER.size + IV_LENGTH)
            val internalEncrypted = stored.copyOfRange(HEADER.size + IV_LENGTH, stored.size)
            val decrypt = Cipher.getInstance(CIPHER_TRANSFORMATION)
            decrypt.init(Cipher.DECRYPT_MODE, getExistingKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, internalIv))
            decrypt.updateAAD(HEADER)
            internalPlain = decrypt.doFinal(internalEncrypted)
            stored.fill(0)
            internalIv.fill(0)
            internalEncrypted.fill(0)

            val salt = ByteArray(EXPORT_SALT_LENGTH).also(SecureRandom()::nextBytes)
            val iv = ByteArray(IV_LENGTH).also(SecureRandom()::nextBytes)
            val exportHeader = EXPORT_HEADER + salt + iv
            val spec = PBEKeySpec(password, salt, PBKDF2_ITERATIONS, EXPORT_KEY_BITS)
            passwordKey = try {
                SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
            val encrypt = Cipher.getInstance(CIPHER_TRANSFORMATION)
            encrypt.init(Cipher.ENCRYPT_MODE, SecretKeySpec(passwordKey, "AES"), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            encrypt.updateAAD(exportHeader)
            externalCiphertext = encrypt.doFinal(internalPlain)

            appContext.contentResolver.openOutputStream(uri, "wt")?.use { destination ->
                destination.write(exportHeader)
                destination.write(externalCiphertext)
                destination.flush()
            } ?: return false
            salt.fill(0)
            iv.fill(0)
            exportHeader.fill(0)
            return true
        } catch (_: Exception) {
            return false
        } finally {
            internalPlain?.fill(0)
            externalCiphertext?.fill(0)
            passwordKey?.fill(0)
            password.fill('\u0000')
        }
    }

    private fun encodePayloads(
        payloads: List<ByteArray>,
        expectedCount: Int?,
        actualCount: Int,
        objectCount: Int,
    ): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            out.writeInt(FORMAT_VERSION)
            out.writeLong(System.currentTimeMillis())
            out.writeInt(expectedCount ?: -1)
            out.writeInt(actualCount)
            out.writeInt(objectCount)
            out.writeInt(payloads.size)
            payloads.forEach { payload ->
                out.writeInt(payload.size)
                out.write(payload)
            }
        }
        return buffer.toByteArray()
    }

    private fun getExistingKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        check(keyStore.containsAlias(KEY_ALIAS)) { "WPP diagnostic Keystore key is missing." }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            ?: error("WPP diagnostic Keystore key is unavailable.")
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
                ?: error("WPP diagnostic Keystore key is unavailable.")
        }
        val generator = KeyGenerator.getInstance("AES", ANDROID_KEY_STORE)
        generator.init(
            android.security.keystore.KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                    android.security.keystore.KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val PREFERENCES = "withings_bridge_wpp_diagnostics"
        private const val KEY_ENABLED = "capture_enabled"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "withings_bridge_wpp_capture_v1"
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val FORMAT_VERSION = 1
        private const val MIN_EXPORT_PASSWORD_LENGTH = 12
        private const val EXPORT_SALT_LENGTH = 16
        private const val PBKDF2_ITERATIONS = 310_000
        private const val EXPORT_KEY_BITS = 256
        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        private val EXPORT_HEADER = byteArrayOf(0x57, 0x50, 0x50, 0x58, 0x01) // "WPPX", portable export v1
        private const val MAX_CAPTURE_BYTES = 2 * 1024 * 1024
        private const val MAX_PAYLOADS = 4096
        private const val METADATA_ALLOWANCE = 64 * 1024
        private val HEADER = byteArrayOf(0x57, 0x50, 0x50, 0x44, 0x01) // "WPPD", container version 1
        private const val HEADER_SIZE = 5 + IV_LENGTH + 16 // header + IV + GCM tag
    }
}
