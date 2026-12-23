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
    const val T_NULL = 256
    const val T_ALGORITHM_VERSION = 329
    const val T_FIRMWARE_VERSION = 330
    const val T_STORED_DATA_EXTEND_POS = 2451
    const val T_ALGO_PARAM = 2489
    const val T_MEASURE_ATTRIBUT = 2530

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
            val headerOffset = offset
            val type = readU16(payload, offset)
            val length = readU16(payload, offset + 2)
            offset += 4
            require(length <= payload.size - offset) { "Incomplete WPP TLV value" }
            items += Tlv(type, payload.copyOfRange(offset, offset + length), headerOffset)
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

internal data class Tlv(val type: Int, val value: ByteArray, val offset: Int)

internal data class WppAlgorithmVersion(val type: Int, val version: Int)
internal data class WppAlgorithmParameter(val id: Int, val value: Int)
internal data class WppRawObject(
    val type: Int,
    val valueHex: String,
    /** Index of a decoded WppValue when the parser can prove that association; otherwise null. */
    val measurementIndex: Int?,
    /** Index of the original WPP payload in the stored-list response. */
    val payloadIndex: Int = -1,
    /** Byte offset of the four-byte TLV header inside its original WPP payload. */
    val offset: Int = -1,
)

internal data class WppValue(
    val type: Int,
    val rawValue: Int,
    val exponent: Int,
    val position: Int? = null,
    val algorithmVersions: List<WppAlgorithmVersion> = emptyList(),
    val algorithmParameters: List<WppAlgorithmParameter> = emptyList(),
) {
    val value: Double get() = rawValue.toDouble() * 10.0.pow(exponent)
}

internal data class WppMeasurement(
    val uid: Long?,
    val validUserIdCount: Int?,
    val userIds: List<Long>,
    val attribution: Int?,
    /** StoredMeasureMetaExtend.algo is group-level; it is not AlgorithmVersion.version. */
    val algorithm: Int?,
    val timestampSeconds: Long?,
    val values: List<WppValue>,
    val firmwareVersion: Int? = null,
    val measureAttribut: Long? = null,
    val rawObjects: List<WppRawObject> = emptyList(),
) {
    val validUserIds: List<Long>
        get() = validUserIdCount?.takeIf { it > 0 && it <= userIds.size }?.let(userIds::take).orEmpty()

    val sourceUserId: Long?
        get() = if (!isGuest && validUserIdCount == 1 && validUserIds.size == 1) validUserIds.single() else null

    val isGuest: Boolean get() = attribution == 1
}

internal data class ParsedMeasurements(
    val records: List<WppMeasurement>,
    val endedWithNull: Boolean,
    /** Every structurally delimited TLV in wire order, including unknown objects and the null terminator. */
    val rawObjects: List<WppRawObject> = emptyList(),
)

