package pl.local.withingsbridge.ui

import android.content.Context
import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import pl.local.withingsbridge.R

@RunWith(AndroidJUnit4::class)
class MetricIndicatorResourcesTest {
    @Test
    fun compactIndicatorLabelsExistInEnglishAndPolish() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val english = localized(context, "en")
        val polish = localized(context, "pl")

        assertLabel(english, polish, R.string.indicator_reference_range, "Reference range", "Zakres referencyjny")
        assertLabel(english, polish, R.string.indicator_personal_history, "Compared with your history", "Porównanie z Twoją historią")
        assertLabel(english, polish, R.string.indicator_personal_stable, "No variation in your history", "Brak zmian w Twojej historii")
        assertLabel(
            english,
            polish,
            R.string.indicator_personal_note,
            "Comparison with your own measurements, not a medical reference range.",
            "Porównanie z własnymi pomiarami, a nie medyczny zakres referencyjny.",
        )
        assertLabel(
            english,
            polish,
            R.string.indicator_not_enough_history,
            "Not enough personal history for a comparison.",
            "Za mało historii pomiarów do porównania.",
        )
        assertLabel(
            english,
            polish,
            R.string.indicator_no_profile,
            "No local profile selected for a personal-history comparison.",
            "Brak wybranego profilu lokalnego do porównania historii.",
        )
        assertLabel(
            english,
            polish,
            R.string.indicator_no_reliable,
            "No reliable indicator is available for this value.",
            "Brak wiarygodnego wskaźnika dla tej wartości.",
        )
    }

    private fun localized(context: Context, languageTag: String): Context {
        val configuration = Configuration(context.resources.configuration).apply {
            setLocale(Locale.forLanguageTag(languageTag))
        }
        return context.createConfigurationContext(configuration)
    }

    private fun assertLabel(
        english: Context,
        polish: Context,
        resourceId: Int,
        englishText: String,
        polishText: String,
    ) {
        assertEquals(englishText, english.getString(resourceId))
        assertEquals(polishText, polish.getString(resourceId))
    }
}
