package pl.local.withingsbridge.ble

/**
 * Bounded retry for a rejected local GATT write request. This only decides whether to hand the same fragment to the
 * stack again; it never changes fragment size, order or WPP framing.
 */
internal object WriteRetryPolicy {
    /** BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY (API 33+). */
    const val WRITE_REQUEST_BUSY = 201
    /** BluetoothGatt.GATT_FAILURE, the value legacy writeCharacteristic() failures are mapped to. */
    const val LEGACY_FAILURE = 257
    const val MAX_ATTEMPTS = 3
    private const val BASE_DELAY_MS = 40L

    fun isRetryable(status: Int): Boolean = status == WRITE_REQUEST_BUSY || status == LEGACY_FAILURE

    /** [attemptsUsed] counts retries already performed for the current fragment. */
    fun shouldRetry(status: Int, attemptsUsed: Int): Boolean = isRetryable(status) && attemptsUsed < MAX_ATTEMPTS

    fun delayMillis(attemptsUsed: Int): Long = BASE_DELAY_MS * (attemptsUsed + 1)
}
