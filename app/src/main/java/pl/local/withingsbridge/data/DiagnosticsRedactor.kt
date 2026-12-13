package pl.local.withingsbridge.data

/**
 * Removes stable device identifiers from text before it reaches the diagnostics journal, Logcat or the clipboard.
 *
 * Only the last octet of a Bluetooth address is kept so that a user can still tell two devices apart while
 * reading a log. The KL is never passed to diagnostics; this class is a second line of defence, not the first.
 */
internal object DiagnosticsRedactor {
    private val MAC_PATTERN = Regex("(?<![0-9A-Fa-f])(?:[0-9A-Fa-f]{2}[:-]){5}([0-9A-Fa-f]{2})(?![0-9A-Fa-f])")
    private val CONTROL_PATTERN = Regex("[\\r\\n]+")

    /** Replaces every MAC-shaped token in [text]. */
    fun redact(text: String): String = MAC_PATTERN.replace(text) { match -> "**:**:**:**:**:${match.groupValues[1].uppercase()}" }

    /** Redacts a single address returned by the platform. Non-address values are returned unchanged. */
    fun redactAddress(address: String): String = redact(address)

    /** Redacts, flattens to a single line and bounds the length of a journal entry. */
    fun sanitizeLine(text: String, maxLength: Int): String =
        redact(text).replace(CONTROL_PATTERN, " ").take(maxLength)
}
