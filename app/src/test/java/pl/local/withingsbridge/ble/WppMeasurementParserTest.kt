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
    fun keepsAlgorithmVersionAlgoParamsFirmwarePositionAndUnknownTlvs() {
        val payload = tlv(
            Wpp.T_STORED_META,
            meta(uid = 31, userCount = 1, userIds = listOf(27), attribution = 0, timestamp = 1_800_000_100),
        ) +
            tlv(Wpp.T_STORED_META_EXTEND, byteArrayOf(0)) +
            tlv(Wpp.T_FIRMWARE_VERSION, u32(0x01020304L)) +
            tlv(Wpp.T_MEASURE_ATTRIBUT, u32(9)) +
            data(type = 177, raw = 451, exponent = 0) +
            tlv(Wpp.T_ALGORITHM_VERSION, u32(77) + u32(4)) +
            tlv(Wpp.T_ALGO_PARAM, u16(7) + u32(555)) +
            tlv(Wpp.T_ALGO_PARAM, u16(8) + u32(666)) +
            tlv(Wpp.T_STORED_DATA_EXTEND_POS, byteArrayOf(3)) +
            data(type = 178, raw = 409, exponent = 0) +
            tlv(Wpp.T_ALGORITHM_VERSION, u32(78) + u32(5)) +
            tlv(3000, byteArrayOf(0xca.toByte(), 0xfe.toByte())) +
            tlv(Wpp.T_NULL, byteArrayOf())

        val parsed = WppMeasurementParser.parsePayloads(listOf(payload))
        val record = parsed.records.single()

        assertEquals(0, record.algorithm)
        assertEquals(0x01020304, record.firmwareVersion)
        assertEquals(9L, record.measureAttribut)
        assertEquals(2, record.values.size)

        assertEquals(
            listOf(0, 1),
            parsed.rawObjects.filter { it.type == Wpp.T_STORED_DATA }.map { it.measurementIndex },
        )
        assertEquals(
            listOf(0, 1),
            parsed.rawObjects.filter { it.type == Wpp.T_ALGORITHM_VERSION }.map { it.measurementIndex },
        )

        val first = record.values[0]
        assertEquals(177, first.type)
        assertEquals(451, first.rawValue)
        assertEquals(3, first.position)
        assertEquals(listOf(WppAlgorithmVersion(77, 4)), first.algorithmVersions)
        assertEquals(listOf(WppAlgorithmParameter(7, 555), WppAlgorithmParameter(8, 666)), first.algorithmParameters)

        val second = record.values[1]
        assertEquals(178, second.type)
        assertEquals(listOf(WppAlgorithmVersion(78, 5)), second.algorithmVersions)
        assertTrue(second.algorithmParameters.isEmpty())

        val unknownObject = record.rawObjects.single { it.type == 3000 }
        assertEquals("CAFE", unknownObject.valueHex)
        assertEquals(null, unknownObject.measurementIndex)

        val diagnostic = WppDiagnosticFormatter.format(record)
        assertTrue(diagnostic.contains("AlgorithmVersion: type=77, version=4"))
        assertTrue(diagnostic.contains("AlgoParam: id=7, value=555"))
        assertTrue(diagnostic.contains("valueHex=CAFE"))

        val entity = MeasurementMapper.toEntity(record)
        assertTrue(entity.wppDiagnostics.contains("AlgorithmVersion: type=77, version=4"))
        assertTrue(entity.wppDiagnostics.contains("AlgoParam: id=7, value=555"))
    }


    @Test
    fun preservesUnknownTlvBeforeFirstMeasurementWithoutInventingValueAssociation() {
        val payload = tlv(3001, byteArrayOf(0x12, 0x34)) +
            tlv(
                Wpp.T_STORED_META,
                meta(uid = 32, userCount = 1, userIds = listOf(27), attribution = 0, timestamp = 1_800_000_101),
            ) +
            data(type = 189, raw = 517, exponent = 0) +
            tlv(Wpp.T_NULL, byteArrayOf())

        val record = WppMeasurementParser.parsePayloads(listOf(payload)).records.single()
        val leading = record.rawObjects.single { it.type == 3001 }

        assertEquals("1234", leading.valueHex)
        assertEquals(null, leading.measurementIndex)
    }

    @Test
    fun malformedKnownExtensionLengthIsPreservedButNotDecoded() {
        val payload = tlv(
            Wpp.T_STORED_META,
            meta(uid = 33, userCount = 1, userIds = listOf(27), attribution = 0, timestamp = 1_800_000_102),
        ) +
            data(type = 177, raw = 451, exponent = 0) +
            tlv(Wpp.T_ALGO_PARAM, byteArrayOf(0x00, 0x07, 0x00)) +
            tlv(Wpp.T_ALGORITHM_VERSION, byteArrayOf(0x00, 0x00, 0x00)) +
            tlv(Wpp.T_NULL, byteArrayOf())

        val parsed = WppMeasurementParser.parsePayloads(listOf(payload))
        val record = parsed.records.single()
        val value = record.values.single()

        assertTrue(value.algorithmParameters.isEmpty())
        assertTrue(value.algorithmVersions.isEmpty())
        assertTrue(record.rawObjects.any { it.type == Wpp.T_ALGO_PARAM && it.measurementIndex == null })
        assertTrue(record.rawObjects.any { it.type == Wpp.T_ALGORITHM_VERSION && it.measurementIndex == null })
        assertEquals(
            listOf(Wpp.T_STORED_META, Wpp.T_STORED_DATA, Wpp.T_ALGO_PARAM, Wpp.T_ALGORITHM_VERSION, Wpp.T_NULL),
            parsed.rawObjects.map { it.type },
        )
        assertEquals("000700", parsed.rawObjects[2].valueHex)
    }

    @Test
    fun rawObjectIndexPreservesWireOrderPayloadIndexesAndHeaderOffsets() {
        val leadingUnknown = tlv(3001, byteArrayOf(0x12, 0x34))
        val storedMeta = tlv(
            Wpp.T_STORED_META,
            meta(uid = 44, userCount = 0, userIds = emptyList(), attribution = 0, timestamp = 1_800_000_104),
        )
        val metaExtend = tlv(Wpp.T_STORED_META_EXTEND, byteArrayOf(9))
        val firstPayload = leadingUnknown + storedMeta + metaExtend

        val storedData = data(type = 177, raw = 451, exponent = 0)
        // This is a structurally valid TLV whose known extension payload has an invalid length.
        val malformedAlgoParam = tlv(Wpp.T_ALGO_PARAM, byteArrayOf(0x01, 0x02, 0x03))
        val terminator = tlv(Wpp.T_NULL, byteArrayOf())
        val secondPayload = storedData + malformedAlgoParam + terminator

        val parsed = WppMeasurementParser.parsePayloads(listOf(firstPayload, secondPayload))

        assertTrue(parsed.endedWithNull)
        assertEquals(
            listOf(3001, Wpp.T_STORED_META, Wpp.T_STORED_META_EXTEND, Wpp.T_STORED_DATA, Wpp.T_ALGO_PARAM, Wpp.T_NULL),
            parsed.rawObjects.map { it.type },
        )
        assertEquals(listOf(0, 0, 0, 1, 1, 1), parsed.rawObjects.map { it.payloadIndex })
        assertEquals(listOf(0, 6, 21, 0, 12, 19), parsed.rawObjects.map { it.offset })
        assertEquals("1234", parsed.rawObjects.first().valueHex)
        assertEquals("010203", parsed.rawObjects[4].valueHex)

        val record = parsed.records.single()
        val leading = record.rawObjects.single { it.type == 3001 }
        assertEquals(null, leading.measurementIndex)
        assertEquals(0, leading.payloadIndex)
        assertEquals(0, leading.offset)

        val malformed = record.rawObjects.single { it.type == Wpp.T_ALGO_PARAM }
        assertEquals(null, malformed.measurementIndex)
        assertEquals(1, malformed.payloadIndex)
        assertEquals(12, malformed.offset)
        assertTrue(record.values.single().algorithmParameters.isEmpty())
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

    private fun meta(uid: Long, userCount: Int, userIds: List<Long>, attribution: Int, timestamp: Long): ByteArray =
        u32(uid) + byteArrayOf(userCount.toByte(), userIds.size.toByte()) + userIds.fold(byteArrayOf()) { acc, id -> acc + u32(id) } +
            byteArrayOf(attribution.toByte()) + u32(timestamp)

    private fun data(type: Int, raw: Int, exponent: Int): ByteArray =
        tlv(Wpp.T_STORED_DATA, u32(raw.toLong()) + u16(type) + u16(exponent))

    private fun tlv(type: Int, value: ByteArray): ByteArray = u16(type) + u16(value.size) + value
    private fun u16(value: Int): ByteArray = byteArrayOf((value ushr 8).toByte(), value.toByte())
    private fun u32(value: Long): ByteArray = byteArrayOf((value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte())
}
