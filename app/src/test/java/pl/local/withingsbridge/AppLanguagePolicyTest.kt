package pl.local.withingsbridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguagePolicyTest {
    private class FakeStorage(override var savedTag: String? = null, override var chosen: Boolean = false) : LanguageStorage

    @Test fun normalizesRegionAndCase() {
        assertEquals("pl", AppLanguagePolicy.normalize("pl-PL"))
        assertEquals("en", AppLanguagePolicy.normalize("EN_us"))
        assertNull(AppLanguagePolicy.normalize("de"))
        assertNull(AppLanguagePolicy.normalize(null))
    }

    @Test fun appliedLocaleWinsThenSavedThenSystemThenEnglish() {
        assertEquals("pl", AppLanguagePolicy.resolve("pl", "en", "en"))
        assertEquals("en", AppLanguagePolicy.resolve(null, "en", "pl"))
        assertEquals("pl", AppLanguagePolicy.resolve(null, null, "pl"))
        assertEquals("en", AppLanguagePolicy.resolve(null, null, "de"))
        assertEquals("en", AppLanguagePolicy.resolve("fr", "xx", null))
    }

    @Test fun languageScreenOnlyForNewUnchosenInstalls() {
        assertTrue(AppLanguagePolicy.needsLanguageScreen(FakeStorage(), setupComplete = false))
        assertFalse(AppLanguagePolicy.needsLanguageScreen(FakeStorage(savedTag = "pl", chosen = true), setupComplete = false))
        assertFalse("existing users are not interrupted", AppLanguagePolicy.needsLanguageScreen(FakeStorage(), setupComplete = true))
    }

    @Test fun savedChoiceSurvivesNewStorageInstance() {
        val backing = FakeStorage()
        backing.savedTag = "pl"; backing.chosen = true
        val restored: LanguageStorage = backing
        assertEquals("pl", AppLanguagePolicy.resolve(null, restored.savedTag, "en"))
    }
}
