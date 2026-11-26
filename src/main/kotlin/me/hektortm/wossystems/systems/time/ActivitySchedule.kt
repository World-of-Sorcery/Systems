package me.hektortm.wossystems.systems.time

import me.hektortm.wossystems.systems.time.model.Activity
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Optional
import java.util.TreeSet

/**
 * When an activity happens: its repeat rule as occurrences.
 *
 * The rule works on wall clock times ([localStarts]); the portal has the same rule in
 * TypeScript (AdminPortal `schedule.ts`) and both run the cases in
 * `schedule-cases.json`. Turning a wall clock time into a moment is done here only, with
 * the schedule zone: a time in the spring gap moves forward, a time that happens twice uses the
 * first. An occurrence lasts real minutes.
 *
 * - daily: every N days from the start;
 * - weekly: weeks counted from the Monday of the start's week, every N weeks, one occurrence
 *   per picked weekday (none picked: the start's weekday); nothing before the start;
 * - monthly / yearly: the start's day of the month (and month), every N months / years; a
 *   month or year without that day is skipped;
 * - no occurrence starts after the last day (`repeatUntil`).
 */
object ActivitySchedule {

    /** One happening of an activity. */
    @JvmRecord
    data class Occurrence(val activity: Activity, val start: Instant, val end: Instant)

    /**
     * The largest "every N" the API saves. A row with more (it could only come from outside the
     * portal) never happens, rather than walking the dates off the end of the calendar.
     */
    private const val MAX_REPEAT_INTERVAL = 1000

    /** The widest look ahead for a next occurrence: far enough for "every 10 years", bounded so a search ends. */
    private const val MAX_LOOKAHEAD_DAYS = 366L * 40

    /** The wall clock starts of the occurrences that end after `from` and start before `to`, in order. */
    @JvmStatic
    fun localStarts(a: Activity, from: LocalDateTime, to: LocalDateTime): List<LocalDateTime> {
        if (!usable(a)) return listOf()
        return starts(a, from.minusMinutes(a.durationMinutes.toLong()), to)
    }

    /** The occurrences that end after `from` and start before `to`, in order. */
    @JvmStatic
    fun between(a: Activity, zone: ZoneId, from: Instant, to: Instant): List<Occurrence> {
        if (!usable(a)) return listOf()
        // A day of margin on both sides covers any shift a summer time change can cause.
        val lower = LocalDateTime.ofInstant(from, zone).minusMinutes(a.durationMinutes.toLong()).minusDays(1)
        val upper = LocalDateTime.ofInstant(to, zone).plusDays(1)
        val out = ArrayList<Occurrence>()
        for (local in starts(a, lower, upper)) {
            val o = occurrence(a, zone, local)
            if (o.end.isAfter(from) && o.start.isBefore(to)) out.add(o)
        }
        out.sortBy { it.start }
        return out
    }

    /** The first occurrence that starts strictly after `after`; empty when none ever does. */
    @JvmStatic
    fun nextAfter(a: Activity, zone: ZoneId, after: Instant): Optional<Occurrence> {
        if (!usable(a)) return Optional.empty()
        val lower = LocalDateTime.ofInstant(after, zone).minusDays(1)
        // Widen the window until one is found; a series that has ended is given up on at once.
        var days = 32L
        while (true) {
            for (local in starts(a, lower, lower.plusDays(days))) {
                val o = occurrence(a, zone, local)
                if (o.start.isAfter(after)) return Optional.of(o)
            }
            if (days >= MAX_LOOKAHEAD_DAYS || over(a, lower.plusDays(days))) return Optional.empty()
            days = minOf(days * 4, MAX_LOOKAHEAD_DAYS)
        }
    }

    private fun usable(a: Activity): Boolean =
        a.startsAt != null && a.durationMinutes > 0 &&
            a.repeatInterval >= 1 && a.repeatInterval <= MAX_REPEAT_INTERVAL

    /** Nothing of the series can start at or after `time`. */
    private fun over(a: Activity, time: LocalDateTime): Boolean {
        if (a.repeat == Activity.Repeat.NONE) return !a.startsAt!!.isAfter(time)
        val until = a.repeatUntil
        return until != null && until.isBefore(time.toLocalDate())
    }

    private fun occurrence(a: Activity, zone: ZoneId, local: LocalDateTime): Occurrence {
        val start = local.atZone(zone).toInstant()
        return Occurrence(a, start, start.plus(Duration.ofMinutes(a.durationMinutes.toLong())))
    }

