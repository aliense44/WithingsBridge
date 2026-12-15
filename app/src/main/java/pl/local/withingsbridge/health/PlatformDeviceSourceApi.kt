package pl.local.withingsbridge.health

import android.content.Context
import android.os.Build
import java.lang.reflect.Proxy
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Metadata returned by the platform device-source APIs. The package name is the only identity used by the app. */
internal data class PlatformDeviceSourceInfo(
    val packageName: String,
    val deviceType: Int? = null,
    val manufacturer: String? = null,
    val model: String? = null,
    val displayName: String? = null,
)

internal data class PlatformDeviceSourceSnapshot(
    val currentDevicePackage: String? = null,
    val currentDevice: PlatformDeviceSourceInfo? = null,
    val deviceSources: Map<String, PlatformDeviceSourceInfo> = emptyMap(),
) {
    /** The current phone is useful even when the all-devices response omitted or partially returned metadata. */
    fun metadataByPackage(): Map<String, PlatformDeviceSourceInfo> = buildMap {
        putAll(deviceSources)
        currentDevice?.let { current -> putIfAbsent(current.packageName, current) }
    }
}

/**
 * The two platform methods are gated independently even though the current official contract gives both the same
 * alternative availability paths: API level 37 or newer, or Android 14/API 34 with U Extensions 22 or newer.
 * Keeping separate requirements prevents one method's future availability from being inferred for the other.
 */
internal enum class PlatformDeviceSourceMethod(
    val platformApiLevel: Int,
    val extensionBaseApiLevel: Int,
    val requiredExtension: Int,
) {
    CURRENT_DEVICE(platformApiLevel = 37, extensionBaseApiLevel = 34, requiredExtension = 22),
    ALL_DEVICES(platformApiLevel = 37, extensionBaseApiLevel = 34, requiredExtension = 22),
}

internal object PlatformDeviceSourceGuard {
    /** Build.VERSION_CODES.UPSIDE_DOWN_CAKE, the identifier used for U Extensions. */
    const val U_EXTENSION_BASE_API = 34

    fun supports(method: PlatformDeviceSourceMethod, apiLevel: Int, extensionLevel: Int?): Boolean =
        apiLevel >= method.platformApiLevel ||
            (apiLevel >= method.extensionBaseApiLevel &&
                extensionLevel != null &&
                extensionLevel >= method.requiredExtension)

    /**
     * Queries the U Extension specifically. The supplied lookup receives the extension identifier, never the
     * running device API level. Any lookup failure leaves the extension unknown so the caller can use fallback.
     */
    fun queryUExtensionLevel(lookup: (Int) -> Int?): Int? =
        runCatching { lookup(U_EXTENSION_BASE_API) }.getOrNull()

    /** The call block is not evaluated on an unsupported runtime, before any framework class or method is touched. */
    inline fun <T> invokeIfSupported(
        method: PlatformDeviceSourceMethod,
        apiLevel: Int,
        extensionLevel: Int?,
        call: () -> T,
    ): T? = if (supports(method, apiLevel, extensionLevel)) call() else null
}

/**
 * Optional reflection adapter for HealthConnectManager device-source APIs. The installed compile platform exposes only
 * SDK extension 17, so this project cannot compile direct references to these extension-22 classes/methods. The
 * adapter therefore does not load or link them on unsupported Android versions; any service, method, permission,
 * response or reflection failure falls back to the existing Jetpack data-origin discovery.
 */
