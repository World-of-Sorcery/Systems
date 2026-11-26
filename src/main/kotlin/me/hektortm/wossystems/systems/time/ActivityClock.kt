package me.hektortm.wossystems.systems.time

import me.hektortm.wossystems.systems.time.ActivitySchedule.Occurrence
import me.hektortm.wossystems.systems.time.model.Activity
import java.time.Instant
import java.time.ZoneId

/**
 * Follows real time through the schedule: which activities run now, which started or ended
 * since the last look, and which comes next. It has no clock of its own; [TimeEvents]
 * hands it the time once a second. Not thread safe: use it from one thread.
 *
 * The first [resync] is the start-up: what runs at that moment is running, and nothing
 * is reported as started (a restart during an activity must not start it a second time). A later
 * resync is a reload: the new schedule is taken as if it had been there at the last look, so an
 * activity removed while it runs just disappears (no end), one that now covers that moment runs
 * (no start), and a start or end that falls between the last look and now is still reported.
 */
class ActivityClock {

    /**
     * What one look found.
     *
     * @param started occurrences whose start passed since the last look, by start then id
     * @param ended   occurrences whose end passed since the last look, by end then id; one that
     *                started and ended in between is in both lists
     * @param shown   the running occurrence for the boss bar (the latest start; same start: the
     *                first id), or null
     * @param next    the next occurrence to start, or null when nothing is scheduled
     */
    @JvmRecord
    data class Tick(
        val started: List<Occurrence>,
        val ended: List<Occurrence>,
        val shown: Occurrence?,
        val next: Occurrence?,
    ) {
        /**
         * The starts and ends in the order they happened. At the same moment ends come first, so
         * an activity that closes something is done before the one that follows it opens it again.
         */
        fun changes(): List<Change> {
            val out = ArrayList<Change>()
            for (o in started) out.add(Change(o, true))
            for (o in ended) out.add(Change(o, false))
            out.sortWith(
                compareBy<Change> { it.at() }
                    .thenBy { it.start }
                    .thenBy { it.occurrence.activity.id.toString() },
            )
            return out
        }
    }

    /** One start (`start` true) or end of an occurrence. */
    @JvmRecord
    data class Change(val occurrence: Occurrence, val start: Boolean) {
        fun at(): Instant = if (start) occurrence.start else occurrence.end
    }

    private var activities: List<Activity> = listOf()
    private var zone: ZoneId? = null
    private var last: Instant? = null
    private val running = ArrayList<Occurrence>()
    private var next: Occurrence? = null

    /** Takes a (new) schedule: `enabled` are the activities that happen, `zone` their time zone. */
    fun resync(enabled: Collection<Activity>, zone: ZoneId, now: Instant): Tick {
        this.activities = java.util.List.copyOf(enabled)
        this.zone = zone
        // The start-up (or a clock set back): begin at now. A reload: stay at the last look.
        val previous = last
        val at = if (previous == null || now.isBefore(previous)) now else previous
        last = at
        running.clear()
        // "Contains that moment": started at or before it, ends after it.
        for (a in activities) running.addAll(ActivitySchedule.between(a, zone, at, at.plusNanos(1)))
        next = findNext(at)
        return tick(now)
    }

    /** Moves on to `now`. Before the first [resync], and when time went backwards, nothing happens. */
    fun tick(now: Instant): Tick {
        val last = this.last
        if (last == null || !now.isAfter(last)) return Tick(listOf(), listOf(), shown(), next)
        val zone = this.zone!!

        val started = ArrayList<Occurrence>()
        for (a in activities) {
            for (o in ActivitySchedule.between(a, zone, last, now.plusNanos(1))) {
                if (o.start.isAfter(last) && !o.start.isAfter(now)) started.add(o)
            }
        }
        started.sortWith(BY_START)
        running.addAll(started)

        val ended = ArrayList<Occurrence>()
        running.removeIf { o ->
            if (o.end.isAfter(now)) return@removeIf false
            ended.add(o)
            true
        }
        ended.sortWith(BY_END)

        this.last = now
        // No next means nothing will ever start with this schedule: only a passed one is looked up again.
        val current = next
        if (current != null && !current.start.isAfter(now)) next = findNext(now)
        return Tick(started, ended, shown(), next)
    }

    private fun shown(): Occurrence? = running.minWithOrNull(SHOWN_FIRST)

    private fun findNext(now: Instant): Occurrence? {
        var best: Occurrence? = null
        for (a in activities) {
            val o = ActivitySchedule.nextAfter(a, zone!!, now).orElse(null)
            if (o != null && (best == null || BY_START.compare(o, best) < 0)) best = o
        }
        return best
    }

    private companion object {
        val BY_ID: Comparator<Occurrence> = compareBy { it.activity.id.toString() }
        val BY_START: Comparator<Occurrence> = compareBy<Occurrence> { it.start }.then(BY_ID)
        val BY_END: Comparator<Occurrence> = compareBy<Occurrence> { it.end }.then(BY_ID)

        /** Latest start first; of those, the first id. */
        val SHOWN_FIRST: Comparator<Occurrence> = compareByDescending<Occurrence> { it.start }.then(BY_ID)
    }
}
