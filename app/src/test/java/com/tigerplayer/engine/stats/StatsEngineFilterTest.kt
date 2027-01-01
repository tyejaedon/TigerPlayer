package com.tigerplayer.engine

import com.tigerplayer.data.repository.HistoryRepository
import io.mockk.mockk
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsEngineFilterTest {

    private val engine = StatsEngine(mockk<HistoryRepository>(relaxed = true)) { 0L }

    @Test
    fun all_filters_map_to_expected_calendar_boundaries() {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)

        val todayStart = invokeStartTime("Today")
        val thisWeekStart = invokeStartTime("This Week")
        val last7DaysStart = invokeStartTime("Last 7 Days")
        val thisMonthStart = invokeStartTime("This Month")
        val last30DaysStart = invokeStartTime("Last 30 Days")
        val last90DaysStart = invokeStartTime("Last 90 Days")
        val thisYearStart = invokeStartTime("This Year")
        val lifetimeStart = invokeStartTime("Lifetime")

        assertEquals(today, toLocalDate(todayStart, zone))
        assertEquals(expectedWeekStart(today, TimeZone.getDefault()), toLocalDate(thisWeekStart, zone))
        assertEquals(today.minusDays(6), toLocalDate(last7DaysStart, zone))
        assertEquals(today.withDayOfMonth(1), toLocalDate(thisMonthStart, zone))
        assertEquals(today.minusDays(29), toLocalDate(last30DaysStart, zone))
        assertEquals(today.minusDays(89), toLocalDate(last90DaysStart, zone))
        assertEquals(today.withDayOfYear(1), toLocalDate(thisYearStart, zone))
        assertEquals(0L, lifetimeStart)
    }

    @Test
    fun filters_resolve_cleanly_across_timezones_and_dst_transitions() {
        val testCases = listOf(
            // UTC baseline
            Triple("UTC", ZonedDateTime.of(2026, 6, 15, 14, 30, 0, 0, ZoneId.of("UTC")), "UTC"),
            // US spring-forward DST day (2026-03-08)
            Triple("America/New_York", ZonedDateTime.of(2026, 3, 8, 12, 0, 0, 0, ZoneId.of("America/New_York")), "NY spring DST"),
            // US fall-back DST day (2026-11-01)
            Triple("America/New_York", ZonedDateTime.of(2026, 11, 1, 23, 55, 0, 0, ZoneId.of("America/New_York")), "NY fall DST"),
            // Europe spring-forward DST day (2026-03-29)
            Triple("Europe/Berlin", ZonedDateTime.of(2026, 3, 29, 10, 0, 0, 0, ZoneId.of("Europe/Berlin")), "Berlin spring DST"),
            // Non-DST ahead of UTC
            Triple("Asia/Tokyo", ZonedDateTime.of(2026, 1, 1, 0, 5, 0, 0, ZoneId.of("Asia/Tokyo")), "Tokyo New Year"),
            // Southern hemisphere fall-back DST day (2026-04-05)
            Triple("Pacific/Auckland", ZonedDateTime.of(2026, 4, 5, 18, 0, 0, 0, ZoneId.of("Pacific/Auckland")), "Auckland fall DST")
        )

        for ((zoneIdStr, zonedNow, label) in testCases) {
            val zone = ZoneId.of(zoneIdStr)
            val tz = TimeZone.getTimeZone(zoneIdStr)
            val nowMs = zonedNow.toInstant().toEpochMilli()
            val today = zonedNow.toLocalDate()

            assertEquals("$label Today", today, toLocalDate(engine.calculateStartTimeForFilter("Today", nowMs, tz), zone))
            assertEquals("$label This Week", expectedWeekStart(today, tz), toLocalDate(engine.calculateStartTimeForFilter("This Week", nowMs, tz), zone))
            assertEquals("$label Last 7 Days", today.minusDays(6), toLocalDate(engine.calculateStartTimeForFilter("Last 7 Days", nowMs, tz), zone))
            assertEquals("$label This Month", today.withDayOfMonth(1), toLocalDate(engine.calculateStartTimeForFilter("This Month", nowMs, tz), zone))
            assertEquals("$label Last 30 Days", today.minusDays(29), toLocalDate(engine.calculateStartTimeForFilter("Last 30 Days", nowMs, tz), zone))
            assertEquals("$label Last 90 Days", today.minusDays(89), toLocalDate(engine.calculateStartTimeForFilter("Last 90 Days", nowMs, tz), zone))
            assertEquals("$label This Year", today.withDayOfYear(1), toLocalDate(engine.calculateStartTimeForFilter("This Year", nowMs, tz), zone))
            assertEquals("$label Lifetime", 0L, engine.calculateStartTimeForFilter("Lifetime", nowMs, tz))

            for (filter in listOf("Today", "This Week", "Last 7 Days", "This Month", "Last 30 Days", "Last 90 Days", "This Year")) {
                val startMs = engine.calculateStartTimeForFilter(filter, nowMs, tz)
                assertEquals("$label $filter must start at local midnight", LocalTime.MIDNIGHT, toLocalTime(startMs, zone))
            }
        }
    }

    @Test
    fun non_lifetime_filters_resolve_to_midnight_and_never_fallback_to_zero() {
        val zone = ZoneId.systemDefault()
        val filters = listOf(
            "Today",
            "This Week",
            "Last 7 Days",
            "This Month",
            "Last 30 Days",
            "Last 90 Days",
            "This Year"
        )

        filters.forEach { filter ->
            val startTime = invokeStartTime(filter)
            assertTrue("$filter should not map to lifetime (0L)", startTime > 0L)
            assertEquals("$filter should start at local midnight", LocalTime.MIDNIGHT, toLocalTime(startTime, zone))
        }
    }

    private fun invokeStartTime(filter: String): Long {
        val method = StatsEngine::class.java.getDeclaredMethod(
            "calculateStartTimeForFilter",
            String::class.java
        )
        method.isAccessible = true
        return method.invoke(engine, filter) as Long
    }

    private fun expectedWeekStart(today: LocalDate, timeZone: TimeZone): LocalDate {
        val firstDayOfWeek = when (Calendar.getInstance(timeZone).firstDayOfWeek) {
            Calendar.MONDAY -> DayOfWeek.MONDAY
            Calendar.TUESDAY -> DayOfWeek.TUESDAY
            Calendar.WEDNESDAY -> DayOfWeek.WEDNESDAY
            Calendar.THURSDAY -> DayOfWeek.THURSDAY
            Calendar.FRIDAY -> DayOfWeek.FRIDAY
            Calendar.SATURDAY -> DayOfWeek.SATURDAY
            else -> DayOfWeek.SUNDAY
        }
        return today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
    }

    private fun toLocalDate(millis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    private fun toLocalTime(millis: Long, zone: ZoneId): LocalTime =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalTime()
}
