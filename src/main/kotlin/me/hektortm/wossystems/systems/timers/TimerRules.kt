package me.hektortm.wossystems.systems.timers

import java.time.Instant

/** The arithmetic of timers, kept apart from the server so it can be tested. */
object TimerRules {

    /** Whether a timer started at `start` is older than its max duration at `now`. */
    @JvmStatic
    fun expired(start: Instant, maxDurationSeconds: Long, now: Instant): Boolean =
        elapsedMillis(start, now) > maxDurationSeconds * 1000

    @JvmStatic
    fun elapsedMillis(start: Instant, now: Instant): Long = maxOf(0L, now.toEpochMilli() - start.toEpochMilli())

    /** A run of `ms` is a new best when there is none yet or it is faster. */
    @JvmStatic
    fun isNewBest(best: Long?, ms: Long): Boolean = best == null || ms < best
}
