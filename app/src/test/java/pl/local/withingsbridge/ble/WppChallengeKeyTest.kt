package pl.local.withingsbridge.ble

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WppChallengeKeyTest {
    @Test
    fun challengeHashUsesOriginalAsciiKeyBytesAndPreservesCase() {
        val keyText = ("aB9sZ!".repeat(5) + "Q7")
        val challenge = byteArrayOf(0, 1, 2, 0x7f, 0x55)
        val mac = listOf("02", "00", "00", "00", "00", "00").joinToString(":")
        val key = keyText.toCharArray()
        val changedCaseKey = keyText.lowercase().toCharArray()

        try {
            val response = challengeResponse(Wpp.answerChallenge(mac, challenge, key))
            val changedCaseResponse = challengeResponse(Wpp.answerChallenge(mac, challenge, changedCaseKey))
            val expectedInput = challenge + mac.lowercase().toByteArray(StandardCharsets.US_ASCII) +
                keyText.toByteArray(StandardCharsets.US_ASCII)
            val expected = MessageDigest.getInstance("SHA-1").digest(expectedInput)

            assertArrayEquals(expected, response)
            assertFalse(response.contentEquals(changedCaseResponse))
            expectedInput.fill(0)
            expected.fill(0)
        } finally {
            key.fill('\u0000')
            changedCaseKey.fill('\u0000')
        }
    }

    private fun challengeResponse(frameBytes: ByteArray): ByteArray {
        val frame = WppFrameDecoder().feed(frameBytes).single()
        assertEquals(Wpp.CMD_PROBE_CHALLENGE, frame.command)
        val value = Wpp.parseTlvs(frame.payload).single { it.type == Wpp.T_PROBE_CHALLENGE_RESPONSE }.value
        assertEquals(21, value.size)
        assertEquals(20, value[0].toInt() and 0xff)
        return value.copyOfRange(1, value.size)
    }
}
