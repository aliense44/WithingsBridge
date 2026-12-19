package pl.local.withingsbridge.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.data.HealthMetric
import pl.local.withingsbridge.data.MeasurementMapper

class WppMeasurementParserTest {
    @Test
    fun parsesSeparateUserArrayCountTimestampAndExponentValues() {
        val meta = meta(uid = 8, userCount = 1, userIds = listOf(27), attribution = 0, timestamp = 1_700_000_000)
        val payload = tlv(Wpp.T_STORED_META, meta) +
            data(type = 1, raw = 72_500, exponent = -3) +
            data(type = 8, raw = 14_500, exponent = -3) +
            tlv(Wpp.T_NULL, byteArrayOf())

        val parsed = WppMeasurementParser.parsePayloads(listOf(payload))

        assertTrue(parsed.endedWithNull)
        assertEquals(1, parsed.records.size)
        val record = parsed.records.single()
        assertEquals(8L, record.uid)
        assertEquals(listOf(27L), record.userIds)
        assertEquals(1, record.validUserIdCount)
        assertEquals(listOf(27L), record.validUserIds)
        assertEquals(27L, record.sourceUserId)
        assertEquals(1_700_000_000L, record.timestampSeconds)
        assertEquals(72.5, record.values.first().value, 0.00001)
        assertEquals(14.5, record.values.last().value, 0.00001)
        assertFalse(record.isGuest)
    }

    @Test
    fun guestAndMissingMetricsArePreservedWithoutInventingValues() {
        val payload = tlv(Wpp.T_STORED_META, meta(uid = 9, userCount = 0, userIds = emptyList(), attribution = 1, timestamp = 1_700_000_001)) +
            data(type = 1, raw = 81_000, exponent = -3) + tlv(Wpp.T_NULL, byteArrayOf())
        val parsed = WppMeasurementParser.parsePayloads(listOf(payload))
        val record = parsed.records.single()
        val metrics = MeasurementMapper.metrics(record.values)

        assertTrue(record.isGuest)
        assertEquals(81.0, metrics.weight!!, 0.00001)
        assertEquals(null, metrics.fatMass)
        assertEquals(null, metrics.fatPercent)
        assertEquals(null, metrics.leanMass)
    }

    @Test
    fun userIdCntSelectsOnlyTheValidPrefixAndMultipleValidIdsStayAmbiguous() {
        val payload = tlv(
            Wpp.T_STORED_META,
            meta(uid = 10, userCount = 2, userIds = listOf(27, 44, 99), attribution = 0, timestamp = 1_700_000_003),
        ) + data(type = 1, raw = 70_000, exponent = -3) + tlv(Wpp.T_NULL, byteArrayOf())
        val record = WppMeasurementParser.parsePayloads(listOf(payload)).records.single()

        assertEquals(listOf(27L, 44L, 99L), record.userIds)
        assertEquals(listOf(27L, 44L), record.validUserIds)
        assertEquals(null, record.sourceUserId)
        assertFalse(record.isGuest)
    }

    @Test
    fun missingUserIdDoesNotGetMisclassifiedAsGuest() {
        val payload = tlv(
            Wpp.T_STORED_META,
            meta(uid = 11, userCount = 0, userIds = emptyList(), attribution = 0, timestamp = 1_700_000_004),
        ) + data(type = 1, raw = 70_000, exponent = -3) + tlv(Wpp.T_NULL, byteArrayOf())
        val record = WppMeasurementParser.parsePayloads(listOf(payload)).records.single()

        assertEquals(null, record.sourceUserId)
        assertFalse(record.isGuest)
    }

