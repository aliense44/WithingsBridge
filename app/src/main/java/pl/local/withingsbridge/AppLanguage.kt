package pl.local.withingsbridge

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/** Storage for the language choice; a plain interface so the logic can be unit-tested without Android. */
interface LanguageStorage {
    var savedTag: String?
    var chosen: Boolean
}

/** Pure language rules. Supported languages: Polish and English; English is the resource default. */
object AppLanguagePolicy {
    const val POLISH = "pl"
    const val ENGLISH = "en"
    val supported: List<String> = listOf(POLISH, ENGLISH)

    fun normalize(tag: String?): String? {
        val language = tag?.substringBefore('-')?.substringBefore('_')?.lowercase(Locale.ROOT)
        return language?.takeIf { it in supported }
    }

    /**
     * Effective app language. Order: the language applied through Android's per-app language API (or system per-app
     * settings), then the app's own saved choice, then the phone language when supported, then English.
     */
    fun resolve(appLocaleTag: String?, savedTag: String?, systemLanguage: String?): String =
        normalize(appLocaleTag) ?: normalize(savedTag) ?: normalize(systemLanguage) ?: ENGLISH

    /** The first-run language screen is shown to new installs until a language was confirmed. */
    fun needsLanguageScreen(storage: LanguageStorage, setupComplete: Boolean): Boolean = !storage.chosen && !setupComplete
}

/**
 * Per-app language through AndroidX AppCompat: on Android 13+ this delegates to LocaleManager (and shows up in the
 * system per-app language settings), on Android 10-12 AppCompat applies and persists it itself
 * (AppLocalesMetadataHolderService with autoStoreLocales).
 */
object AppLanguage {
    private const val PREFS = "bridge_language"
    private const val KEY_TAG = "language_tag"
    private const val KEY_CHOSEN = "language_chosen"

    fun storage(context: Context): LanguageStorage {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return object : LanguageStorage {
            override var savedTag: String?
                get() = prefs.getString(KEY_TAG, null)
                set(value) { prefs.edit().putString(KEY_TAG, value).apply() }
            override var chosen: Boolean
                get() = prefs.getBoolean(KEY_CHOSEN, false)
                set(value) { prefs.edit().putBoolean(KEY_CHOSEN, value).apply() }
        }
    }

    fun current(context: Context): String {
        val applied = AppCompatDelegate.getApplicationLocales()
        val appTag = if (applied.isEmpty) null else applied[0]?.language
        return AppLanguagePolicy.resolve(appTag, storage(context).savedTag, Locale.getDefault().language)
    }

    /** Applies and remembers [tag]. The activity is recreated by AppCompat so every screen re-reads its resources. */
    fun set(context: Context, tag: String) {
        val normalized = AppLanguagePolicy.normalize(tag) ?: return
        val store = storage(context)
        store.savedTag = normalized
        store.chosen = true
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(normalized))
    }

    /** Re-applies the saved choice when AppCompat has none yet (Android 12 and older, early process start). */
    fun restoreIfNeeded(context: Context) {
        if (!AppCompatDelegate.getApplicationLocales().isEmpty) return
        val saved = AppLanguagePolicy.normalize(storage(context).savedTag) ?: return
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(saved))
    }

    /**
     * Context for code outside an activity (services, workers, notifications). On Android 13+ the system already
     * localizes the application context; on older versions the saved language is applied explicitly.
     */
    fun localized(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val saved = AppLanguagePolicy.normalize(storage(base).savedTag) ?: return base
        val locale = Locale.forLanguageTag(saved)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}
