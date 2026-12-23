package pl.local.withingsbridge.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WppCapturePayloadCodecTest {
    @Test
    fun encodesAndDecodesMetadataAndPayloadBytesWithoutModification() {
        val payloads = listOf(
            byteArrayOf(0x01, 0x16, 0x00, 0x00),
            byteArrayOf(0x01, 0x17, 0x00, 0x03, 0x01, 0x02, 0x03),
            byteArrayOf(0x01, 0x00, 0x00, 0x00),
        )
        val encoded = WppCapturePayloadCodec.encode(
            payloads = payloads,
            expectedCount = 12,
            actualCount = 11,
            objectCount = 47,
            capturedAtMillis = 1_800_000_123_456L,
        )

        try {
            val decoded = WppCapturePayloadCodec.decode(encoded)
            assertEquals(1_800_000_123_456L, decoded.capturedAtMillis)
            assertEquals(12, decoded.expectedCount)
            assertEquals(11, decoded.actualCount)
            assertEquals(47, decoded.objectCount)
            assertEquals(payloads.size, decoded.payloads.size)
            payloads.zip(decoded.payloads).forEach { (expected, actual) -> assertArrayEquals(expected, actual) }
        } finally {
            encoded.fill(0)
        }
    }

    @Test
    fun missingExpectedCountUsesTheDocumentedSentinel() {
        val encoded = WppCapturePayloadCodec.encode(
            payloads = listOf(byteArrayOf(0x01, 0x00, 0x00, 0x00)),
            expectedCount = null,
            actualCount = 0,
            objectCount = 1,
            capturedAtMillis = 1,
        )
        try {
            assertNull(WppCapturePayloadCodec.decode(encoded).expectedCount)
        } finally {
            encoded.fill(0)
        }
    }

    @Test
    fun negativeExpectedCountIsNormalizedToUnavailableSentinel() {
        val encoded = WppCapturePayloadCodec.encode(
            payloads = listOf(byteArrayOf(0x01, 0x00, 0x00, 0x00)),
            expectedCount = -2,
            actualCount = 0,
            objectCount = 1,
            capturedAtMillis = 1,
        )
        try {
            assertNull(WppCapturePayloadCodec.decode(encoded).expectedCount)
        } finally {
            encoded.fill(0)
        }
    }

    @Test
    fun rejectsCaptureOverPayloadCountAndByteLimits() {
        val tooManyPayloads = List(WppCapturePayloadCodec.MAX_PAYLOADS + 1) { byteArrayOf() }
        assertIllegalArgument { WppCapturePayloadCodec.encode(tooManyPayloads, null, 0, 0) }

        val tooManyBytes = listOf(ByteArray(WppCapturePayloadCodec.MAX_RAW_PAYLOAD_BYTES + 1))
        assertIllegalArgument { WppCapturePayloadCodec.encode(tooManyBytes, null, 0, 0) }
    }

    @Test
    fun rejectsTruncatedAndTrailingPayloadData() {
        val encoded = WppCapturePayloadCodec.encode(
            payloads = listOf(byteArrayOf(1, 2, 3, 4)),
            expectedCount = 1,
            actualCount = 1,
            objectCount = 2,
            capturedAtMillis = 1,
        )
        try {
            assertIllegalArgument { WppCapturePayloadCodec.decode(encoded.copyOf(encoded.size - 1)) }
            assertIllegalArgument { WppCapturePayloadCodec.decode(encoded + byteArrayOf(0)) }
        } finally {
            encoded.fill(0)
        }
    }

    @Test
    fun decodedPayloadsAreIndependentCopies() {
        val original = byteArrayOf(1, 2, 3)
        val encoded = WppCapturePayloadCodec.encode(listOf(original), 1, 1, 2, 1)
        try {
            val decoded = WppCapturePayloadCodec.decode(encoded)
            decoded.payloads.single()[0] = 9
            assertEquals(1, original[0].toInt())
            assertTrue(decoded.payloads.single().contentEquals(byteArrayOf(9, 2, 3)))
        } finally {
            encoded.fill(0)
        }
    }

    private fun assertIllegalArgument(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
    }
}