    @Test
    fun derivedHealthConnectMappingKeepsUnsupportedRawTypes() {
        val meta = meta(uid = 14, userCount = 1, userIds = listOf(7), attribution = 0, timestamp = 1_700_000_002)
        val payload = tlv(Wpp.T_STORED_META, meta) +
            data(1, 80_000, -3) + data(8, 16_000, -3) + data(11, 64, 0) +
            data(76, 35_000, -3) + data(77, 42_000, -3) + data(88, 3_000, -3) +
            data(155, 38, 0) + data(170, 5, 0) + data(226, 1_700_000, -3) + data(227, 41, 0) + data(999, 12, 0) +
            tlv(Wpp.T_NULL, byteArrayOf())
        val record = WppMeasurementParser.parsePayloads(listOf(payload)).records.single()
        val entity = MeasurementMapper.toEntity(record)
        val metrics = MeasurementMapper.metrics(record.values)

        assertEquals(20.0, metrics.fatPercent!!, 0.00001)
        assertEquals(64.0, metrics.leanMass!!, 0.00001)
        assertTrue(metrics.fatPercentDerived)
        assertTrue(metrics.leanDerived)
        assertEquals(41.0, entity.metabolicAgeYears!!, 0.00001)
        assertEquals(38.0, entity.vascularAgeYears!!, 0.00001)
        assertEquals("NIEPRZYPISANY", entity.exportStatus)
        assertFalse(entity.exportApproved)
        assertEquals(
            setOf(HealthMetric.WEIGHT, HealthMetric.BODY_FAT_PERCENT, HealthMetric.LEAN_MASS,
                HealthMetric.HEART_RATE, HealthMetric.WATER_MASS, HealthMetric.BONE_MASS, HealthMetric.BASAL_METABOLIC_RATE),
            MeasurementMapper.healthConnectMetrics(entity),
        )
        assertEquals(
            setOf(HealthMetric.WEIGHT, HealthMetric.HEART_RATE, HealthMetric.WATER_MASS,
                HealthMetric.BONE_MASS, HealthMetric.BASAL_METABOLIC_RATE),
            MeasurementMapper.healthConnectMetrics(entity, includeDerived = false),
        )
        assertEquals("999:12:0", entity.rawValues.split(';').single { it.startsWith("999:") })
        assertEquals(listOf(999), MeasurementMapper.unknownTypes(record.values))
    }

    @Test
    fun semanticDedupeDoesNotDependOnUnstableUidOrUserIds() {
        val values = listOf(WppValue(1, 72_000, -3), WppValue(8, 14_400, -3))
        val first = WppMeasurement(1, 1, listOf(3), 0, 3, 1_700_000_100, values)
        val repeated = WppMeasurement(88, 1, listOf(55, 66), 0, 3, 1_700_000_100, values)

        assertEquals(MeasurementMapper.toEntity(first).id, MeasurementMapper.toEntity(repeated).id)
    }

    @Test
    fun parserKeepsAllElevenRecordsFromOneStoredList() {
        val payload = (0 until 11).fold(byteArrayOf()) { acc, index ->
            acc + tlv(
                Wpp.T_STORED_META,
                meta(uid = index.toLong() + 1, userCount = 1, userIds = listOf(50_569_271L), attribution = 0, timestamp = 1_800_000_000L + index),
            ) + data(type = 1, raw = 87_700 - index, exponent = -3)
        } + tlv(Wpp.T_NULL, byteArrayOf())

        val parsed = WppMeasurementParser.parsePayloads(listOf(payload))

        assertTrue(parsed.endedWithNull)
        assertEquals(11, parsed.records.size)
        assertEquals(1L, parsed.records.first().uid)
        assertEquals(11L, parsed.records.last().uid)
    }

