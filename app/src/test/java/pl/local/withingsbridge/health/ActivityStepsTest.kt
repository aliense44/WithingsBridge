package pl.local.withingsbridge.health

import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.local.withingsbridge.data.LocalProfile

class ActivityStepsTest {
    private val mati = LocalProfile(name = "Mati")
    private val anna = LocalProfile(name = "Anna")
    private val profiles = listOf(mati, anna)

    private fun source(packageName: String, label: String = packageName): ActivitySource = ActivitySource(
        identity = ActivitySourceIdentity(ActivitySourceKind.APP_ORIGIN, packageName),
        recordTypes = setOf(ActivityRecordType.STEPS),
        installedLabel = label,
    )

    @Test
    fun namedProfileUsesOnlyItsExplicitStepsMapping() {
        val googleFit = source("com.google.android.apps.fitness", "Google Fit")
        val samsung = source("com.sec.android.app.shealth", "Samsung Health")
        val mappings = listOf(
            ActivitySourceMapping(googleFit.key, ActivityRecordType.STEPS, mati.name),
            ActivitySourceMapping(samsung.key, ActivityRecordType.STEPS, anna.name),
        )

        val matiSources = ActivityStepsPolicy.selectSources(listOf(googleFit, samsung), mappings, profiles, mati.name)
        val annaSources = ActivityStepsPolicy.selectSources(listOf(googleFit, samsung), mappings, profiles, anna.name)

        assertEquals(listOf(googleFit.key), matiSources.map { it.sourceKey })
        assertEquals(listOf(samsung.key), annaSources.map { it.sourceKey })
        assertTrue(matiSources.none { it.sourceKey == samsung.key })
        assertTrue(annaSources.none { it.sourceKey == googleFit.key })
    }

    @Test
    fun unassignedViewKeepsMultipleUnassignedWritersSeparateAndNeverAddsThem() {
        val googleFit = source("com.google.android.apps.fitness", "Google Fit")
        val samsung = source("com.sec.android.app.shealth", "Samsung Health")
        val phone = source("com.samsung.android.step", "Galaxy S23 Ultra")
        val mappings = listOf(ActivitySourceMapping(googleFit.key, ActivityRecordType.STEPS, anna.name))

        val unassigned = ActivityStepsPolicy.selectSources(
            listOf(googleFit, samsung, phone),
            mappings,
            profiles,
            profileName = null,
        )

        assertEquals(setOf(samsung.key, phone.key), unassigned.map { it.sourceKey }.toSet())
        assertEquals(2, unassigned.size)
        assertTrue(unassigned.all { it.profileName == null })
        assertTrue(unassigned.none { it.sourceKey == googleFit.key })
    }

    @Test
    fun exerciseOnlyMappingDoesNotBecomeAStepsSource() {
        val source = source("com.example.writer")
        val mappings = listOf(ActivitySourceMapping(source.key, ActivityRecordType.EXERCISE_SESSION, mati.name))
        assertTrue(
            ActivityStepsPolicy.selectSources(listOf(source), mappings, profiles, mati.name).isEmpty(),
        )
    }

    @Test
    fun localDayRangeUsesMidnightAndHandlesDaylightSavingTransitions() {
        val zone = ZoneId.of("Europe/Warsaw")
        val spring = LocalDate.of(2026, 3, 29)
        val autumn = LocalDate.of(2026, 10, 25)

        val springStart = ActivityStepsPolicy.localDayStartMillis(spring, zone)
        val springEnd = ActivityStepsPolicy.localDayEndMillis(spring, zone)
        val autumnStart = ActivityStepsPolicy.localDayStartMillis(autumn, zone)
        val autumnEnd = ActivityStepsPolicy.localDayEndMillis(autumn, zone)

        assertEquals(Duration.ofHours(23).toMillis(), springEnd - springStart)
        assertEquals(Duration.ofHours(25).toMillis(), autumnEnd - autumnStart)
        assertEquals(spring, ActivityStepsPolicy.localToday(springStart, zone))
        assertEquals(spring, ActivityStepsPolicy.localToday(springEnd - 1L, zone))
        assertEquals(spring.plusDays(1), ActivityStepsPolicy.localToday(springEnd, zone))
    }

