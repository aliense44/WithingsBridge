package pl.local.withingsbridge.data

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.DataInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class WppCaptureStoreResult {
    SAVED,
    DISABLED,
    EMPTY_PAYLOADS,
    TOO_LARGE,
    INVALID_CAPTURE,
    KEY_MISSING,
    KEY_UNAVAILABLE,
    ENCRYPTION_FAILED,
    WRITE_FAILED,
}

enum class WppCaptureExportResult {
    EXPORTED,
    NO_CAPTURE,
    PASSWORD_TOO_SHORT,
    KEY_MISSING,
    KEY_UNAVAILABLE,
    ARCHIVE_CORRUPT,
    EXPORT_FAILED,
}

/**
 * Opt-in, local-only capture of one complete, authenticated WPP stored-list response.
 * Raw payloads may contain private measurements and scale user IDs. This store never accepts BLE handshake data,
 * KL material, challenge/response bytes, account credentials, or Bluetooth addresses.
 */
class WppDiagnosticCaptureStore internal constructor(
    context: Context,
    preferencesName: String,
    directoryName: String,
    private val keyAlias: String,
) {
    constructor(context: Context) : this(
        context = context.applicationContext,
        preferencesName = PREFERENCES,
        directoryName = DIRECTORY_NAME,
        keyAlias = KEY_ALIAS,
    )

    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    private val archive = AtomicFile(File(appContext.noBackupFilesDir, "$directoryName/capture.wppd"))

    /** Presence/format check only. It does not touch the Keystore and is safe for lightweight UI refreshes. */
    val hasCapture: Boolean
        get() = runCatching {
            archive.openRead().use { stream ->
                val size = stream.channel.size()
                if (size !in HEADER_SIZE.toLong()..MAX_ARCHIVE_BYTES.toLong()) return@use false
                val input = DataInputStream(stream)
                val header = ByteArray(WPPD_HEADER.size)
                val iv = ByteArray(IV_LENGTH)
                try {
                    input.readFully(header)
                    input.readFully(iv)
                    header.contentEquals(WPPD_HEADER) && input.available() >= GCM_TAG_LENGTH_BYTES
                } finally {
                    header.fill(0)
                    iv.fill(0)
                }
            }
        }.getOrDefault(false)

    val isEnabled: Boolean
        get() = preferences.getBoolean(KEY_ENABLED, false)

    fun setEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /**
     * Writes one complete stored-list capture using WPPD v1. The caller must pass copied payloads from the completed,
     * post-authentication stored-list response. An existing archive is never overwritten when its Keystore key is
     * missing or unavailable.
     */
    @Synchronized
    fun recordStoredList(
        payloads: List<ByteArray>,
        expectedCount: Int?,
        actualCount: Int,
        objectCount: Int,
    ): WppCaptureStoreResult {
        if (!isEnabled) return WppCaptureStoreResult.DISABLED
        if (payloads.isEmpty()) return WppCaptureStoreResult.EMPTY_PAYLOADS
        if (payloads.size > WppCapturePayloadCodec.MAX_PAYLOADS) return WppCaptureStoreResult.TOO_LARGE
        val payloadBytes = payloads.sumOf { it.size.toLong() }
        if (payloadBytes > WppCapturePayloadCodec.MAX_RAW_PAYLOAD_BYTES) return WppCaptureStoreResult.TOO_LARGE

        val plaintext = try {
            WppCapturePayloadCodec.encode(
                payloads = payloads,
                expectedCount = expectedCount,
                actualCount = actualCount,
                objectCount = objectCount,
            )
        } catch (_: IllegalArgumentException) {
            return WppCaptureStoreResult.INVALID_CAPTURE
        }

        var iv: ByteArray? = null
        var ciphertext: ByteArray? = null
        var output: FileOutputStream? = null
        try {
            val key = keyForNewCapture()
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            try {
                cipher.init(Cipher.ENCRYPT_MODE, key)
            } catch (e: Exception) {
                throw WppCaptureStoreFailure(WppCaptureStoreResult.KEY_UNAVAILABLE, e)
            }
            iv = cipher.iv
            if (iv.size != IV_LENGTH) throw WppCaptureStoreFailure(WppCaptureStoreResult.ENCRYPTION_FAILED)
            cipher.updateAAD(WPPD_HEADER)
            ciphertext = cipher.doFinal(plaintext)

            val parent = archive.baseFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw WppCaptureStoreFailure(WppCaptureStoreResult.WRITE_FAILED)
            }
            try {
                output = archive.startWrite()
                output.write(WPPD_HEADER)
                output.write(iv)
                output.write(ciphertext)
                output.flush()
                archive.finishWrite(output)
                output = null
                return WppCaptureStoreResult.SAVED
            } catch (e: Exception) {
                throw WppCaptureStoreFailure(WppCaptureStoreResult.WRITE_FAILED, e)
            }
        } catch (e: WppCaptureStoreFailure) {
            return e.result
        } catch (_: Exception) {
            return WppCaptureStoreResult.ENCRYPTION_FAILED
        } finally {
            if (output != null) runCatching { archive.failWrite(output) }
            plaintext.fill(0)
            iv?.fill(0)
            ciphertext?.fill(0)
        }
    }

    /** Exports WPPX v1 to a user-selected SAF destination. The password array is always cleared by this method. */
    fun exportEncrypted(uri: Uri, password: CharArray): WppCaptureExportResult =
        exportEncryptedTo(password) { appContext.contentResolver.openOutputStream(uri, "wt") }

    /** Injectable output target for instrumentation tests; production callers should use the SAF Uri overload. */
    @Synchronized
    internal fun exportEncryptedTo(
        password: CharArray,
        openDestination: () -> OutputStream?,
    ): WppCaptureExportResult {
        var stored: ByteArray? = null
        var internalIv: ByteArray? = null
        var internalCiphertext: ByteArray? = null
        var internalPlaintext: ByteArray? = null
        var salt: ByteArray? = null
        var exportIv: ByteArray? = null
        var exportHeader: ByteArray? = null
        var passwordKey: ByteArray? = null
        var exportCiphertext: ByteArray? = null

        try {
            if (password.size < MIN_EXPORT_PASSWORD_LENGTH) return WppCaptureExportResult.PASSWORD_TOO_SHORT
            stored = readArchiveBytes()
            if (stored.size < HEADER_SIZE || !stored.copyOfRange(0, WPPD_HEADER.size).contentEquals(WPPD_HEADER)) {
                return WppCaptureExportResult.ARCHIVE_CORRUPT
            }
            internalIv = stored.copyOfRange(WPPD_HEADER.size, WPPD_HEADER.size + IV_LENGTH)
            internalCiphertext = stored.copyOfRange(WPPD_HEADER.size + IV_LENGTH, stored.size)
            if (internalCiphertext.size < GCM_TAG_LENGTH_BYTES) return WppCaptureExportResult.ARCHIVE_CORRUPT

            val decrypt = Cipher.getInstance(CIPHER_TRANSFORMATION)
            val key = try {
                getExistingKey()
            } catch (e: WppCaptureStoreFailure) {
                return e.toExportResult()
            }
            try {
                decrypt.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, internalIv))
                decrypt.updateAAD(WPPD_HEADER)
                internalPlaintext = decrypt.doFinal(internalCiphertext)
            } catch (_: AEADBadTagException) {
                return WppCaptureExportResult.ARCHIVE_CORRUPT
            } catch (e: Exception) {
                return if (e is WppCaptureStoreFailure) e.toExportResult() else WppCaptureExportResult.KEY_UNAVAILABLE
            }

            // Authenticate the WPPD ciphertext and also validate its versioned plaintext structure before exporting.
            // Clear the temporary per-payload copies; the original plaintext stays in memory only until this method's
            // finally block and is required once for the WPPX encryption step below.
            val decoded = try {
                WppCapturePayloadCodec.decode(internalPlaintext)
            } catch (_: IllegalArgumentException) {
                return WppCaptureExportResult.ARCHIVE_CORRUPT
            }
            decoded.payloads.forEach { it.fill(0) }

            salt = ByteArray(EXPORT_SALT_LENGTH).also(secureRandom::nextBytes)
            exportIv = ByteArray(IV_LENGTH).also(secureRandom::nextBytes)
            exportHeader = WPPX_HEADER + salt + exportIv
            val passwordSpec = PBEKeySpec(password, salt, PBKDF2_ITERATIONS, EXPORT_KEY_BITS)
            try {
                passwordKey = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(passwordSpec).encoded
            } finally {
                passwordSpec.clearPassword()
            }

            val encrypt = Cipher.getInstance(CIPHER_TRANSFORMATION)
            encrypt.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(passwordKey, "AES"),
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, exportIv),
            )
            encrypt.updateAAD(exportHeader)
            exportCiphertext = encrypt.doFinal(internalPlaintext)

            val destination = openDestination() ?: return WppCaptureExportResult.EXPORT_FAILED
            destination.use { output ->
                output.write(exportHeader)
                output.write(exportCiphertext)
                output.flush()
            }
            return WppCaptureExportResult.EXPORTED
        } catch (e: WppCaptureStoreFailure) {
            return e.toExportResult()
        } catch (_: Exception) {
            return WppCaptureExportResult.EXPORT_FAILED
        } finally {
            stored?.fill(0)
            internalIv?.fill(0)
            internalCiphertext?.fill(0)
            internalPlaintext?.fill(0)
            salt?.fill(0)
            exportIv?.fill(0)
            exportHeader?.fill(0)
            passwordKey?.fill(0)
            exportCiphertext?.fill(0)
            password.fill('\u0000')
        }
    }

    private fun readArchiveBytes(): ByteArray {
        val stream = try {
            archive.openRead()
        } catch (e: FileNotFoundException) {
            throw WppCaptureStoreFailure(WppCaptureStoreResult.WRITE_FAILED, e)
        }
        stream.use { input ->
            val size = input.channel.size()
            if (size !in HEADER_SIZE.toLong()..MAX_ARCHIVE_BYTES.toLong()) {
                throw WppCaptureStoreFailure(WppCaptureStoreResult.WRITE_FAILED)
            }
            return ByteArray(size.toInt()).also { bytes -> DataInputStream(input).readFully(bytes) }
        }
    }

    /** If a previous WPPD exists, this path is deliberately read-only with respect to its key. */
    private fun keyForNewCapture(): SecretKey {
        if (archiveArtifactsExist()) {
            try {
                // AtomicFile.openRead() restores a pending .bak before the next write.
                archive.openRead().use { }
            } catch (e: Exception) {
                throw WppCaptureStoreFailure(WppCaptureStoreResult.WRITE_FAILED, e)
            }
            return getExistingKey()
        }
        return getOrCreateKey()
    }

    private fun archiveArtifactsExist(): Boolean {
        val base = archive.baseFile
        return base.exists() || File(base.path + ".bak").exists() || File(base.path + ".new").exists()
    }

    private fun getExistingKey(): SecretKey {
        val store = loadKeyStore()
        return try {
            if (!store.containsAlias(keyAlias)) {
                throw WppCaptureStoreFailure(WppCaptureStoreResult.KEY_MISSING)
            }
            store.getKey(keyAlias, null) as? SecretKey
                ?: throw WppCaptureStoreFailure(WppCaptureStoreResult.KEY_UNAVAILABLE)
        } catch (e: WppCaptureStoreFailure) {
            throw e
        } catch (e: KeyPermanentlyInvalidatedException) {
            throw WppCaptureStoreFailure(WppCaptureStoreResult.KEY_UNAVAILABLE, e)
        } catch (e: UnrecoverableKeyException) {
            throw WppCaptureStoreFailure(WppCaptureStoreResult.KEY_UNAVAILABLE, e)
        } catch (e: Exception) {
            throw WppCaptureStoreFailure(WppCaptureStoreResult.KEY_UNAVAILABLE, e)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val store = loadKeyStore()
        return try {
            if (store.containsAlias(keyAlias)) return getExistingKey()
            val generator = KeyGenerator.getInstance("AES", ANDROID_KEY_STORE)
            generator.init(
                KeyGenParameterSpec.Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generator.generateKey()
        } catch (e: WppCaptureStoreFailure) {
            throw e
        } catch (e: Exception) {
            throw WppCaptureStoreFailure(WppCaptureStoreResult.KEY_UNAVAILABLE, e)
        }
    }

    private fun loadKeyStore(): KeyStore = try {
        KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
    } catch (e: Exception) {
        throw WppCaptureStoreFailure(WppCaptureStoreResult.KEY_UNAVAILABLE, e)
    }

    private fun WppCaptureStoreFailure.toExportResult(): WppCaptureExportResult = when (result) {
        WppCaptureStoreResult.KEY_MISSING -> WppCaptureExportResult.KEY_MISSING
        WppCaptureStoreResult.KEY_UNAVAILABLE -> WppCaptureExportResult.KEY_UNAVAILABLE
        WppCaptureStoreResult.WRITE_FAILED -> WppCaptureExportResult.NO_CAPTURE
        else -> WppCaptureExportResult.ARCHIVE_CORRUPT
    }

    private class WppCaptureStoreFailure(
        val result: WppCaptureStoreResult,
        cause: Throwable? = null,
    ) : IllegalStateException(result.name, cause)

    companion object {
        private const val PREFERENCES = "withings_bridge_wpp_diagnostics"
        private const val KEY_ENABLED = "capture_enabled"
        private const val DIRECTORY_NAME = "wpp-diagnostics"
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "withings_bridge_wpp_capture_v1"
        private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH = 12
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val GCM_TAG_LENGTH_BYTES = GCM_TAG_LENGTH_BITS / 8
        private const val MIN_EXPORT_PASSWORD_LENGTH = 12
        private const val EXPORT_SALT_LENGTH = 16
        private const val PBKDF2_ITERATIONS = 310_000
        private const val EXPORT_KEY_BITS = 256
        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        private val WPPD_HEADER = byteArrayOf(0x57, 0x50, 0x50, 0x44, 0x01) // WPPD v1
        private val WPPX_HEADER = byteArrayOf(0x57, 0x50, 0x50, 0x58, 0x01) // WPPX v1
        private val secureRandom = SecureRandom()
        private const val HEADER_SIZE = 5 + IV_LENGTH + GCM_TAG_LENGTH_BYTES
        private const val MAX_ARCHIVE_BYTES = WppCapturePayloadCodec.MAX_ENCODED_BYTES + HEADER_SIZE
    }
}
