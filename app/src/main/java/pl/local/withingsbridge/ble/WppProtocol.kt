package pl.local.withingsbridge.ble

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import kotlin.math.pow

internal object Wpp {
    const val SERVICE_PREFIX = "00000020-5749-5448-0010-"
    const val CHARACTERISTIC_UUID = "00000024-5749-5448-0010-000000000000"

    const val CMD_ERROR = 256
    const val CMD_PROBE = 257
    const val CMD_PROBE_CHALLENGE = 296
    const val CMD_TIME_SET = 1281
    const val CMD_CONNECT_REASON = 273
    const val CMD_STORED_MEASURE = 271
    const val CMD_SYNC_OK = 277

    const val T_APP_PROBE = 298
    const val T_APP_PROBE_OS_VERSION = 2344
    const val T_PROBE_CHALLENGE = 290
    const val T_PROBE_CHALLENGE_RESPONSE = 291
    const val T_COMMAND_ERROR = 272
    const val T_TIME_SET = 1281
    const val T_CONNECT_REASON = 280
    const val T_STORED_ACTION = 276
    const val T_STORED_STATUS = 277
    const val T_STORED_META = 278
    const val T_STORED_META_EXTEND = 299
    const val T_STORED_DATA = 279
    const val T_STORED_DATA_EXTEND_POS = 2451
    const val T_ALGO_PARAM = 2489
    const val T_MEASURE_ATTRIBUT = 2530
    const val T_NULL = 256

    fun baseCommand(command: Int): Int = command and 0x3fff

    fun isScaleServiceUuid(uuid: String): Boolean =
        uuid.lowercase().startsWith(SERVICE_PREFIX) && uuid.length == 36

    fun probeFrame(): ByteArray {
        val app = byteArrayOf(1, 1) + u32(8_070_101)
        val os = byteArrayOf(0, 35)
        val objects = tlv(T_APP_PROBE, app) + tlv(T_APP_PROBE_OS_VERSION, os)
        return frame(CMD_PROBE, objects)
    }

    fun answerChallenge(mac: String, challenge: ByteArray, kl: CharArray): ByteArray {
        val lowerMac = mac.lowercase().toByteArray(StandardCharsets.US_ASCII)
        val keyBytes = ByteArray(kl.size) { kl[it].code.toByte() }
        val digestInput = challenge + lowerMac + keyBytes
        val answer = MessageDigest.getInstance("SHA-1").digest(digestInput)
        keyBytes.fill(0)
        digestInput.fill(0)
        val response = byteArrayOf(answer.size.toByte()) + answer
        val clientChallenge = byteArrayOf(lowerMac.size.toByte()) + lowerMac + byteArrayOf(16) + ByteArray(16)
        return frame(
            CMD_PROBE_CHALLENGE,
            tlv(T_PROBE_CHALLENGE_RESPONSE, response) + tlv(T_PROBE_CHALLENGE, clientChallenge),
        ).also { answer.fill(0) }
    }

    fun timeSetFrame(epochSeconds: Long, zoneId: ZoneId = ZoneId.systemDefault()): ByteArray {
        val instant = Instant.ofEpochSecond(epochSeconds)
        val rules = zoneId.rules
        val currentOffset = rules.getOffset(instant).totalSeconds
        val nextTransition = rules.nextTransition(instant)
        val changeTime = nextTransition?.instant?.epochSecond ?: 0L
        val nextOffset = nextTransition?.offsetAfter?.totalSeconds ?: currentOffset
        val time = u32(epochSeconds) + u32(currentOffset.toLong()) + u32(changeTime) + u32(nextOffset.toLong())
        return frame(CMD_TIME_SET, tlv(T_TIME_SET, time))
    }

    fun connectReasonFrame(): ByteArray = frame(CMD_CONNECT_REASON, byteArrayOf())

    /** GETSTATE is 0 and GETALL is 1. No destructive action is defined here. */
    fun storedActionFrame(action: Int): ByteArray {
        require(action == 0 || action == 1)
        return frame(CMD_STORED_MEASURE, tlv(T_STORED_ACTION, byteArrayOf(action.toByte(), 0)))
    }

    fun syncOkFrame(): ByteArray = frame(CMD_SYNC_OK, byteArrayOf())