    @Test
    fun preservesAndDecodesKnownMeasurementExtensionsWithoutAssigningMeaning() {
        val metaPayload = tlv(
            Wpp.T_STORED_META,
            meta(uid = 31, userCount = 1, userIds = listOf(27), attribution = 0, timestamp = 1_800_000_031),
        ) + tlv(Wpp.T_STORED_META_EXTEND, byteArrayOf(7))
        val extensionPayload = tlv(Wpp.T_STORED_DATA_EXTEND_POS, byteArrayOf(3)) +
            tlv(Wpp.T_ALGO_PARAM, u16(0x1234) + u32(0x01020304)) +
            tlv(Wpp.T_MEASURE_ATTRIBUT, u32(0x12345678)) +
            tlv(0x7777, byteArrayOf(0x55, 0x66)) +
            data(type = 1, raw = 72_000, exponent = -3) +
            tlv(Wpp.T_NULL, byteArrayOf())

        val parsed = WppMeasurementParser.parsePayloads(listOf(metaPayload, extensionPayload))
        val record = parsed.records.single()

        assertTrue(parsed.endedWithNull)
        assertEquals(7, record.algorithm)
        assertEquals(3, record.dataExtendPosition)
        assertEquals(0x12345678L, record.measureAttribut)
        assertEquals(listOf(WppAlgoParam(0x1234, 0x01020304)), record.algoParams)
        assertEquals(
            listOf(Wpp.T_STORED_META_EXTEND, Wpp.T_STORED_DATA_EXTEND_POS, Wpp.T_ALGO_PARAM, Wpp.T_MEASURE_ATTRIBUT, 0x7777),
            record.extensionObjects.map { it.type },
        )
        assertEquals(8, parsed.rawObjects.size)
        assertEquals(1, parsed.rawObjects.first { it.type == Wpp.T_STORED_DATA_EXTEND_POS }.payloadIndex)
        assertEquals(0, parsed.rawObjects.first { it.type == Wpp.T_STORED_DATA_EXTEND_POS }.offset)
        assertEquals(listOf(0x7777), record.extensionObjects.filter { it.type !in setOf(
            Wpp.T_STORED_META_EXTEND, Wpp.T_STORED_DATA_EXTEND_POS, Wpp.T_ALGO_PARAM, Wpp.T_MEASURE_ATTRIBUT,
        ) }.map { it.type })
    }

    @Test
    fun preservesMalformedExtensionBytesEvenWhenTheyCannotBeDecoded() {
        val payload = tlv(
            Wpp.T_STORED_META,
            meta(uid = 32, userCount = 0, userIds = emptyList(), attribution = 0, timestamp = 1_800_000_032),
        ) + tlv(Wpp.T_ALGO_PARAM, byteArrayOf(0x01, 0x02, 0x03)) +
            tlv(Wpp.T_MEASURE_ATTRIBUT, byteArrayOf(0x04, 0x05)) +
            tlv(Wpp.T_NULL, byteArrayOf())

        val parsed = WppMeasurementParser.parsePayloads(listOf(payload))
        val record = parsed.records.single()

        assertTrue(record.algoParams.isEmpty())
        assertEquals(null, record.measureAttribut)
        assertEquals(
            listOf(
                Wpp.T_ALGO_PARAM to listOf<Byte>(1, 2, 3),
                Wpp.T_MEASURE_ATTRIBUT to listOf<Byte>(4, 5),
            ),
            record.extensionObjects.map { it.type to it.value.toList() },
        )
    }

    private fun meta(uid: Long, userCount: Int, userIds: List<Long>, attribution: Int, timestamp: Long): ByteArray =
        u32(uid) + byteArrayOf(userCount.toByte(), userIds.size.toByte()) + userIds.fold(byteArrayOf()) { acc, id -> acc + u32(id) } +
            byteArrayOf(attribution.toByte()) + u32(timestamp)

    private fun data(type: Int, raw: Int, exponent: Int): ByteArray =
        tlv(Wpp.T_STORED_DATA, u32(raw.toLong()) + u16(type) + u16(exponent))

    private fun tlv(type: Int, value: ByteArray): ByteArray = u16(type) + u16(value.size) + value
    private fun u16(value: Int): ByteArray = byteArrayOf((value ushr 8).toByte(), value.toByte())
    private fun u32(value: Long): ByteArray = byteArrayOf((value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte())
}
