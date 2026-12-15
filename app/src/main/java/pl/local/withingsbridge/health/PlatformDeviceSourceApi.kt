package pl.local.withingsbridge.health

import android.content.Context
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.Executor
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException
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

/** An unsupported platform API is expected on older Android; anything else is a real call failure. */
internal enum class PlatformLookupFailure {
    EXPECTED_UNSUPPORTED,
    REAL_FAILURE,
}

internal fun classifyPlatformLookupFailure(error: Throwable): PlatformLookupFailure = when (error) {
    is ClassNotFoundException,
    is NoSuchMethodException,
    is NoSuchFieldException,
    is UnsupportedOperationException,
    is NoClassDefFoundError -> PlatformLookupFailure.EXPECTED_UNSUPPORTED
    else -> PlatformLookupFailure.REAL_FAILURE
}

/** The reflection wrapper keeps the platform exception one level down in [InvocationTargetException]. */
internal fun unwrapInvocationTarget(error: Throwable): Throwable =
    (error as? InvocationTargetException)?.targetException ?: error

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
     * running device API level. A linked API that does not exist on this Android version leaves the extension
     * unknown without a diagnostic, because that absence is expected; a real lookup or invocation failure is
     * passed to [onFailure] and leaves the extension unknown so the caller can use the data-origin fallback.
     */
    fun queryUExtensionLevel(lookup: (Int) -> Int?, onFailure: (Throwable) -> Unit = {}): Int? = try {
        lookup(U_EXTENSION_BASE_API)
    } catch (error: Exception) {
        val cause = unwrapInvocationTarget(error)
        if (classifyPlatformLookupFailure(cause) == PlatformLookupFailure.REAL_FAILURE) onFailure(cause)
        null
    } catch (error: LinkageError) {
        if (classifyPlatformLookupFailure(error) == PlatformLookupFailure.REAL_FAILURE) onFailure(error)
        null
    }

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
 * response or reflection failure is reported to the caller and falls back to the Jetpack data-origin discovery.
 */
internal object PlatformDeviceSourceApi {
    /**
     * The runtime API and U Extension levels are supplied by the caller so the environment is read once per scan and
     * a U Extension lookup failure is reported by one place only.
     */
    suspend fun read(
        context: Context,
        apiLevel: Int,
        extensionLevel: Int?,
        onFailure: (method: String, error: Throwable) -> Unit = { _, _ -> },
    ): PlatformDeviceSourceSnapshot? {
        if (!PlatformDeviceSourceGuard.supports(PlatformDeviceSourceMethod.CURRENT_DEVICE, apiLevel, extensionLevel) &&
            !PlatformDeviceSourceGuard.supports(PlatformDeviceSourceMethod.ALL_DEVICES, apiLevel, extensionLevel)
        ) {
            return null
        }
        val manager = try {
            context.getSystemService(HEALTH_CONNECT_SERVICE)
        } catch (error: Exception) {
            onFailure("getSystemService($HEALTH_CONNECT_SERVICE)", error)
            null
        }
        if (manager == null) return null

        val currentResult = PlatformDeviceSourceGuard.invokeIfSupported(
            PlatformDeviceSourceMethod.CURRENT_DEVICE,
            apiLevel,
            extensionLevel,
        ) {
            request(manager, "getCurrentDeviceDataSource", onFailure)
        }
        val allDevicesResult = PlatformDeviceSourceGuard.invokeIfSupported(
            PlatformDeviceSourceMethod.ALL_DEVICES,
            apiLevel,
            extensionLevel,
        ) {
            request(manager, "getDeviceDataSources", onFailure)
        }
        if (currentResult == null && allDevicesResult == null) return null

        val current = try {
            parseDataSource(currentResult, onFailure)
        } catch (error: Exception) {
            onFailure("parseDataSource(getCurrentDeviceDataSource)", error)
            null
        }
        val listed = try {
            parseDeviceSources(allDevicesResult, onFailure)
        } catch (error: Exception) {
            onFailure("parseDeviceSources(getDeviceDataSources)", error)
            emptyList()
        }
        return PlatformDeviceSourceSnapshot(
            currentDevicePackage = current?.packageName,
            currentDevice = current,
            deviceSources = listed.associateBy { it.packageName },
        )
    }

    private suspend fun request(
        manager: Any,
        methodName: String,
        onFailure: (method: String, error: Throwable) -> Unit,
    ): Any? {
        val method = findOutcomeMethod(manager, methodName, onFailure) ?: return null
        return PlatformOutcomeWaiter(methodName, API_TIMEOUT_MILLIS, onFailure).await { onResult, onError ->
            val callbackType = method.parameterTypes[1]
            val callback = Proxy.newProxyInstance(callbackType.classLoader, arrayOf(callbackType)) { _, callbackMethod, args ->
                when (callbackMethod.name) {
                    "onResult" -> {
                        onResult(args?.firstOrNull())
                        Unit
                    }
                    "onError" -> {
                        onError(args?.firstOrNull() as? Throwable ?: missingOutcomePayload(callbackMethod.name))
                        Unit
                    }
                    else -> null
                }
            }
            val executor = Executor { command -> command.run() }
            method.invoke(manager, executor, callback)
        }
    }

    /**
     * This lookup runs only after the availability guard accepted API 37 or extension level 22, so a method that is
     * still missing there is a real reflection failure and not an expected absence of an older platform. It is
     * reported and returns null, which keeps the data-origin fallback and prevents a full metadata success. A method
     * on an unsupported Android version is never looked up, because the guard returns before this call.
     */
    internal fun findOutcomeMethod(
        manager: Any,
        methodName: String,
        onFailure: (method: String, error: Throwable) -> Unit,
    ): Method? {
        val method = try {
            manager.javaClass.methods.firstOrNull { candidate ->
                candidate.name == methodName &&
                    candidate.parameterCount == 2 &&
                    candidate.parameterTypes.getOrNull(1)?.name == OUTCOME_RECEIVER_CLASS
            }
        } catch (error: Exception) {
            onFailure("$methodName (lookup)", error)
            return null
        }
        if (method == null) {
            onFailure(
                "$methodName (missing)",
                NoSuchMethodException("$methodName was not found on the Health Connect manager"),
            )
            return null
        }
        return method
    }

