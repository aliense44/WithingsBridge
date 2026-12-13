package pl.local.withingsbridge.devices

/** Transport and protocol are stated independently; no model is implied to support both transports. */
enum class ScaleTransportKind { BLE_GATT, BLUETOOTH_CLASSIC }

enum class ScaleProtocolKind { WPP }

enum class ScaleVerification { VERIFIED_ON_ANDROID, UNVERIFIED }

data class ScaleDescriptor(
    val id: String,
    val manufacturer: String,
    val model: String,
    val displayName: String,
    val transport: ScaleTransportKind,
    val protocol: ScaleProtocolKind,
    val verification: ScaleVerification,
    val wppModelId: Int,
    val wppServiceId: Int,
)

data class WithingsAdvertisementIdentity(val serviceId: Int, val modelId: Int)

/** Shared parser for the public Withings UUID and FD77 advertisement signatures. */
internal object ScaleAdvertisementParser {
    const val FD77_UUID = "0000fd77-0000-1000-8000-00805f9b34fb"

    fun withingsUuidIdentities(serviceUuids: Collection<String>): List<WithingsAdvertisementIdentity> =
        serviceUuids.mapNotNull(::parseWithingsUuid)

    fun fd77ModelIds(serviceData: Map<String, ByteArray>): List<Int> = serviceData
        .filterKeys { it.equals(FD77_UUID, ignoreCase = true) }
        .values
        .mapNotNull(::fd77ModelId)

    fun hasFd77ServiceData(serviceData: Map<String, ByteArray>): Boolean =
        serviceData.keys.any { it.equals(FD77_UUID, ignoreCase = true) }

    private fun parseWithingsUuid(value: String): WithingsAdvertisementIdentity? {
        val parts = value.lowercase().split('-')
        if (parts.size != 5 || parts[1] != "5749" || parts[2] != "5448") return null
        if (parts[0].length != 8 || parts[3].length != 4 || parts[4].length != 12) return null
        if (parts.any { part -> part.any { it !in '0'..'9' && it !in 'a'..'f' } }) return null
        return WithingsAdvertisementIdentity(
            serviceId = parts[0].toIntOrNull(16) ?: return null,
            modelId = parts[3].toIntOrNull(16) ?: return null,
        )
    }

    private fun fd77ModelId(payload: ByteArray): Int? {
        if (payload.size < 2) return null
        val header = ((payload[0].toInt() and 0xff) shl 8) or (payload[1].toInt() and 0xff)
        return header and 0x0fff
    }
}

interface ScaleAdapter {
    val descriptor: ScaleDescriptor

    /** Identifies this model from advertised protocol signatures, never from a mutable BLE address. */
    fun matches(serviceUuids: Collection<String>, serviceData: Map<String, ByteArray>): Boolean

    /** True only when the advertisement includes the GATT service needed by this adapter. */
    fun hasSupportedGattService(serviceUuids: Collection<String>): Boolean
}

/** The only registered adapter today: WBS13, verified with the existing Android BLE/WPP path. */
object Wbs13ScaleAdapter : ScaleAdapter {
    override val descriptor = ScaleDescriptor(
        id = "withings-body-smart-wbs13",
        manufacturer = "Withings",
        model = "WBS13",
        displayName = "Body Smart",
        transport = ScaleTransportKind.BLE_GATT,
        protocol = ScaleProtocolKind.WPP,
        verification = ScaleVerification.VERIFIED_ON_ANDROID,
        wppModelId = 0x0010,
        wppServiceId = 0x0020,
    )

    override fun matches(serviceUuids: Collection<String>, serviceData: Map<String, ByteArray>): Boolean =
        hasSupportedGattService(serviceUuids) ||
            descriptor.wppModelId in ScaleAdvertisementParser.fd77ModelIds(serviceData)

    override fun hasSupportedGattService(serviceUuids: Collection<String>): Boolean =
        ScaleAdvertisementParser.withingsUuidIdentities(serviceUuids).any {
            it.serviceId == descriptor.wppServiceId && it.modelId == descriptor.wppModelId
        }
}

object ScaleAdapterRegistry {
    /** Do not add a descriptor here until a working adapter and evidence exist. */
    val registeredAdapters: List<ScaleAdapter> = listOf(Wbs13ScaleAdapter)

    fun identify(serviceUuids: Collection<String>, serviceData: Map<String, ByteArray>): ScaleAdapter? =
        registeredAdapters.firstOrNull { it.matches(serviceUuids, serviceData) }
}
