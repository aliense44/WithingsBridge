package pl.local.withingsbridge.health

import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Tests the extracted platform-outcome layer. An error callback, a thrown invocation and a timeout are reported,
 * an unsupported platform API is not, and cancellation is never converted into a failure.
 */
class PlatformOutcomeWaiterTest {
    private val failures = mutableListOf<Pair<String, Throwable>>()

    private fun waiter(timeoutMillis: Long = 1_000L) = PlatformOutcomeWaiter(
        methodName = "getDeviceDataSources",
        timeoutMillis = timeoutMillis,
        onFailure = { method, error -> failures += method to error },
    )

    @Test
    fun errorCallbackIsReportedWithClassMessageAndStack() = runBlocking {
        val result = waiter().await { _, onError -> onError(IllegalStateException("rejected by platform")) }

        assertNull(result)
        assertEquals(1, failures.size)
        assertEquals("getDeviceDataSources (onError)", failures[0].first)
        val error = failures[0].second
        assertEquals("java.lang.IllegalStateException", error.javaClass.name)
        assertEquals("rejected by platform", error.message)
        assertTrue(error.stackTrace.isNotEmpty())
    }

    @Test
    fun timeoutIsReportedWhenCallNeverSettles() = runBlocking {
        val result = waiter(timeoutMillis = 25L).await { _, _ -> }

        assertNull(result)
        assertEquals(1, failures.size)
        assertEquals("getDeviceDataSources (timeout)", failures[0].first)
        assertTrue(failures[0].second is TimeoutException)
        assertTrue(failures[0].second.message.orEmpty().contains("25"))
    }

    @Test
    fun deliveredResultIsNotReportedAsTimeout() = runBlocking {
        val result = waiter().await { onResult, _ -> onResult("delivered") }

        assertEquals("delivered", result)
        assertTrue(failures.isEmpty())
    }

    @Test
    fun thrownRegistrationIsReportedAsInvokeFailure() = runBlocking {
        val result = waiter().await { _, _ -> throw IllegalAccessException("denied") }

        assertNull(result)
        assertEquals(1, failures.size)
        assertEquals("getDeviceDataSources (invoke)", failures[0].first)
        assertEquals("java.lang.IllegalAccessException", failures[0].second.javaClass.name)
    }

    @Test
    fun cancellationFromRegistrationIsRethrownWithoutFailure() = runBlocking {
        try {
            waiter().await { _, _ -> throw CancellationException("stop") }
            fail("CancellationException must be rethrown")
        } catch (expected: CancellationException) {
            assertTrue(failures.isEmpty())
        }
    }

    @Test
    fun realLookupFailureIsReportedButMissingApiIsNot() {
        val reported = mutableListOf<Throwable>()

        val real = PlatformDeviceSourceGuard.queryUExtensionLevel(
            lookup = { throw IllegalStateException("extension lookup failed") },
            onFailure = { error -> reported += error },
        )
        val missingMethod = PlatformDeviceSourceGuard.queryUExtensionLevel(
            lookup = { throw NoSuchMethodException("getExtensionVersion") },
            onFailure = { error -> reported += error },
        )
        val missingClass = PlatformDeviceSourceGuard.queryUExtensionLevel(
            lookup = { throw ClassNotFoundException("android.os.ext.SdkExtensions") },
            onFailure = { error -> reported += error },
        )

        assertNull(real)
        assertNull(missingMethod)
        assertNull(missingClass)
        assertEquals(1, reported.size)
        assertEquals("extension lookup failed", reported[0].message)
        assertEquals(PlatformLookupFailure.REAL_FAILURE, classifyPlatformLookupFailure(IllegalStateException()))
        assertEquals(
            PlatformLookupFailure.EXPECTED_UNSUPPORTED,
            classifyPlatformLookupFailure(NoSuchMethodException()),
        )
        assertEquals(
            PlatformLookupFailure.EXPECTED_UNSUPPORTED,
            classifyPlatformLookupFailure(ClassNotFoundException()),
        )
    }

    @Test
    fun realLinkageErrorIsReportedButExpectedNoClassDefFoundErrorIsNot() {
        val reported = mutableListOf<Throwable>()

        val missingClass = PlatformDeviceSourceGuard.queryUExtensionLevel(
            lookup = { throw NoClassDefFoundError("android.os.ext.SdkExtensions") },
            onFailure = { error -> reported += error },
        )
        val realLinkage = PlatformDeviceSourceGuard.queryUExtensionLevel(
            lookup = { throw UnsatisfiedLinkError("native lookup failed") },
            onFailure = { error -> reported += error },
        )

        assertNull(missingClass)
        assertNull(realLinkage)
        assertEquals(1, reported.size)
        assertTrue(reported[0] is UnsatisfiedLinkError)
        assertEquals(
            PlatformLookupFailure.EXPECTED_UNSUPPORTED,
            classifyPlatformLookupFailure(NoClassDefFoundError()),
        )
        assertEquals(
            PlatformLookupFailure.REAL_FAILURE,
            classifyPlatformLookupFailure(UnsatisfiedLinkError()),
        )
    }

    @Test
    fun unsupportedRuntimeSkipsLookupWhileSupportedRuntimeReportsMissingMethod() {
        var unsupportedCalls = 0
        val unsupportedFailures = mutableListOf<Pair<String, Throwable>>()
        val unsupported = PlatformDeviceSourceGuard.invokeIfSupported(
            PlatformDeviceSourceMethod.ALL_DEVICES,
            29,
            null,
        ) {
            unsupportedCalls += 1
            PlatformDeviceSourceApi.findOutcomeMethod(Any(), "getDeviceDataSources") { method, error ->
                unsupportedFailures += method to error
            }
        }

        assertNull(unsupported)
        assertEquals(0, unsupportedCalls)
        assertTrue(unsupportedFailures.isEmpty())

        var supportedCalls = 0
        val supportedFailures = mutableListOf<Pair<String, Throwable>>()
        val supported = PlatformDeviceSourceGuard.invokeIfSupported(
            PlatformDeviceSourceMethod.ALL_DEVICES,
            37,
            22,
        ) {
            supportedCalls += 1
            PlatformDeviceSourceApi.findOutcomeMethod(Any(), "getDeviceDataSources") { method, error ->
                supportedFailures += method to error
            }
        }

        assertNull(supported)
        assertEquals(1, supportedCalls)
        assertEquals(1, supportedFailures.size)
        assertTrue(supportedFailures[0].second is NoSuchMethodException)
        assertTrue(supportedFailures[0].first.contains("getDeviceDataSources"))
    }
}
