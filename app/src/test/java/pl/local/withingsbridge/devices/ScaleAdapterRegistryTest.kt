package pl.local.withingsbridge.devices

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.ble.AdvertisementKind
import pl.local.withingsbridge.ble.WppAdvertisementMatcher

class ScaleAdapterRegistryTest {
    @Test
    fun registryContainsOnlyTheVerifiedWbs13Adapter() {
        assertEquals(listOf("WBS13"), ScaleAdapterRegistry.registeredAdapters.map { it.descriptor.model })
        assertEquals(ScaleVerification.VERIFIED_ON_ANDROID, Wbs13ScaleAdapter.descriptor.verification)
        assertEquals(ScaleTransportKind.BLE_GATT, Wbs13ScaleAdapter.descriptor.transport)
        assertEquals(ScaleProtocolKind.WPP, Wbs13ScaleAdapter.descriptor.protocol)
    }

    @Test
    fun recognizesWbs13FromItsWppUuidWithoutAnAddressOrName() {
        val serviceUuid = "00000020-5749-5448-0010-010203040506"
        assertSame(Wbs13ScaleAdapter, ScaleAdapterRegistry.identify(listOf(serviceUuid), emptyMap()))
        assertTrue(Wbs13ScaleAdapter.hasSupportedGattService(listOf(serviceUuid)))
        assertEquals(AdvertisementKind.WBS13, WppAdvertisementMatcher.classify(listOf(serviceUuid), emptyMap()).kind)
    }

    @Test
    fun identifiesWbs13Fd77SignatureButDoesNotPretendItContainsGattService() {
        val fd77 = ScaleAdvertisementParser.FD77_UUID
        assertSame(Wbs13ScaleAdapter, ScaleAdapterRegistry.identify(emptyList(), mapOf(fd77 to byteArrayOf(0x00, 0x10))))
        val match = WppAdvertisementMatcher.classify(emptyList(), mapOf(fd77 to byteArrayOf(0x00, 0x10)))
        assertEquals(AdvertisementKind.WBS13, match.kind)
        assertFalse(match.hasSupportedWbs13GattService)
    }

    @Test
    fun doesNotClaimAnUnregisteredModelIsSupported() {
        val unknownModelUuid = "00000020-5749-5448-0013-010203040506"
        assertNull(ScaleAdapterRegistry.identify(listOf(unknownModelUuid), emptyMap()))
        assertEquals(AdvertisementKind.WPP, WppAdvertisementMatcher.classify(listOf(unknownModelUuid), emptyMap()).kind)
    }

    @Test
    fun doesNotUseStableAddressOrFriendlyNameForIdentification() {
        val serviceUuid = "00000020-5749-5448-0010-ffffffffffff"
        assertTrue(Wbs13ScaleAdapter.matches(listOf(serviceUuid), emptyMap()))
        assertFalse(Wbs13ScaleAdapter.matches(emptyList(), emptyMap()))
    }
}
