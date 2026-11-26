package me.hektortm.wossystems.systems.time

import java.time.Duration

/** A countdown as the boss bar shows it. */
object CountdownFormat {

    /**
     * `2d 5h` from a day up, `1h 23m` from an hour up, `12:34` below an hour.
     * A started second counts as a whole one (the last second reads 00:01, not 00:00); a time
     * that has passed is 00:00.
     */
    @JvmStatic
    fun format(left: Duration): String {
        val seconds = maxOf(0L, Math.floorDiv(left.toMillis() + 999, 1000L))
        val days = seconds / 86_400
        val hours = seconds % 86_400 / 3_600
        val minutes = seconds % 3_600 / 60
        if (days > 0) return "${days}d ${hours}h"
        if (hours > 0) return "${hours}h ${minutes}m"
        return String.format("%02d:%02d", minutes, seconds % 60)
    }
}
