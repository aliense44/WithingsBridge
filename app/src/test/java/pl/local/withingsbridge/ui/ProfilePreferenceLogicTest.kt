package pl.local.withingsbridge.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.data.LocalProfile

class ProfilePreferenceLogicTest {
    private val mati = LocalProfile(name = "Mati", createdAtMillis = 1)
    private val ania = LocalProfile(name = "Ania", createdAtMillis = 2)
    private val other = LocalProfile(name = "Gość", createdAtMillis = 3)

    @Test
    fun fixedDefaultWinsOverLastUsedAndPin() {
        assertEquals(
            "Mati",
            ProfilePreferenceLogic.initialKey("Mati", "Ania", "Gość", listOf(ania, other, mati)),
        )
    }

    @Test
    fun lastUsedIsUsedWhenTheUserChoseThatMode() {
        assertEquals(
            "Ania",
            ProfilePreferenceLogic.initialKey(ProfilePreferenceLogic.LAST_USED, "Ania", "Gość", listOf(mati, other, ania)),
        )
    }

    @Test
    fun pinIsTheFallbackBeforeDatabaseOrder() {
        assertEquals(
            "Gość",
            ProfilePreferenceLogic.initialKey(ProfilePreferenceLogic.LAST_USED, null, "Gość", listOf(mati, other, ania)),
        )
        assertEquals("Mati", ProfilePreferenceLogic.initialKey(null, null, null, listOf(mati, other, ania)))
    }

    @Test
    fun removedDefaultFallsBackWithoutRewritingHistory() {
        assertEquals(
            "Ania",
            ProfilePreferenceLogic.initialKey("Usunięty", "Ania", null, listOf(mati, ania)),
        )
    }

    @Test
    fun archivedDefaultIsIgnored() {
        val archivedMati = mati.copy(archived = true)
        assertEquals(
            "Ania",
            ProfilePreferenceLogic.initialKey("Mati", null, null, listOf(archivedMati, ania)),
        )
    }

    @Test
    fun pinOnlyChangesChooserOrderAndDoesNotBecomeTheDefault() {
        val ordered = ProfilePreferenceLogic.order(listOf(mati, ania, other), "Ania")
        assertEquals(listOf("Ania", "Mati", "Gość"), ordered.map(LocalProfile::name))
        assertEquals("Mati", ProfilePreferenceLogic.initialKey("Mati", "Ania", "Ania", listOf(mati, ania, other)))
    }

    @Test
    fun archivedOrRemovedPinKeepsTheExistingOrder() {
        val archivedAnia = ania.copy(archived = true)
        assertEquals(listOf("Mati", "Gość"), ProfilePreferenceLogic.order(listOf(mati, archivedAnia, other), "Ania").map(LocalProfile::name))
        assertEquals(listOf("Mati", "Ania"), ProfilePreferenceLogic.order(listOf(mati, ania), "Usunięty").map(LocalProfile::name))
    }

    @Test
    fun noActiveProfilesMeansNoForcedProfile() {
        assertTrue(ProfilePreferenceLogic.initialKey("Mati", "Ania", "Gość", emptyList()) == null)
        assertTrue(ProfilePreferenceLogic.order(listOf(mati.copy(archived = true)), "Mati").isEmpty())
    }
}
