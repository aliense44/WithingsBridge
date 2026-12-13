package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.local.withingsbridge.data.LocalProfile

class ProfileSelectionTest {
    @Test
    fun noProfilesResolvesToUnassigned() =
        assertEquals(ProfileSelection.Unassigned, ProfileSelectionLogic.resolve(null, emptyList()))

    @Test
    fun unassignedKeyIsStable() =
        assertEquals(ProfileSelection.Unassigned, ProfileSelectionLogic.resolve(ProfileSelectionLogic.UNASSIGNED_KEY, emptyList()))

    @Test
    fun keyRoundTrips() {
        val sel = ProfileSelection.Named("Anna")
        assertEquals("Anna", ProfileSelectionLogic.keyOf(sel))
        assertEquals(ProfileSelectionLogic.UNASSIGNED_KEY, ProfileSelectionLogic.keyOf(ProfileSelection.Unassigned))
    }

    @Test
    fun resolvesCaseInsensitivelyAndFallsBackToFirst() {
        val profiles = listOf(LocalProfile(name = "Anna"), LocalProfile(name = "Bartek"))
        assertEquals(ProfileSelection.Named("Bartek"), ProfileSelectionLogic.resolve("bartek", profiles))
        assertEquals(ProfileSelection.Named("Anna"), ProfileSelectionLogic.resolve("deleted", profiles))
        assertEquals(ProfileSelection.Named("Anna"), ProfileSelectionLogic.resolve(null, profiles))
    }
}
