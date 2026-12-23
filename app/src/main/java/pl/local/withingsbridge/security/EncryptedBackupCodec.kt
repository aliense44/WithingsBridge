package pl.local.withingsbridge.security

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-encrypted container for user-initiated portable backups.
 *
 * The payload is opaque to this class. Callers must validate its schema and apply imports
 * transactionally. No Android Keystore key is included: the backup password derives a
 * portable AES key so a backup can be restored on a different device.
 */
internal object EncryptedBackupCodec {
    private const val MAGIC = 0x5742424B // WBBK
    private const val FORMAT_VERSION = 1
    private const val ITERATIONS = 310_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val MIN_PASSWORD_CHARS = 12
    private const val MAX_PAYLOAD_BYTES = 32 * 1024 * 1024
    private const val MAX_ENVELOPE_BYTES = MAX_PAYLOAD_BYTES + 128

    fun encrypt(payload: ByteArray, password: CharArray): ByteArray {
        return try {
            require(password.size >= MIN_PASSWORD_CHARS) { "Backup password must contain at least 12 characters." }
            require(payload.isNotEmpty() && payload.size <= MAX_PAYLOAD_BYTES) { "Backup payload size is invalid." }
            val salt = ByteArray(SALT_BYTES)
            val iv = ByteArray(IV_BYTES)
            try {
                SecureRandom().nextBytes(salt)
                SecureRandom().nextBytes(iv)
                val key = deriveKey(password, salt)
                try {
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
                    cipher.updateAAD(aad(FORMAT_VERSION))
                    val ciphertext = cipher.doFinal(payload)
                    try {
                        ByteArrayOutputStream().use { buffer ->
                            DataOutputStream(buffer).use { out ->
                                out.writeInt(MAGIC)
                                out.writeInt(FORMAT_VERSION)
                                out.writeInt(ITERATIONS)
                                out.writeByte(SALT_BYTES)
                                out.writeByte(IV_BYTES)
                                out.writeInt(ciphertext.size)
                                out.write(salt)
                                out.write(iv)
                                out.write(ciphertext)
                            }
                            buffer.toByteArray()
                        }
                    } finally {
                        ciphertext.fill(0)
                    }
                } finally {
                    key.fill(0)
                }
            } finally {
                salt.fill(0)
                iv.fill(0)
            }
        } finally {
            password.fill('\u0000')
        }
    }

    fun decrypt(envelope: ByteArray, password: CharArray): ByteArray {
        return try {
            require(password.size >= MIN_PASSWORD_CHARS) { "Backup password must contain at least 12 characters." }
            require(envelope.size in 32..MAX_ENVELOPE_BYTES) { "Backup file size is invalid." }
            val input = DataInputStream(ByteArrayInputStream(envelope))
            val magic = input.readInt()
            require(magic == MAGIC) { "This is not a Withings Bridge encrypted backup." }
            val version = input.readInt()
            require(version == FORMAT_VERSION) { "Unsupported backup format version." }
            val iterations = input.readInt()
            require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Unsupported backup KDF parameters." }
            val saltLength = input.readUnsignedByte()
            val ivLength = input.readUnsignedByte()
            val cipherLength = input.readInt()
            require(saltLength == SALT_BYTES && ivLength == IV_BYTES) { "Invalid backup header." }
            require(cipherLength in 16..(MAX_PAYLOAD_BYTES + 16)) { "Invalid encrypted payload length." }
            require(envelope.size == 4 + 4 + 4 + 1 + 1 + 4 + saltLength + ivLength + cipherLength) {
                "Backup file is truncated or contains trailing data."
            }

            val salt = ByteArray(saltLength)
            val iv = ByteArray(ivLength)
            val ciphertext = ByteArray(cipherLength)
            try {
                input.readFully(salt)
                input.readFully(iv)
                input.readFully(ciphertext)
                val key = deriveKey(password, salt, iterations)
                try {
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
                    cipher.updateAAD(aad(version))
                    try {
                        cipher.doFinal(ciphertext).also {
                            require(it.isNotEmpty() && it.size <= MAX_PAYLOAD_BYTES) {
                                "Decrypted backup payload size is invalid."
                            }
                        }
                    } catch (e: AEADBadTagException) {
                        throw IllegalArgumentException("Backup password is incorrect or the file was modified.", e)
                    }
                } finally {
                    key.fill(0)
                }
            } finally {
                salt.fill(0)
                iv.fill(0)
                ciphertext.fill(0)
            }
        } finally {
            password.fill('\u0000')
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun aad(version: Int): ByteArray = byteArrayOf(
        'W'.code.toByte(), 'B'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte(),
        version.toByte(),
    )

    private const val MIN_ITERATIONS = 100_000
    private const val MAX_ITERATIONS = 1_000_000
}
