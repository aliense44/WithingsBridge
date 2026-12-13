package pl.local.withingsbridge.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileNamesTest {
    private val stored = listOf("Anna", "Jan")

    @Test fun resolvesToStoredCasing() = assertEquals("Anna", ProfileNames.canonical("  anna ", stored))
    @Test fun keepsUnknownNamesTrimmed() = assertEquals("Ola", ProfileNames.canonical(" Ola", stored))
    @Test fun blankIsNull() = assertNull(ProfileNames.canonical("   ", stored))
    @Test fun nullIsNull() = assertNull(ProfileNames.canonical(null, stored))
    @Test fun exactMatchWins() = assertEquals("anna", ProfileNames.canonical("anna", listOf("Anna", "anna")))
}
