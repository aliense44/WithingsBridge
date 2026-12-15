package pl.local.withingsbridge.health

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import pl.local.withingsbridge.data.LocalProfile

/**
 * One explicitly selected STEPS source. A profile can have at most one primary STEPS source through
 * [HealthActivityPolicy.assignMapping]; the app never adds several step writers together because Health Connect
 * writers can publish the same physical steps more than once.
 */
internal data class ActivityStepSource(
    val sourceKey: String,
    val packageName: String,
    val label: String,
    val profileName: String?,
)

/** A single local calendar day. Null steps mean no confirmed aggregate value, never an assumed zero. */
internal data class ActivityStepDay(
    val date: LocalDate,
    val steps: Long?,
)

/** Descriptive daily series for exactly one source. An error is attached to this source only. */
internal data class ActivityStepSeries(
    val source: ActivityStepSource,
    val days: List<ActivityStepDay> = emptyList(),
    val readFailed: Boolean = false,
)

internal data class ActivityStepMovingPoint(
    val date: LocalDate,
    val average: Double?,
)

internal data class ActivityStepStats(
    val total: Long,
    val averagePerConfirmedDay: Double?,
    val confirmedDays: Int,
    val activeDays: Int,
    val movingAverage7: List<ActivityStepMovingPoint>,
)

/**
 * Pure selection and arithmetic for the steps cards. It consumes only explicit source mappings; it never uses a
 * profile name, device name or weight to infer an owner and it never sums unassigned sources.
 */
internal object ActivityStepsPolicy {
    fun sourceLabel(source: ActivitySource): String {
        if (source.identity.kind == ActivitySourceKind.DEVICE_PROVIDER) {
            source.identity.displayName?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
        }
        source.installedLabel?.trim()?.takeIf(String::isNotEmpty)?.let { return it }
        listOfNotNull(
            source.identity.manufacturer?.trim()?.takeIf(String::isNotEmpty),
            source.identity.model?.trim()?.takeIf(String::isNotEmpty),
        ).joinToString(" ").takeIf(String::isNotEmpty)?.let { return it }
        return source.identity.packageName.trim().ifEmpty { source.key }
    }

    /**
     * Named selection: only STEPS mappings explicitly assigned to that exact active profile. Unassigned selection:
     * every step-capable source that is not explicitly assigned to an active profile, each kept separate.
     */
    fun selectSources(
        sources: List<ActivitySource>,
        mappings: List<ActivitySourceMapping>,
        profiles: List<LocalProfile>,
        profileName: String?,
    ): List<ActivityStepSource> {
        val sourceByKey = sources.associateBy { it.key }
        val stepMappings = mappings.asSequence()
            .filter { it.recordType == ActivityRecordType.STEPS }
            .mapNotNull { mapping ->
                val mappedProfile = HealthActivityPolicy.mappedProfile(mapping.profileName, profiles)
                    ?: return@mapNotNull null
                val source = sourceByKey[mapping.sourceKey] ?: return@mapNotNull null
                val packageName = source.filterablePackage ?: return@mapNotNull null
                if (ActivityRecordType.STEPS !in source.recordTypes) return@mapNotNull null
                ActivityStepSource(
                    sourceKey = source.key,
                    packageName = packageName,
                    label = sourceLabel(source),
                    profileName = mappedProfile,
                )
            }
            .toList()

        if (profileName != null) {
            val wanted = HealthActivityPolicy.mappedProfile(profileName, profiles) ?: return emptyList()
            return stepMappings.filter { it.profileName == wanted }.distinctBy { it.sourceKey }
        }

        val assignedKeys = stepMappings.mapTo(mutableSetOf()) { it.sourceKey }
        return sources.asSequence()
            .filter { source ->
                ActivityRecordType.STEPS in source.recordTypes &&
                    source.filterablePackage != null &&
                    source.key !in assignedKeys
            }
            .map { source ->
                ActivityStepSource(
                    sourceKey = source.key,
                    packageName = source.filterablePackage!!,
                    label = sourceLabel(source),
                    profileName = null,
                )
            }
            .distinctBy { it.sourceKey }
            .toList()
    }

    fun localToday(nowMillis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()

    /** Start is inclusive, end is exclusive, and atStartOfDay resolves DST gaps and overlaps for that local date. */
    fun localDayStartMillis(date: LocalDate, zone: ZoneId): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

    fun localDayEndMillis(date: LocalDate, zone: ZoneId): Long =
        date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    /**
     * Today's query starts at local midnight and ends at the captured refresh instant. The same [nowMillis] also
     * determines the local date, so a read can never extend into the future part of the calendar day.
     */
    fun localDayRangeToNow(nowMillis: Long, zone: ZoneId): Pair<Long, Long> {
        val today = localToday(nowMillis, zone)
        return localDayStartMillis(today, zone) to nowMillis
    }

    /** Inclusive first date and exclusive end date for the selected number of local calendar days including today. */
    fun lastDaysRange(today: LocalDate, days: Int): Pair<LocalDate, LocalDate> {
        val safeDays = days.coerceAtLeast(1)
        return today.minusDays((safeDays - 1).toLong()) to today.plusDays(1)
    }

    fun fillDays(readDays: List<ActivityStepDay>, startDate: LocalDate, endDateExclusive: LocalDate): List<ActivityStepDay> {
        val byDate = readDays.associateBy { it.date }
        val result = mutableListOf<ActivityStepDay>()
        var date = startDate
        while (date.isBefore(endDateExclusive)) {
            result += byDate[date] ?: ActivityStepDay(date, null)
            date = date.plusDays(1)
        }
        return result
    }

    fun stats(days: List<ActivityStepDay>): ActivityStepStats {
        val confirmed = days.mapNotNull { day -> day.steps?.takeIf { it >= 0L } }
        val total = confirmed.sum()
        val confirmedDays = confirmed.size
        val activeDays = confirmed.count { it > 0L }
        val moving = mutableListOf<ActivityStepMovingPoint>()
        days.forEachIndexed { index, day ->
            val windowStart = (index - 6).coerceAtLeast(0)
            val window = days.subList(windowStart, index + 1).mapNotNull { it.steps?.takeIf { value -> value >= 0L } }
            moving += ActivityStepMovingPoint(
                date = day.date,
                average = window.takeIf { it.isNotEmpty() }?.average(),
            )
        }
        return ActivityStepStats(
            total = total,
            averagePerConfirmedDay = if (confirmedDays > 0) total.toDouble() / confirmedDays else null,
            confirmedDays = confirmedDays,
            activeDays = activeDays,
            movingAverage7 = moving,
        )
    }
}
