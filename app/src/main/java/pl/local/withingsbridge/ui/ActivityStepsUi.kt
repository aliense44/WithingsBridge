package pl.local.withingsbridge.ui

import pl.local.withingsbridge.health.ActivityStepDay
import pl.local.withingsbridge.health.ActivityStepSource

internal enum class ActivityStepsStatus {
    IDLE,
    LOADING,
    CONTENT,
    NO_SOURCE,
    NO_PERMISSION,
    PERMISSION_READ_FAILED,
    UNAVAILABLE,
    HISTORY_PERMISSION,
    HISTORY_UNAVAILABLE,
    ERROR,
}

/** A source result stays separate from every other source; values are never combined across writers. */
internal data class ActivityStepSourceState(
    val source: ActivityStepSource,
    val todaySteps: Long? = null,
    val days: List<ActivityStepDay> = emptyList(),
    val readFailed: Boolean = false,
    val readAtMillis: Long? = null,
)

internal data class ActivityStepsUiState(
    val status: ActivityStepsStatus = ActivityStepsStatus.IDLE,
    val sources: List<ActivityStepSourceState> = emptyList(),
    val readAtMillis: Long? = null,
    val message: String? = null,
)
