package pl.local.withingsbridge.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EncryptedBackupCodecTest {
    @Test
    fun roundTripsPayloadAcrossPortablePasswordEncryption() {
        val payload = """{"schema_version":1,"profiles":["A","B"]}""".toByteArray()
        val encrypted = EncryptedBackupCodec.encrypt(payload, "correct horse battery".toCharArray())
        assertArrayEquals(payload, EncryptedBackupCodec.decrypt(encrypted, "correct horse battery".toCharArray()))
    }

    @Test
    fun rejectsWrongPasswordAndTampering() {
        val encrypted = EncryptedBackupCodec.encrypt(byteArrayOf(1, 2, 3, 4), "correct horse battery".toCharArray())
        assertThrows(IllegalArgumentException::class.java) {
            EncryptedBackupCodec.decrypt(encrypted, "incorrect horse battery".toCharArray())
        }
        val tampered = encrypted.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        assertThrows(IllegalArgumentException::class.java) {
            EncryptedBackupCodec.decrypt(tampered, "correct horse battery".toCharArray())
        }
    }

    @Test
    fun rejectsShortPasswordsAndMalformedFiles() {
        assertThrows(IllegalArgumentException::class.java) {
            EncryptedBackupCodec.encrypt(byteArrayOf(1), "short".toCharArray())
        }
        assertThrows(IllegalArgumentException::class.java) {
            EncryptedBackupCodec.decrypt(byteArrayOf(1, 2, 3), "correct horse battery".toCharArray())
        }
    }

    @Test
    fun clearsPasswordBuffersEvenWhenValidationFails() {
        val shortPassword = "short".toCharArray()
        assertThrows(IllegalArgumentException::class.java) {
            EncryptedBackupCodec.encrypt(byteArrayOf(1), shortPassword)
        }
        org.junit.Assert.assertTrue(shortPassword.all { it == '\\u0000' })

        val malformedPassword = "correct horse battery".toCharArray()
        assertThrows(IllegalArgumentException::class.java) {
            EncryptedBackupCodec.decrypt(ByteArray(32), malformedPassword)
        }
        org.junit.Assert.assertTrue(malformedPassword.all { it == '\\u0000' })
    }

    @Test
    fun encryptionUsesFreshSaltAndNonce() {
        val payload = byteArrayOf(7, 8, 9)
        val first = EncryptedBackupCodec.encrypt(payload, "correct horse battery".toCharArray())
        val second = EncryptedBackupCodec.encrypt(payload, "correct horse battery".toCharArray())
        org.junit.Assert.assertFalse(first.contentEquals(second))
    }
}
