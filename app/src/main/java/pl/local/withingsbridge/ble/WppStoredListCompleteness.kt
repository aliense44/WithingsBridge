package pl.local.withingsbridge.ble

/** Diagnostic classification only; this result must never gate, reject, or alter measurement synchronization. */
internal enum class WppStoredListCompletenessResult(val label: String) {
    MATCH("match"),
    MISMATCH("mismatch"),
    UNKNOWN("unknown"),
}

/** Counts observed for one successfully parsed stored-list response. */
internal data class WppStoredListCompleteness(
    val expectedCount: Int?,
    val actualCount: Int,
    val objectCount: Int,
    val result: WppStoredListCompletenessResult,
) {
    companion object {
        fun classify(expectedCount: Int?, actualCount: Int, objectCount: Int): WppStoredListCompleteness {
            val result = when {
                expectedCount == null || expectedCount < 0 -> WppStoredListCompletenessResult.UNKNOWN
                expectedCount == actualCount -> WppStoredListCompletenessResult.MATCH
                else -> WppStoredListCompletenessResult.MISMATCH
            }
            return WppStoredListCompleteness(
                expectedCount = expectedCount,
                actualCount = actualCount,
                objectCount = objectCount,
                result = result,
            )
        }
    }
}
