package pl.local.withingsbridge.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import pl.local.withingsbridge.R
import pl.local.withingsbridge.data.ProfileAge
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Pure display/picker conversions. Storage stays ISO yyyy-MM-dd; the user-visible form is always dd.MM.yyyy. */
internal object ProfileDateFieldLogic {
    fun format(date: LocalDate): String = String.format(Locale.ROOT, "%02d.%02d.%04d", date.dayOfMonth, date.monthValue, date.year)

    /** DatePickerDialog reports a zero-based month; converting those fields directly avoids any UTC shift. */
    fun fromPicker(year: Int, monthZeroBased: Int, dayOfMonth: Int): LocalDate =
        LocalDate.of(year, monthZeroBased + 1, dayOfMonth)

    fun displayValue(storedIso: String): String {
        val trimmed = storedIso.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching { LocalDate.parse(trimmed) }.getOrNull()?.let { format(it) }.orEmpty()
    }

    fun isSelectable(storedIso: String, today: LocalDate = LocalDate.now()): Boolean =
        storedIso.isBlank() || ProfileAge.parseDateOfBirth(storedIso, today) != null
}

/**
 * Read-only profile date field backed by the platform date picker. The picker's year/month/day fields are stored
 * as a local ISO date directly, so selecting 2 May never becomes 1 or 3 May through a timezone conversion.
 */
@Composable
internal fun ProfileDateOfBirthField(value: String, onValueChange: (String) -> Unit, onClear: () -> Unit) {
    val context = LocalContext.current
    val today = LocalDate.now()
    val parsed = remember(value) {
        value.trim().takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }
    val display = ProfileDateFieldLogic.displayValue(value)
    val valid = ProfileDateFieldLogic.isSelectable(value, today)
    val initial = parsed?.takeIf { !it.isAfter(today) } ?: today.minusYears(30)
    val openPicker: () -> Unit = {
        val dialog = DatePickerDialog(
            context,
            { _, year, month, day -> onValueChange(ProfileDateFieldLogic.fromPicker(year, month, day).toString()) },
            initial.year,
            initial.monthValue - 1,
            initial.dayOfMonth,
        )
        dialog.datePicker.maxDate = today.atTime(23, 59, 59, 999_000_000)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        dialog.show()
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OutlinedButton(
            onClick = openPicker,
            modifier = Modifier.fillMaxWidth().heightIn(min = 62.dp),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, BridgePalette.outline.copy(alpha = 0.7f)),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.prof_dob_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    display.ifBlank { stringResource(R.string.prof_dob_placeholder) },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (display.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else BridgePalette.text,
                )
            }
            BridgeIcon(BridgeIconKind.CALENDAR, Modifier.size(22.dp), tint = BridgePalette.cyan)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (valid) R.string.prof_dob_hint else R.string.prof_dob_invalid),
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = if (valid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            if (value.isNotBlank()) {
                TextButton(onClick = onClear, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(stringResource(R.string.prof_dob_clear))
                }
            }
        }
    }
}
