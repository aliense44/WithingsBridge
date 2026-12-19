package pl.local.withingsbridge.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException

/** Plaintext metadata and original stored-list payloads carried inside the encrypted WPPD/WPPX containers. */
internal data class WppCapturePayload(
    val capturedAtMillis: Long,
    val expectedCount: Int?,
    val actualCount: Int,
    val objectCount: Int,
    val payloads: List<ByteArray>,
)

/** Versioned, length-prefixed, big-endian payload codec shared by the Android capture and desktop decoder. */
internal object WppCapturePayloadCodec {
    const val FORMAT_VERSION = 1
    const val MAX_RAW_PAYLOAD_BYTES = 2 * 1024 * 1024
    const val MAX_PAYLOADS = 4096
    const val MAX_METADATA_ALLOWANCE = 64 * 1024
    const val MAX_ENCODED_BYTES = MAX_RAW_PAYLOAD_BYTES + MAX_METADATA_ALLOWANCE

    fun encode(
        payloads: List<ByteArray>,
        expectedCount: Int?,
        actualCount: Int,
        objectCount: Int,
        capturedAtMillis: Long = System.currentTimeMillis(),
    ): ByteArray {
        require(payloads.isNotEmpty()) { "A completed stored-list capture must contain at least one payload." }
        require(payloads.size <= MAX_PAYLOADS) { "Too many stored-list payloads." }
        require(actualCount >= 0) { "Actual measurement count cannot be negative." }
        require(objectCount >= 0) { "TLV object count cannot be negative." }
        val rawBytes = payloads.sumOf { it.size.toLong() }
        require(rawBytes <= MAX_RAW_PAYLOAD_BYTES) { "Stored-list payload bytes exceed the capture limit." }

        val buffer = WipeableByteArrayOutputStream((rawBytes + payloads.size * 4L + FIXED_METADATA_BYTES).toInt())
        return try {
            DataOutputStream(buffer).use { output ->
                output.writeInt(FORMAT_VERSION)
                output.writeLong(capturedAtMillis)
                output.writeInt(expectedCount?.takeIf { it >= 0 } ?: UNKNOWN_COUNT)
                output.writeInt(actualCount)
                output.writeInt(objectCount)
                output.writeInt(payloads.size)
                payloads.forEach { payload ->
                    output.writeInt(payload.size)
                    output.write(payload)
                }
            }
            buffer.toByteArray().also { encoded ->
                require(encoded.size <= MAX_ENCODED_BYTES) { "Capture metadata exceeds the encoded-size limit." }
            }
        } finally {
            buffer.clearAndWipe()
        }
    }

    /** Strict decoder used by tests to validate the documented binary structure and its length boundaries. */
    fun decode(encoded: ByteArray): WppCapturePayload {
        require(encoded.size in FIXED_METADATA_BYTES..MAX_ENCODED_BYTES) { "Invalid WPP capture plaintext size." }
        try {
            DataInputStream(ByteArrayInputStream(encoded)).use { input ->
                val version = input.readInt()
                require(version == FORMAT_VERSION) { "Unsupported WPP capture plaintext version." }
                val capturedAtMillis = input.readLong()
                val expectedRaw = input.readInt()
                val actualCount = input.readInt()
                val objectCount = input.readInt()
                val payloadCount = input.readInt()
                require(actualCount >= 0) { "Invalid actual measurement count." }
                require(objectCount >= 0) { "Invalid TLV object count." }
                require(payloadCount in 1..MAX_PAYLOADS) { "Invalid stored-list payload count." }

                val payloads = ArrayList<ByteArray>(payloadCount)
                var totalPayloadBytes = 0L
                repeat(payloadCount) {
                    val payloadSize = input.readInt()
                    require(payloadSize >= 0) { "Negative stored-list payload length." }
                    totalPayloadBytes += payloadSize.toLong()
                    require(totalPayloadBytes <= MAX_RAW_PAYLOAD_BYTES) { "Stored-list payload bytes exceed the capture limit." }
                    val payload = ByteArray(payloadSize)
                    input.readFully(payload)
                    payloads += payload
                }
                require(input.available() == 0) { "Unexpected trailing bytes in WPP capture plaintext." }
                return WppCapturePayload(
                    capturedAtMillis = capturedAtMillis,
                    expectedCount = expectedRaw.takeUnless { it == UNKNOWN_COUNT },
                    actualCount = actualCount,
                    objectCount = objectCount,
                    payloads = payloads,
                )
            }
        } catch (e: EOFException) {
            throw IllegalArgumentException("Truncated WPP capture plaintext.", e)
        }
    }

    private class WipeableByteArrayOutputStream(initialSize: Int) : ByteArrayOutputStream(initialSize) {
        fun clearAndWipe() {
            buf.fill(0)
            reset()
        }
    }

    private const val UNKNOWN_COUNT = -1
    private const val FIXED_METADATA_BYTES = 28
}
