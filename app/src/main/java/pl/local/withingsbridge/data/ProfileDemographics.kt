package pl.local.withingsbridge.data

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException

/** The only sex values the profile accepts. It is deliberately not inferred from a name or measurement. */
internal enum class BiologicalSex(val storageValue: String) {
    FEMALE("female"),
    MALE("male");

    companion object {
        fun fromStorage(value: String?): BiologicalSex? = entries.firstOrNull {
            it.storageValue.equals(value?.trim(), ignoreCase = true)
        }
    }
}

/** Locally stored, optional demographic values used only for local reference calculations. */
internal data class ProfileDemographics(
    val dateOfBirth: LocalDate?,
    val biologicalSex: BiologicalSex?,
) {
    val isComplete: Boolean get() = dateOfBirth != null && biologicalSex != null

    companion object {
        fun from(profile: LocalProfile): ProfileDemographics = ProfileDemographics(
            dateOfBirth = ProfileAge.parseDateOfBirth(profile.dateOfBirth),
            biologicalSex = BiologicalSex.fromStorage(profile.biologicalSex),
        )
    }
}

/**
 * Date-of-birth and age rules shared by the profile editor, the historical reference calculations and their tests.
 * Ages are completed local-calendar years at the measurement's own local date, never today's age.
 */
internal object ProfileAge {
    fun parseDateOfBirth(text: String?, today: LocalDate = LocalDate.now()): LocalDate? {
        val normalized = text?.trim().orEmpty()
        if (normalized.isEmpty()) return null
        val parsed = try {
            LocalDate.parse(normalized)
        } catch (_: DateTimeParseException) {
            return null
        }
        return parsed.takeUnless { it.isAfter(today) }
    }

    fun completedYearsAt(
        dateOfBirth: LocalDate?,
        atMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Int? {
        if (dateOfBirth == null) return null
        val localDate = Instant.ofEpochMilli(atMillis).atZone(zoneId).toLocalDate()
        if (localDate.isBefore(dateOfBirth)) return null
        val birthday = try {
            LocalDate.of(localDate.year, dateOfBirth.month, dateOfBirth.dayOfMonth)
        } catch (_: DateTimeException) {
            // People born on 29 February have a completed year on 28 February in a non-leap year.
            LocalDate.of(localDate.year, 2, 28)
        }
        return localDate.year - dateOfBirth.year - if (localDate.isBefore(birthday)) 1 else 0
    }
}
