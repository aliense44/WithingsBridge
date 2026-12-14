package pl.local.withingsbridge.health

/**
 * Persisted export status values. The strings are stored in Room (and referenced by DAO queries), so they are
 * intentionally unchanged from earlier versions; this object only gives them names in Kotlin code.
 */
internal object ExportStatus {
    const val EXPORTED = "WYEKSPORTOWANO"
    const val PENDING = "OCZEKUJE"
    const val ERROR = "BŁĄD"
    const val SKIPPED_BY_POLICY = "POMINIĘTO_AUTOMATYCZNIE"
    const val UNSUPPORTED = "NIEOBSŁUGIWANY"
    const val NO_CONSENT = "BRAK_ZGODY"
    const val UNASSIGNED = "NIEPRZYPISANY"

    /** Generation of the Health Connect record mapping; raise when newly supported record types need backfilling. */
    const val EXPORT_MAPPING_VERSION = 2
}