    /** Every start of the series strictly between `lower` and `upper`, in order. */
    private fun starts(a: Activity, lower: LocalDateTime, upper: LocalDateTime): List<LocalDateTime> =
        when (a.repeat) {
            Activity.Repeat.NONE -> kept(a, listOf(a.startsAt!!), lower, upper)
            Activity.Repeat.DAILY -> kept(a, daily(a, lower, upper), lower, upper)
            Activity.Repeat.WEEKLY -> kept(a, weekly(a, lower, upper), lower, upper)
            Activity.Repeat.MONTHLY -> kept(a, monthly(a, a.repeatInterval.toLong(), lower, upper), lower, upper)
            Activity.Repeat.YEARLY -> kept(a, monthly(a, 12L * a.repeatInterval, lower, upper), lower, upper)
        }

    /** The candidates that belong to the series and lie in the window. */
    private fun kept(a: Activity, candidates: List<LocalDateTime>, lower: LocalDateTime, upper: LocalDateTime): List<LocalDateTime> {
        val until = a.repeatUntil
        val out = ArrayList<LocalDateTime>()
        for (t in candidates) {
            if (t.isBefore(a.startsAt!!) || !t.isAfter(lower) || !t.isBefore(upper)) continue
            if (until != null && t.toLocalDate().isAfter(until)) continue
            out.add(t)
        }
        return out
    }

    /** How many whole periods lie before the window, less one for safety: where the walk begins. */
    private fun firstPeriod(unitsToWindow: Long, step: Long): Long = maxOf(0L, unitsToWindow / step - 1)

    /** The end of the walk: the window's end, or the day after the last day if that comes first. */
    private fun walkEnd(a: Activity, upper: LocalDateTime): LocalDateTime {
        val until = a.repeatUntil ?: return upper
        val afterLastDay = until.plusDays(1).atStartOfDay()
        return if (afterLastDay.isBefore(upper)) afterLastDay else upper
    }

    private fun daily(a: Activity, lower: LocalDateTime, upper: LocalDateTime): List<LocalDateTime> {
        val start = a.startsAt!!
        val step = a.repeatInterval.toLong()
        val end = walkEnd(a, upper)
        val out = ArrayList<LocalDateTime>()
        var k = firstPeriod(ChronoUnit.DAYS.between(start.toLocalDate(), lower.toLocalDate()), step)
        while (true) {
            val t = start.plusDays(k * step)
            if (!t.isBefore(end)) return out
            out.add(t)
            k++
        }
    }

    private fun weekly(a: Activity, lower: LocalDateTime, upper: LocalDateTime): List<LocalDateTime> {
        val start = a.startsAt!!
        val time = start.toLocalTime()
        val monday = start.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val days: Set<DayOfWeek> = if (a.repeatWeekdays.isEmpty()) setOf(start.dayOfWeek) else TreeSet(a.repeatWeekdays)
        val step = a.repeatInterval.toLong()
        val end = walkEnd(a, upper)
        val out = ArrayList<LocalDateTime>()
        var k = firstPeriod(ChronoUnit.WEEKS.between(monday, lower.toLocalDate()), step)
        while (true) {
            val week = monday.plusWeeks(k * step)
            if (!week.atStartOfDay().isBefore(end)) break
            for (day in days) out.add(week.plusDays(day.value - 1L).atTime(time))
            k++
        }
        out.sort()
        return out
    }

    /** Every `step` months on the start's day of the month; yearly is 12 × N months. */
    private fun monthly(a: Activity, step: Long, lower: LocalDateTime, upper: LocalDateTime): List<LocalDateTime> {
        val start = a.startsAt!!
        val first = YearMonth.from(start)
        val day = start.dayOfMonth
        val end = walkEnd(a, upper)
        val from = if (lower.isAfter(start)) lower else start
        val out = ArrayList<LocalDateTime>()
        var k = firstPeriod(ChronoUnit.MONTHS.between(first, YearMonth.from(from)), step)
        while (true) {
            val month = first.plusMonths(k * step)
            if (!month.atDay(1).atStartOfDay().isBefore(end)) return out
            // A month without that day (31 April, 29 February) is skipped.
            if (month.isValidDay(day)) out.add(month.atDay(day).atTime(start.toLocalTime()))
            k++
        }
    }
}
