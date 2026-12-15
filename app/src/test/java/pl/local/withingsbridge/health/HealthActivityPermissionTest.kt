package pl.local.withingsbridge.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.R
import pl.local.withingsbridge.ui.activityPermissionMessageRes

/**
 * Tests the pure decision layers behind the permission screen: a failed feature-status read is reported and falls
 * back safely, and a failed granted-permission read is never presented as "the user has not granted anything".
 */
class HealthActivityPermissionTest {
    private val environment = ActivityScanEnvironment(apiLevel = 36, extensionLevel = null)
    private val failures = mutableListOf<ActivityScanFailure>()

    @Test
    fun featureStatusFailureIsReportedAsPermissionsStageAndFallsBackToFalse() {
        val available = historyFeatureAvailableOrFalse(
            readStatus = { throw IllegalStateException("feature read failed 12345") },
            environment = environment,
            onFailure = { failure -> failures += failure },
        )

        assertFalse(available)
        assertEquals(1, failures.size)
        assertEquals(ActivityScanStage.PERMISSIONS, failures[0].stage)
        assertEquals("HealthConnectFeatures.getFeatureStatus", failures[0].method)
        assertEquals("java.lang.IllegalStateException", failures[0].exceptionClass)
        assertTrue(failures[0].message.orEmpty().contains("<n>"))
    }

    @Test
    fun featureStatusSuccessIsNotReported() {
        val available = historyFeatureAvailableOrFalse(
            readStatus = { true },
            environment = environment,
            onFailure = { failure -> failures += failure },
        )

        assertTrue(available)
        assertTrue(failures.isEmpty())
    }

    @Test
    fun permissionNoticeDistinguishesFailedReadFromMissingGrant() {
        assertEquals(
            ActivityPermissionNotice.PERMISSION_MISSING,
            activityPermissionNotice(ActivityPermissionState()),
        )
        assertEquals(
            ActivityPermissionNotice.PERMISSION_READ_FAILED,
            activityPermissionNotice(ActivityPermissionState(grantedReadFailed = true)),
        )
    }

    @Test
    fun failedPermissionReadDoesNotChangeGrantedPermissions() {
        val failed = ActivityPermissionState(grantedReadFailed = true)
        assertFalse(failed.hasAnyActivityPermission)
        assertTrue(failed.granted.isEmpty())

        val grantedBeforeFailure = ActivityPermissionState(
            granted = setOf(HealthActivityPolicy.PERMISSION_STEPS),
            grantedReadFailed = true,
        )
        assertTrue(grantedBeforeFailure.stepsGranted)
        assertEquals(setOf(HealthActivityPolicy.PERMISSION_STEPS), grantedBeforeFailure.granted)
    }

    @Test
    fun externalPermissionReadFailureMapsToReadFailedMessage() {
        val failed = unreadActivityPermissionState()
        val notice = activityPermissionNotice(failed)

        assertEquals(ActivityPermissionNotice.PERMISSION_READ_FAILED, notice)
        assertEquals(R.string.activity_status_permission_read_failed, activityPermissionMessageRes(notice))
        assertNotEquals(R.string.activity_status_permission, activityPermissionMessageRes(notice))
        assertEquals(
            R.string.activity_status_permission,
            activityPermissionMessageRes(activityPermissionNotice(ActivityPermissionState())),
        )
        assertFalse(failed.hasAnyActivityPermission)
        assertTrue(failed.granted.isEmpty())
    }
}
