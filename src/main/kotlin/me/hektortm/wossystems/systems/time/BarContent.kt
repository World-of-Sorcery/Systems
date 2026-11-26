package me.hektortm.wossystems.systems.time

import me.hektortm.wossystems.systems.time.ActivityClock.Tick
import me.hektortm.wossystems.systems.time.BossBarManager.Entry
import me.hektortm.wossystems.systems.time.model.Activity
import java.time.Duration
import java.time.Instant

/**
 * What the activity bar shows for one look of the clock: the running activity (its name only),
 * then the next one with the countdown to its start, in one box ("Next: Hunt | 2h 5m"). Either can be
 * missing; with neither the bar is empty. The bar drains with the running activity.
 *
 * @param entries  the pairs of boxes, in order
 * @param progress how full the bar is, 0 to 1
 */
@JvmRecord
data class BarContent(val entries: List<Entry>, val progress: Float) {

    companion object {
        /** @param nextWord the language file's word before the next activity ("Next:") */
        @JvmStatic
        fun of(tick: Tick, now: Instant, nextWord: String): BarContent {
            val entries = ArrayList<Entry>(2)
            var progress = 1f
            val shown = tick.shown
            if (shown != null) {
                val left = Duration.between(now, shown.end)
                val length = Duration.between(shown.start, shown.end).toMillis()
                progress = if (length <= 0) 0f else maxOf(0f, minOf(1f, left.toMillis().toFloat() / length))
                entries.add(Entry(nameOf(shown.activity), null))
            }
            val next = tick.next
            if (next != null) {
                // One box: "Next: Hunt | 2h 5m". &r ends the name's colour before the pipe.
                val countdown = CountdownFormat.format(Duration.between(now, next.start))
                entries.add(Entry(nextWord + " " + nameOf(next.activity) + "&r | " + countdown, null))
            }
            return BarContent(java.util.List.copyOf(entries), progress)
        }

        private fun nameOf(activity: Activity): String? {
            val name = activity.name
            return if (name.isNullOrEmpty()) activity.id else name
        }
    }
}