    @Test
    fun todayReadRangeEndsAtCapturedRefreshInstantNotNextMidnight() {
        val zone = ZoneId.of("Europe/Warsaw")
        val day = LocalDate.of(2026, 3, 29)
        val nowMillis = day.atTime(12, 34).atZone(zone).toInstant().toEpochMilli()

        val (startMillis, endMillis) = ActivityStepsPolicy.localDayRangeToNow(nowMillis, zone)

        assertEquals(ActivityStepsPolicy.localDayStartMillis(day, zone), startMillis)
        assertEquals(nowMillis, endMillis)
        assertTrue(endMillis < ActivityStepsPolicy.localDayEndMillis(day, zone))
        assertTrue(endMillis - startMillis < Duration.ofHours(23).toMillis())
        assertEquals(day, ActivityStepsPolicy.localToday(endMillis, zone))
    }

    @Test
    fun selectedRangeIncludesTodayAndExactNumberOfLocalDays() {
        val today = LocalDate.of(2026, 12, 15)
        assertEquals(LocalDate.of(2026, 12, 9) to LocalDate.of(2026, 12, 16), ActivityStepsPolicy.lastDaysRange(today, 7))
        assertEquals(LocalDate.of(2026, 9, 17) to LocalDate.of(2026, 12, 16), ActivityStepsPolicy.lastDaysRange(today, 90))
    }

    @Test
    fun partialTodayRemainsTheLastFilledDayWithNullWhenUnread() {
        val today = LocalDate.of(2026, 12, 15)
        val (startDate, endDateExclusive) = ActivityStepsPolicy.lastDaysRange(today, 7)
        val filled = ActivityStepsPolicy.fillDays(emptyList(), startDate, endDateExclusive)

        assertEquals(today, filled.last().date)
        assertNull(filled.last().steps)
    }

    @Test
    fun fillDaysPreservesConfirmedZeroAndLeavesMissingDaysNull() {
        val start = LocalDate.of(2026, 12, 13)
        val end = LocalDate.of(2026, 12, 16)
        val filled = ActivityStepsPolicy.fillDays(
            readDays = listOf(ActivityStepDay(start, 0L), ActivityStepDay(start.plusDays(1), 1200L)),
            startDate = start,
            endDateExclusive = end,
        )

        assertEquals(listOf(0L, 1200L, null), filled.map { it.steps })
        assertEquals(start, filled.first().date)
        assertEquals(end.minusDays(1), filled.last().date)
    }

    @Test
    fun statsDistinguishMissingDaysFromConfirmedZeroAndLimitMovingAverageToSevenDays() {
        val start = LocalDate.of(2026, 12, 1)
        val days = (0 until 10).map { index ->
            ActivityStepDay(
                date = start.plusDays(index.toLong()),
                steps = when (index) {
                    0 -> 1000L
                    1 -> 0L
                    2 -> null
                    9 -> 900L
                    else -> 200L
                },
            )
        }

        val stats = ActivityStepsPolicy.stats(days)

        assertEquals(3100L, stats.total)
        assertEquals(9, stats.confirmedDays)
        assertEquals(8, stats.activeDays)
        assertEquals(3100.0 / 9.0, stats.averagePerConfirmedDay!!, 1e-9)
        assertEquals(500.0, stats.movingAverage7[1].average!!, 1e-9)
        assertEquals(500.0, stats.movingAverage7[2].average!!, 1e-9)
        // Index 0 is outside the seven-day window ending at index 9.
        assertEquals((200.0 * 6 + 900.0) / 7.0, stats.movingAverage7[9].average!!, 1e-9)
    }

    @Test
    fun allMissingDaysProduceNoTotalOrAverageInsteadOfZero() {
        val days = listOf(
            ActivityStepDay(LocalDate.of(2026, 12, 14), null),
            ActivityStepDay(LocalDate.of(2026, 12, 15), null),
        )
        val stats = ActivityStepsPolicy.stats(days)
        assertEquals(0L, stats.total)
        assertEquals(0, stats.confirmedDays)
        assertEquals(0, stats.activeDays)
        assertNull(stats.averagePerConfirmedDay)
        assertTrue(stats.movingAverage7.all { it.average == null })
    }
}
