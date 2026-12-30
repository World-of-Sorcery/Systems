package me.hektortm.wossystems.job

import me.hektortm.wossystems.util.IdRules.Period
import java.time.DayOfWeek
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/** When the `daily_`, `weekly_`, `monthly_` and `yearly_` periods start: 00:00 server time, weeks on Monday. */
object PeriodRules {

    fun starts(now: ZonedDateTime): Map<Period, ZonedDateTime> {
        val day = now.toLocalDate()
        return mapOf(
            Period.DAILY to day,
            Period.WEEKLY to day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
            Period.MONTHLY to day.withDayOfMonth(1),
            Period.YEARLY to day.withDayOfYear(1),
        ).mapValues { (_, start) -> start.atStartOfDay(now.zone) }
    }
}