    fun frame(command: Int, payload: ByteArray): ByteArray = byteArrayOf(1) + u16(command) + u16(payload.size) + payload

    fun tlv(type: Int, value: ByteArray): ByteArray = u16(type) + u16(value.size) + value

    fun parseTlvs(payload: ByteArray): List<Tlv> {
        val items = mutableListOf<Tlv>()
        var offset = 0
        while (offset < payload.size) {
            if (payload.size - offset < 4) break // Some frames leave up to three alignment bytes.
            val type = readU16(payload, offset)
            val length = readU16(payload, offset + 2)
            offset += 4
            require(length <= payload.size - offset) { "Incomplete WPP TLV value" }
            items += Tlv(type, payload.copyOfRange(offset, offset + length), offset - 4)
            offset += length
        }
        return items
    }

    fun readU16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)

    fun readU32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xff) shl 24) or
            ((bytes[offset + 1].toLong() and 0xff) shl 16) or
            ((bytes[offset + 2].toLong() and 0xff) shl 8) or
            (bytes[offset + 3].toLong() and 0xff)

    private fun u16(value: Int): ByteArray = byteArrayOf((value ushr 8).toByte(), value.toByte())

    private fun u32(value: Long): ByteArray = byteArrayOf(
        (value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte(),
    )
}

internal data class Tlv(val type: Int, val value: ByteArray, val offset: Int = -1)

internal data class WppValue(val type: Int, val rawValue: Int, val exponent: Int) {
    val value: Double get() = rawValue.toDouble() * 10.0.pow(exponent)
}

internal data class WppMeasurement(
    val uid: Long?,
    /** WPP userIdCnt: number of valid IDs at the start of the separately length-prefixed users array. */
    val validUserIdCount: Int?,
    val userIds: List<Long>,
    val attribution: Int?,
    val algorithm: Int?,
    val timestampSeconds: Long?,
    val values: List<WppValue>,
    /** Position extension as reported by StoredMeasureDataExtendPos; interpretation is intentionally deferred. */
    val dataExtendPosition: Int? = null,
    /** Raw unsigned value from MeasureAttribut; bit-level meaning is not assumed. */
    val measureAttribut: Long? = null,
    /** All AlgoParam entries in wire order. Their semantic meaning is not inferred here. */
    val algoParams: List<WppAlgoParam> = emptyList(),
    /** Raw extension and currently unknown TLVs encountered while this record was open. */
    val extensionObjects: List<WppRawObject> = emptyList(),
) {
    /** WPP userIdCnt and the userIds array are separate fields; only this prefix is valid. */
    val validUserIds: List<Long>
        get() = validUserIdCount?.takeIf { it > 0 && it <= userIds.size }?.let(userIds::take).orEmpty()

    /** Only a single valid, non-guest WPP ID can be used for a local profile mapping. */
    val sourceUserId: Long?
        get() = if (!isGuest && validUserIdCount == 1 && validUserIds.size == 1) validUserIds.single() else null

    // Attribution 1 is the WPP ambiguous/guest attribution; an absent ID alone is not proof of a guest.
    val isGuest: Boolean get() = attribution == 1
}

internal data class WppAlgoParam(val id: Int, val value: Int)

internal data class WppRawObject(
    val type: Int,
    val value: ByteArray,
    val payloadIndex: Int,
    /** Byte offset of the four-byte TLV header inside its WPP payload. */
    val offset: Int,
)

internal data class ParsedMeasurements(
    val records: List<WppMeasurement>,
    val endedWithNull: Boolean,
    /** Every TLV in the stored-list payloads, including objects not understood by this app. */
    val rawObjects: List<WppRawObject> = emptyList(),
)

