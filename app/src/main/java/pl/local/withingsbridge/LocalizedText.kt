package pl.local.withingsbridge

import android.content.Context
import androidx.annotation.StringRes

/**
 * Text for code that runs outside an activity (services, workers, receivers, notifications) in the app language.
 * Activities use the Compose string resources, which already follow the per-app language.
 */
fun Context.ls(@StringRes id: Int, vararg args: Any?): String =
    AppLanguage.localized(applicationContext).getString(id, *args)
