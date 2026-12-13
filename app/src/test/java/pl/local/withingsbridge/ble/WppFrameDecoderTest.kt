package pl.local.withingsbridge.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WppFrameDecoderTest {
    @Test
    fun waitsForCompleteFrameAndReassemblesNotificationFragments() {
        val payload = Wpp.tlv(4, byteArrayOf(1, 2, 3, 4))
        val frame = Wpp.frame(Wpp.CMD_PROBE, payload)
        val decoder = WppFrameDecoder()

        assertTrue(decoder.feed(frame.copyOfRange(0, 3)).isEmpty())
        assertTrue(decoder.feed(frame.copyOfRange(3, 7)).isEmpty())
        val decoded = decoder.feed(frame.copyOfRange(7, frame.size)).single()

        assertEquals(Wpp.CMD_PROBE, Wpp.baseCommand(decoded.command))
        assertEquals(payload.toList(), decoded.payload.toList())
    }

    @Test
    fun stripsProtocolFlagsBeforeCommandMatching() {
        assertEquals(Wpp.CMD_STORED_MEASURE, Wpp.baseCommand(Wpp.CMD_STORED_MEASURE or 0x4000))
        assertEquals(Wpp.CMD_SYNC_OK, Wpp.baseCommand(Wpp.CMD_SYNC_OK or 0x8000))
    }

    @Test
    fun resetDropsPartialBytesFromPreviousGattSession() {
        val payload = Wpp.tlv(4, byteArrayOf(1, 2, 3, 4))
        val frame = Wpp.frame(Wpp.CMD_PROBE, payload)
        val decoder = WppFrameDecoder()
        decoder.feed(frame.copyOfRange(0, 3))

        decoder.reset()

        val decoded = decoder.feed(frame).single()
        assertEquals(Wpp.CMD_PROBE, Wpp.baseCommand(decoded.command))
        assertEquals(payload.toList(), decoded.payload.toList())
    }
}
