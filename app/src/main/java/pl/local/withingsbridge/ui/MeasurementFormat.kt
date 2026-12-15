package pl.local.withingsbridge.ui

import java.util.Locale

/**
 * Presentation-only number formatting. Values are never rounded before analysis or export: this object is used only
 * when a number is turned into text for the UI.
 */
internal object MeasurementFormat {
    const val DEFAULT_DECIMALS = 2

    fun decimal(
        value: Double,
        digits: Int = DEFAULT_DECIMALS,
        locale: Locale = Locale.getDefault(),
    ): String = String.format(locale, "%.${digits}f", value)

    fun signed(
        value: Double,
        digits: Int = DEFAULT_DECIMALS,
        locale: Locale = Locale.getDefault(),
    ): String = String.format(locale, "%+.${digits}f", value)

    /** Missing and non-finite values are not turned into a misleading zero. */
    fun decimalOrNull(
        value: Double?,
        digits: Int = DEFAULT_DECIMALS,
        locale: Locale = Locale.getDefault(),
    ): String? = value?.takeIf(Double::isFinite)?.let { decimal(it, digits, locale) }

    fun signedOrNull(
        value: Double?,
        digits: Int = DEFAULT_DECIMALS,
        locale: Locale = Locale.getDefault(),
    ): String? = value?.takeIf(Double::isFinite)?.let { signed(it, digits, locale) }
}
