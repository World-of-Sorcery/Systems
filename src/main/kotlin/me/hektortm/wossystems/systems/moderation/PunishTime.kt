package me.hektortm.wossystems.systems.moderation

import java.time.Duration
import java.time.Instant
import java.util.Locale

/** How long a mute or ban lasts. */
sealed interface PunishTime {
    data object Permanent : PunishTime
    data class For(val duration: Duration) : PunishTime

    companion object {
        private val PERMANENT = setOf("perm", "permanent")

        /** Weeks, days, hours, minutes; each at most once, the larger first. */
        private val FORMAT = Regex("(?:(\\d{1,6})w)?(?:(\\d{1,6})d)?(?:(\\d{1,6})h)?(?:(\\d{1,6})m)?")
        private val UNITS = listOf(Duration.ofDays(7), Duration.ofDays(1), Duration.ofHours(1), Duration.ofMinutes(1))
        private val MAX = Duration.ofDays(3650) // the API's limit

        /** `30m`, `12h`, `7d`, `2w`, `1d12h`, `perm`; null for anything else (also 0 or more than 3650 days). */
        fun parse(text: String): PunishTime? {
            val t = text.lowercase(Locale.ROOT)
            if (t in PERMANENT) return Permanent
            val groups = FORMAT.matchEntire(t)?.groupValues?.drop(1) ?: return null
            val total = groups.zip(UNITS).fold(Duration.ZERO) { sum, (n, unit) ->
                if (n.isEmpty()) sum else sum + unit.multipliedBy(n.toLong())
            }
            return if (total.isZero || total > MAX) null else For(total)
        }

        /** The time until `expiresAt` in its two largest units: `6 days 4 hours`. */
        fun left(expiresAt: Instant, now: Instant): String {
            val rest = Duration.between(now, expiresAt)
            if (rest < Duration.ofMinutes(1)) return "less than a minute"
            return listOf(rest.toDays() to "day", rest.toHoursPart().toLong() to "hour", rest.toMinutesPart().toLong() to "minute")
                .filter { it.first > 0 }.take(2)
                .joinToString(" ") { (n, unit) -> if (n == 1L) "1 $unit" else "$n ${unit}s" }
        }
    }
}
