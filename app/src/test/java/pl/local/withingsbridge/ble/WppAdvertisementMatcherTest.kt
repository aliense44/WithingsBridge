package pl.local.withingsbridge.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WppAdvertisementMatcherTest {
    @Test
    fun recognizesWbs13UuidWithEmptyOrDeviceSpecificTailWithoutAName() {
        listOf(
            "00000020-5749-5448-0010-000000000000",
            "00000020-5749-5448-0010-A1B2C3D4E5F6",
        ).forEach { uuid ->
            val match = WppAdvertisementMatcher.classify(listOf(uuid), emptyMap())

            assertEquals(AdvertisementKind.WBS13, match.kind)
            assertTrue(match.hasSupportedWbs13GattService)
        }
    }

    @Test
    fun recognizesOtherWithingsUuidAsWppButDoesNotConnectAsWbs13() {
        val match = WppAdvertisementMatcher.classify(
            listOf("00000020-5749-5448-0012-000000000000"),
            emptyMap(),
        )

        assertEquals(AdvertisementKind.WPP, match.kind)
        assertFalse(match.hasSupportedWbs13GattService)
    }

    @Test
    fun recognizesFd77ServiceDataByModelWithoutRetainingOrAssumingGattService() {
        val match = WppAdvertisementMatcher.classify(
            emptyList(),
            mapOf(WppAdvertisementMatcher.FD77_UUID to byteArrayOf(0x10, 0x10, 0x11, 0x03)),
        )

        assertEquals(AdvertisementKind.WBS13, match.kind)
        assertFalse(match.hasSupportedWbs13GattService)
    }

    @Test
    fun doesNotIdentifyUnrelatedServiceUuidAsWithings() {
        val match = WppAdvertisementMatcher.classify(
            listOf("0000180f-0000-1000-8000-00805f9b34fb"),
            emptyMap(),
        )

        assertEquals(AdvertisementKind.OTHER, match.kind)
        assertFalse(match.hasSupportedWbs13GattService)
    }

    @Test
    fun recognizesFd77AsWithingsEvenWhenPayloadCannotIdentifyModel() {
        val match = WppAdvertisementMatcher.classify(
            emptyList(),
            mapOf(WppAdvertisementMatcher.FD77_UUID to byteArrayOf(0x10)),
        )

        assertEquals(AdvertisementKind.WPP, match.kind)
        assertFalse(match.hasSupportedWbs13GattService)
    }
}
