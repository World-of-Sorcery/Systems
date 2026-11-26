package me.hektortm.wossystems.systems.cooldowns

import java.time.Instant

/** The arithmetic of cooldowns, kept apart from the server so it can be tested. */
object CooldownRules {

    /** Seconds left at `nowMillis` on a cooldown of `durationSeconds` started at `start` (0 or less: ran out). */
    @JvmStatic
    fun remainingSeconds(start: Instant, durationSeconds: Long, nowMillis: Long): Long =
        durationSeconds - (nowMillis - start.toEpochMilli()) / 1000

    /** The cooldown id of a running entry: a global key is the id, a local key is the id, NUL, the binding. */
    @JvmStatic
    fun cooldownId(key: String, local: Boolean): String = if (local) key.substring(0, key.indexOf('\u0000')) else key

    /** The keys of `running` that have run out at `nowMillis`; `duration` gives a cooldown id's length in seconds. */
    @JvmStatic
    fun dueKeys(running: Map<String, Instant>, local: Boolean, nowMillis: Long, duration: (String) -> Long): List<String> {
        if (running.isEmpty()) return emptyList()
        var due: MutableList<String>? = null
        for ((key, start) in running) {
            if (remainingSeconds(start, duration(cooldownId(key, local)), nowMillis) > 0) continue
            if (due == null) due = ArrayList()
            due.add(key)
        }
        return due ?: emptyList()
    }
}