    /** A platform error callback without a throwable is still reported, with its callback name only. */
    private fun missingOutcomePayload(callbackMethodName: String): Throwable =
        IllegalStateException("OutcomeReceiver.$callbackMethodName delivered no Throwable payload")

    private fun parseDeviceSources(
        value: Any?,
        onFailure: (method: String, error: Throwable) -> Unit,
    ): List<PlatformDeviceSourceInfo> {
        val sources = callNoArg(value, "getDeviceDataSources", onFailure) as? Iterable<*> ?: return emptyList()
        return sources.mapNotNull { source -> parseDataSource(source, onFailure) }
    }

    private fun parseDataSource(
        value: Any?,
        onFailure: (method: String, error: Throwable) -> Unit,
    ): PlatformDeviceSourceInfo? {
        val origin = callNoArg(value, "getDeviceDataOrigin", onFailure)
        val packageName = (callNoArg(origin, "getPackageName", onFailure) as? String)
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?: return null
        val device = callNoArg(value, "getDevice", onFailure)
        return PlatformDeviceSourceInfo(
            packageName = packageName,
            deviceType = callNoArg(device, "getType", onFailure) as? Int,
            manufacturer = (callNoArg(device, "getManufacturer", onFailure) as? String)?.trim()?.takeIf(String::isNotEmpty),
            model = (callNoArg(device, "getModel", onFailure) as? String)?.trim()?.takeIf(String::isNotEmpty),
            displayName = (callNoArg(device, "getDisplayName", onFailure) as? String)?.trim()?.takeIf(String::isNotEmpty),
        )
    }

    /** Invokes one metadata getter and reports a failure instead of dropping it silently. */
    private fun callNoArg(
        value: Any?,
        methodName: String,
        onFailure: (method: String, error: Throwable) -> Unit,
    ): Any? {
        val target = value ?: return null
        val method = target.javaClass.methods
            .firstOrNull { candidate -> candidate.name == methodName && candidate.parameterCount == 0 }
            ?: return null
        return try {
            method.invoke(target)
        } catch (error: Exception) {
            onFailure("$methodName (invoke)", unwrapInvocationTarget(error))
            null
        }
    }

    /** U Extension level reported by the platform, or null when the lookup is unavailable on this Android version. */
    internal fun uExtensionLevel(onFailure: (method: String, error: Throwable) -> Unit = { _, _ -> }): Int? =
        PlatformDeviceSourceGuard.queryUExtensionLevel(::reflectedExtensionVersion) { error ->
            onFailure(EXTENSION_METHOD, error)
        }

    /**
     * Reflection avoids directly linking android.os.ext.SdkExtensions on an unsupported Android version. The
     * caller supplies the U Extension identifier; the running device API level is never used as that identifier.
     * A missing class or method returns null as an expected absence; an invocation failure is left to the caller so
     * it can be classified and reported.
     */
    private fun reflectedExtensionVersion(extension: Int): Int? {
        val extensions = try {
            Class.forName(SDK_EXTENSIONS_CLASS)
        } catch (error: ClassNotFoundException) {
            return null
        }
        val method = try {
            extensions.getMethod("getExtensionVersion", Int::class.javaPrimitiveType)
        } catch (error: NoSuchMethodException) {
            return null
        }
        return method.invoke(null, extension) as? Int
    }

    private const val HEALTH_CONNECT_SERVICE = "healthconnect"
    private const val OUTCOME_RECEIVER_CLASS = "android.os.OutcomeReceiver"
    private const val SDK_EXTENSIONS_CLASS = "android.os.ext.SdkExtensions"
    private const val EXTENSION_METHOD = "SdkExtensions.getExtensionVersion"
    private const val API_TIMEOUT_MILLIS = 5_000L
}

/**
 * Waits for one platform OutcomeReceiver call and reports every non-delivery path: an error callback, a thrown
 * invocation and a timeout. A delivered null result is still a result, so a timeout is reported only when the call
 * never settled. Cancellation is always rethrown and never converted into a failure.
 */
internal class PlatformOutcomeWaiter(
    private val methodName: String,
    private val timeoutMillis: Long,
    private val onFailure: (method: String, error: Throwable) -> Unit,
) {
    suspend fun await(register: (onResult: (Any?) -> Unit, onError: (Throwable) -> Unit) -> Unit): Any? {
        val settled = AtomicBoolean(false)
        val result: Any? = withTimeoutOrNull(timeoutMillis) {
            suspendCancellableCoroutine<Any?> { continuation ->
                val fail: (String, Throwable) -> Unit = { method, error ->
                    if (continuation.isActive && settled.compareAndSet(false, true)) {
                        onFailure(method, error)
                        continuation.resume(null)
                    }
                }
                try {
                    register(
                        { value ->
                            if (continuation.isActive && settled.compareAndSet(false, true)) {
                                continuation.resume(value)
                            }
                        },
                        { error -> fail("$methodName (onError)", error) },
                    )
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    fail("$methodName (invoke)", unwrapInvocationTarget(error))
                }
            }
        }
        if (settled.compareAndSet(false, true)) {
            onFailure(
                "$methodName (timeout)",
                TimeoutException("no OutcomeReceiver answer within $timeoutMillis ms"),
            )
        }
        return result
    }
}
