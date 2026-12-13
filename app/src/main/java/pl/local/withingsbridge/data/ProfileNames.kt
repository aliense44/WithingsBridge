package pl.local.withingsbridge.data

/**
 * Profile names are matched case-insensitively when the user types them, but measurements reference a profile by
 * its exact stored name (SQL joins are case-sensitive). Every write path must therefore resolve to the stored casing.
 */
internal object ProfileNames {
    fun normalize(input: String?): String? = input?.trim()?.takeIf(String::isNotEmpty)

    /** Returns the stored spelling when [input] matches an existing name ignoring case; otherwise the trimmed input. */
    fun canonical(input: String?, existing: Collection<String>): String? {
        val normalized = normalize(input) ?: return null
        return existing.firstOrNull { it == normalized } ?: existing.firstOrNull { it.equals(normalized, ignoreCase = true) } ?: normalized
    }
}
