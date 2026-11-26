package me.hektortm.wossystems.systems.time.model

import me.hektortm.wossystems.database.BaseEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/**
 * A time event ("activity"): it happens at a real date and time, once or on a repeat.
 * `startsAt` is a wall clock time in the schedule time zone the API hands out
 * (see `TimeDAO.zone()`), so "Saturdays at 20:00" stays at 20:00 across summer
 * time changes. When it happens is worked out by `ActivitySchedule`.
 *
 * @param repeatWeekdays weekly only; empty = the weekday of `startsAt`
 * @param repeatUntil    the last day an occurrence may start; null = forever
 */
class Activity(
    id: String?,
    @get:JvmName("getIsEnabled") val isEnabled: Boolean,
    val name: String?,
    val message: String?,
    val startsAt: LocalDateTime?,
    val durationMinutes: Int,
    repeat: Repeat?,
    val repeatInterval: Int,
    repeatWeekdays: Set<DayOfWeek>?,
    val repeatUntil: LocalDate?,
    val startInteraction: String?,
    val endInteraction: String?,
) : BaseEntity(id) {

    enum class Repeat {
        NONE, DAILY, WEEKLY, MONTHLY, YEARLY;

        companion object {
            /** The API's lower-case name ("weekly"); null or empty is [NONE]. */
            @JvmStatic
            fun of(name: String?): Repeat =
                if (name.isNullOrEmpty()) NONE else valueOf(name.uppercase(Locale.ROOT))
        }
    }

    val repeat: Repeat = repeat ?: Repeat.NONE
    val repeatWeekdays: Set<DayOfWeek> = if (repeatWeekdays == null) setOf() else java.util.Set.copyOf(repeatWeekdays)
}