internal object PlatformDeviceSourceApi {
    suspend fun read(context: Context): PlatformDeviceSourceSnapshot? {
        val apiLevel = Build.VERSION.SDK_INT
        val extensionLevel = PlatformDeviceSourceGuard.queryUExtensionLevel(::reflectedExtensionVersion)
        if (!PlatformDeviceSourceGuard.supports(PlatformDeviceSourceMethod.CURRENT_DEVICE, apiLevel, extensionLevel) &&
            !PlatformDeviceSourceGuard.supports(PlatformDeviceSourceMethod.ALL_DEVICES, apiLevel, extensionLevel)
        ) {
            return null
        }
        val manager = runCatching { context.getSystemService(HEALTH_CONNECT_SERVICE) }.getOrNull() ?: return null

        val currentResult = PlatformDeviceSourceGuard.invokeIfSupported(
            PlatformDeviceSourceMethod.CURRENT_DEVICE,
            apiLevel,
            extensionLevel,
        ) {
            request(manager, "getCurrentDeviceDataSource")
        }
        val allDevicesResult = PlatformDeviceSourceGuard.invokeIfSupported(
            PlatformDeviceSourceMethod.ALL_DEVICES,
            apiLevel,
            extensionLevel,
        ) {
            request(manager, "getDeviceDataSources")
        }
        if (currentResult == null && allDevicesResult == null) return null

        val current = parseDataSource(currentResult)
        val listed = parseDeviceSources(allDevicesResult)
        return PlatformDeviceSourceSnapshot(
            currentDevicePackage = current?.packageName,
            currentDevice = current,
            deviceSources = listed.associateBy { it.packageName },
        )
    }

    private suspend fun request(manager: Any, methodName: String): Any? {
        val method = runCatching {
            manager.javaClass.methods.firstOrNull { candidate ->
                candidate.name == methodName &&
                    candidate.parameterCount == 2 &&
                    candidate.parameterTypes.getOrNull(1)?.name == OUTCOME_RECEIVER_CLASS
            }
        }.getOrNull() ?: return null

        return withTimeoutOrNull(API_TIMEOUT_MILLIS) {
            suspendCancellableCoroutine { continuation ->
                try {
                    val callbackType = method.parameterTypes[1]
                    val callback = Proxy.newProxyInstance(callbackType.classLoader, arrayOf(callbackType)) { _, callbackMethod, args ->
                        when (callbackMethod.name) {
                            "onResult" -> {
                                if (continuation.isActive) continuation.resume(args?.firstOrNull())
                                Unit
                            }
                            "onError" -> {
                                if (continuation.isActive) continuation.resume(null)
                                Unit
                            }
                            else -> null
                        }
                    }
                    val executor = Executor { command -> command.run() }
                    method.invoke(manager, executor, callback)
                } catch (_: Throwable) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
    }

    private fun parseDeviceSources(value: Any?): List<PlatformDeviceSourceInfo> {
        val sources = callNoArg(value, "getDeviceDataSources") as? Iterable<*> ?: return emptyList()
        return sources.mapNotNull(::parseDataSource)
    }

    private fun parseDataSource(value: Any?): PlatformDeviceSourceInfo? {
        val origin = callNoArg(value, "getDeviceDataOrigin")
        val packageName = (callNoArg(origin, "getPackageName") as? String)
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?: return null
        val device = callNoArg(value, "getDevice")
        return PlatformDeviceSourceInfo(
            packageName = packageName,
            deviceType = callNoArg(device, "getType") as? Int,
            manufacturer = (callNoArg(device, "getManufacturer") as? String)?.trim()?.takeIf(String::isNotEmpty),
            model = (callNoArg(device, "getModel") as? String)?.trim()?.takeIf(String::isNotEmpty),
            displayName = (callNoArg(device, "getDisplayName") as? String)?.trim()?.takeIf(String::isNotEmpty),
        )
    }

    private fun callNoArg(value: Any?, methodName: String): Any? = runCatching {
        value?.javaClass?.methods
            ?.firstOrNull { method -> method.name == methodName && method.parameterCount == 0 }
            ?.invoke(value)
    }.getOrNull()

    /**
     * Reflection avoids directly linking android.os.ext.SdkExtensions on an unsupported Android version. The
     * caller supplies the U Extension identifier; the running device API level is never used as that identifier.
     */
    private fun reflectedExtensionVersion(extension: Int): Int? = runCatching {
        val extensions = Class.forName(SDK_EXTENSIONS_CLASS)
        val method = extensions.getMethod("getExtensionVersion", Int::class.javaPrimitiveType)
        method.invoke(null, extension) as? Int
    }.getOrNull()

    private const val HEALTH_CONNECT_SERVICE = "healthconnect"
    private const val OUTCOME_RECEIVER_CLASS = "android.os.OutcomeReceiver"
    private const val SDK_EXTENSIONS_CLASS = "android.os.ext.SdkExtensions"
    private const val API_TIMEOUT_MILLIS = 5_000L
}
