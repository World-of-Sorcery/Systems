package me.hektortm.wossystems.systems.timers

import me.hektortm.wossystems.text.TimeFormat

/**
 * The text of `{timers.duration|seconds|best|last:<id>}`. An empty text
 * when there is nothing to show (no running timer, no best yet), so a hologram
 * line can stay blank; null for a key timers don't have (left as written).
 */
object TimerPlaceholders {

    @JvmStatic
    fun value(key: String, runningMs: Long?, bestMs: Long?, lastMs: Long?): String? =
        when (key) {
            "duration" -> if (runningMs == null) "" else TimeFormat.millis(runningMs)
            "seconds" -> if (runningMs == null) "" else (runningMs / 1000).toString()
            "best" -> if (bestMs == null) "" else TimeFormat.millis(bestMs)
            "last" -> if (lastMs == null) "" else TimeFormat.millis(lastMs)
            else -> null
        }
}