internal object WppMeasurementParser {
    fun parsePayloads(payloads: List<ByteArray>): ParsedMeasurements {
        val records = mutableListOf<WppMeasurement>()
        val pendingObjects = mutableListOf<WppRawObject>()
        val allRawObjects = mutableListOf<WppRawObject>()
        var uid: Long? = null
        var validUserIdCount: Int? = null
        var userIds = emptyList<Long>()
        var attribution: Int? = null
        var algorithm: Int? = null
        var timestamp: Long? = null
        var firmwareVersion: Int? = null
        var measureAttribut: Long? = null
        var values = mutableListOf<WppValue>()
        var rawObjects = mutableListOf<WppRawObject>()
        var ended = false

        fun capture(raw: WppRawObject) {
            // Publish only associations the existing parser has actually established. The wire-order index is
            // created before decoding this TLV, so replace only its just-added entry at the same payload offset.
            val lastIndex = allRawObjects.lastIndex
            if (lastIndex >= 0) {
                val last = allRawObjects[lastIndex]
                if (last.payloadIndex == raw.payloadIndex && last.offset == raw.offset) {
                    allRawObjects[lastIndex] = raw
                }
            }
            if (uid != null || timestamp != null || values.isNotEmpty()) {
                rawObjects += raw
            } else {
                // Keep leading/orphan objects; attach them to the next group without inventing a value association.
                pendingObjects += raw
            }
        }

        fun finishRecord() {
            if (uid != null || timestamp != null || values.isNotEmpty() || rawObjects.isNotEmpty()) {
                records += WppMeasurement(
                    uid = uid,
                    validUserIdCount = validUserIdCount,
                    userIds = userIds,
                    attribution = attribution,
                    algorithm = algorithm,
                    timestampSeconds = timestamp,
                    values = values.toList(),
                    firmwareVersion = firmwareVersion,
                    measureAttribut = measureAttribut,
                    rawObjects = rawObjects.toList(),
                )
            }
            uid = null
            validUserIdCount = null
            userIds = emptyList()
            attribution = null
            algorithm = null
            timestamp = null
            firmwareVersion = null
            measureAttribut = null
            values = mutableListOf()
            rawObjects = mutableListOf()
        }

        fun attachToLast(raw: WppRawObject, update: (WppValue) -> WppValue) {
            val index = values.lastIndex
            if (index >= 0) {
                values[index] = update(values[index])
                capture(raw.copy(measurementIndex = index))
            } else {
                // Preserve it as group/unassociated metadata, matching the original app's lack of a target value.
                capture(raw)
            }
        }

        payloadLoop@ for ((payloadIndex, payload) in payloads.withIndex()) {
            for (item in Wpp.parseTlvs(payload)) {
                // The complete payload is kept separately by the capture layer. This index preserves the position
                // of every parseable TLV within that byte stream without inferring any protocol semantics.
                val raw = WppRawObject(
                    type = item.type,
                    valueHex = item.value.toHexString(),
                    measurementIndex = null,
                    payloadIndex = payloadIndex,
                    offset = item.offset,
                )
                allRawObjects += raw
                when (item.type) {
                    Wpp.T_STORED_META -> {
                        finishRecord()
                        if (pendingObjects.isNotEmpty()) {
                            rawObjects.addAll(pendingObjects)
                            pendingObjects.clear()
                        }
                        val b = item.value
                        if (b.size < 11) continue
                        uid = Wpp.readU32(b, 0)
                        validUserIdCount = b[4].toInt() and 0xff
                        val idCount = b[5].toInt() and 0xff
                        val required = 6 + 4 * idCount + 1 + 4
                        if (required <= b.size) {
                            userIds = (0 until idCount).map { Wpp.readU32(b, 6 + 4 * it) }
                            val attribOffset = 6 + 4 * idCount
                            attribution = b[attribOffset].toInt() and 0xff
                            timestamp = Wpp.readU32(b, attribOffset + 1)
                            capture(raw)
                        } else {
                            uid = null
                            validUserIdCount = null
                            userIds = emptyList()
                            attribution = null
                            capture(raw)
                        }
                    }
                    Wpp.T_STORED_META_EXTEND -> {
                        if (item.value.size == 1) algorithm = item.value[0].toInt() and 0xff
                        capture(raw)
                    }
                    Wpp.T_STORED_DATA -> {
                        if (item.value.size >= 8) {
                            values += WppValue(
                                type = Wpp.readU16(item.value, 4),
                                rawValue = Wpp.readU32(item.value, 0).toInt(),
                                exponent = Wpp.readU16(item.value, 6).toShort().toInt(),
                            )
                            capture(raw.copy(measurementIndex = values.lastIndex))
                        } else capture(raw)
                    }
                    Wpp.T_ALGORITHM_VERSION -> {
                        if (item.value.size == 8) {
                            val parsed = WppAlgorithmVersion(
                                type = Wpp.readU32(item.value, 0).toInt(),
                                version = Wpp.readU32(item.value, 4).toInt(),
                            )
                            attachToLast(raw) { it.copy(algorithmVersions = it.algorithmVersions + parsed) }
                        } else capture(raw)
                    }
                    Wpp.T_FIRMWARE_VERSION -> {
                        if (item.value.size == 4) firmwareVersion = Wpp.readU32(item.value, 0).toInt()
                        capture(raw)
                    }
                    Wpp.T_STORED_DATA_EXTEND_POS -> {
                        if (item.value.size == 1) {
                            val position = item.value[0].toInt() and 0xff
                            attachToLast(raw) { it.copy(position = position) }
                        } else capture(raw)
                    }
                    Wpp.T_ALGO_PARAM -> {
                        if (item.value.size == 6) {
                            val parsed = WppAlgorithmParameter(
                                id = Wpp.readU16(item.value, 0).toShort().toInt(),
                                value = Wpp.readU32(item.value, 2).toInt(),
                            )
                            attachToLast(raw) { it.copy(algorithmParameters = it.algorithmParameters + parsed) }
                        } else capture(raw)
                    }
                    Wpp.T_MEASURE_ATTRIBUT -> {
                        if (item.value.size == 4) measureAttribut = Wpp.readU32(item.value, 0)
                        capture(raw)
                    }
                    Wpp.T_NULL -> {
                        finishRecord()
                        ended = true
                        break@payloadLoop
                    }
                    else -> capture(raw)
                }
            }
        }
        if (!ended) finishRecord()
        return ParsedMeasurements(records, ended, allRawObjects)
    }

    private fun ByteArray.toHexString(): String {
        val digits = "0123456789ABCDEF"
        return buildString(size * 2) {
            for (byte in this@toHexString) {
                val value = byte.toInt() and 0xff
                append(digits[value ushr 4])
                append(digits[value and 0x0f])
            }
        }
    }
}

internal object WppDiagnosticFormatter {
    fun format(measurement: WppMeasurement): String = buildString {
        appendLine(
            "Group: algorithm=" + (measurement.algorithm?.toString() ?: "—") +
                "; firmwareVersion=" + (measurement.firmwareVersion?.toString() ?: "—") +
                "; measureAttribut=" + (measurement.measureAttribut?.toString() ?: "—"),
        )
        measurement.values.forEachIndexed { index, value ->
            appendLine(
                "Value[" + index + "]: type=" + value.type + "; raw=" + value.rawValue +
                    "; exponent=" + value.exponent + "; decoded=" + value.value,
            )
            value.position?.let { appendLine("  StoredMeasureDataExtendPos: position=" + it) }
            if (value.algorithmVersions.isNotEmpty()) {
                appendLine("  AlgorithmVersion: " + value.algorithmVersions.joinToString { "type=" + it.type + ", version=" + it.version })
            }
            if (value.algorithmParameters.isNotEmpty()) {
                appendLine("  AlgoParam: " + value.algorithmParameters.joinToString { "id=" + it.id + ", value=" + it.value })
            }
        }
        val payloadObjects = measurement.rawObjects.filter {
            it.type != Wpp.T_STORED_META && it.type != Wpp.T_STORED_DATA
        }
        if (payloadObjects.isNotEmpty()) {
            appendLine("Additional/raw TLVs:")
            payloadObjects.forEach { raw ->
                val scope = raw.measurementIndex?.let { "value[" + it + "]" } ?: "group/unassociated"
                appendLine("  type=" + raw.type + "; scope=" + scope + "; valueHex=" + raw.valueHex)
            }
        }
    }.trimEnd()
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