internal object WppMeasurementParser {
    fun parsePayloads(payloads: List<ByteArray>): ParsedMeasurements {
        val records = mutableListOf<WppMeasurement>()
        var currentUid: Long? = null
        var validUserIdCount: Int? = null
        var userIds = emptyList<Long>()
        var attribution: Int? = null
        var algorithm: Int? = null
        var timestamp: Long? = null
        var values = mutableListOf<WppValue>()
        var dataExtendPosition: Int? = null
        var measureAttribut: Long? = null
        var algoParams = mutableListOf<WppAlgoParam>()
        var extensionObjects = mutableListOf<WppRawObject>()
        val rawObjects = mutableListOf<WppRawObject>()
        var ended = false

        fun finishRecord() {
            if (currentUid != null || timestamp != null || values.isNotEmpty()) {
                records += WppMeasurement(
                    currentUid, validUserIdCount, userIds, attribution, algorithm, timestamp, values.toList(),
                    dataExtendPosition, measureAttribut, algoParams.toList(), extensionObjects.toList(),
                )
            }
            currentUid = null
            validUserIdCount = null
            userIds = emptyList()
            attribution = null
            algorithm = null
            timestamp = null
            values = mutableListOf()
            dataExtendPosition = null
            measureAttribut = null
            algoParams = mutableListOf()
            extensionObjects = mutableListOf()
        }

        payloadLoop@ for ((payloadIndex, payload) in payloads.withIndex()) {
            for (item in Wpp.parseTlvs(payload)) {
                val rawObject = WppRawObject(item.type, item.value.copyOf(), payloadIndex, item.offset)
                rawObjects += rawObject
                when (item.type) {
                    Wpp.T_STORED_META -> {
                        finishRecord()
                        val b = item.value
                        if (b.size < 11) continue
                        currentUid = Wpp.readU32(b, 0)
                        validUserIdCount = b[4].toInt() and 0xff
                        val idCount = b[5].toInt() and 0xff // The array has its own length prefix.
                        val required = 6 + 4 * idCount + 1 + 4
                        if (required <= b.size) {
                            userIds = (0 until idCount).map { Wpp.readU32(b, 6 + 4 * it) }
                            val attribOffset = 6 + 4 * idCount
                            attribution = b[attribOffset].toInt() and 0xff
                            timestamp = Wpp.readU32(b, attribOffset + 1)
                        }
                    }
                    Wpp.T_STORED_META_EXTEND -> {
                        extensionObjects += rawObject
                        if (item.value.isNotEmpty()) algorithm = item.value[0].toInt() and 0xff
                    }
                    Wpp.T_STORED_DATA_EXTEND_POS -> {
                        extensionObjects += rawObject
                        if (item.value.isNotEmpty()) dataExtendPosition = item.value[0].toInt() and 0xff
                    }
                    Wpp.T_ALGO_PARAM -> {
                        extensionObjects += rawObject
                        if (item.value.size >= 6) {
                            algoParams += WppAlgoParam(
                                id = Wpp.readU16(item.value, 0).toShort().toInt(),
                                value = Wpp.readU32(item.value, 2).toInt(),
                            )
                        }
                    }
                    Wpp.T_MEASURE_ATTRIBUT -> {
                        extensionObjects += rawObject
                        if (item.value.size >= 4) measureAttribut = Wpp.readU32(item.value, 0)
                    }
                    Wpp.T_STORED_DATA -> {
                        if (item.value.size >= 8) {
                            val raw = Wpp.readU32(item.value, 0).toInt()
                            val type = Wpp.readU16(item.value, 4)
                            val exponent = Wpp.readU16(item.value, 6).toShort().toInt()
                            values += WppValue(type, raw, exponent)
                        }
                    }
                    Wpp.T_NULL -> {
                        finishRecord()
                        ended = true
                        break@payloadLoop
                    }
                    else -> if (currentUid != null) extensionObjects += rawObject
                }
            }
        }
        if (!ended) finishRecord()
        return ParsedMeasurements(records, ended, rawObjects)
    }
}

internal data class WppFrame(val command: Int, val payload: ByteArray)

/** WPP notification frames may be split by BLE at any byte boundary. */
internal class WppFrameDecoder {
    private var buffered = ByteArray(0)

    fun reset() {
        buffered.fill(0)
        buffered = ByteArray(0)
    }

    fun feed(fragment: ByteArray): List<WppFrame> {
        buffered += fragment
        val frames = mutableListOf<WppFrame>()
        while (buffered.size >= 5) {
            require(buffered[0].toInt() == 1) { "Invalid WPP frame marker" }
            val size = Wpp.readU16(buffered, 3)
            if (buffered.size < 5 + size) break
            val command = Wpp.readU16(buffered, 1)
            frames += WppFrame(command, buffered.copyOfRange(5, 5 + size))
            buffered = buffered.copyOfRange(5 + size, buffered.size)
        }
        return frames
    }
}
