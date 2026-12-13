package pl.local.withingsbridge.security

/** Trims only accidental outer whitespace; the key's interior bytes and case are untouched. */
internal object KlInput {
    fun normalize(input: String): String = input.trim()

    fun isValid(input: String): Boolean {
        val candidate = normalize(input).toCharArray()
        return try {
            LocalSecretStore.isValidKl(candidate)
        } finally {
            candidate.fill('\u0000')
        }
    }
}
