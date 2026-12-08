package me.hektortm.wossystems.systems.time

import me.hektortm.wossystems.systems.time.ActivityClock.Tick
import me.hektortm.wossystems.systems.time.ActivitySchedule.Occurrence
import me.hektortm.wossystems.systems.time.BossBarManager.Entry
import me.hektortm.wossystems.systems.time.model.Activity
import me.hektortm.wossystems.systems.time.model.Activity.Repeat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant

/** What the activity bar shows for a look of the clock. */
class BarContentTest {

    private fun occurrence(name: String, start: Instant, minutes: Int): Occurrence {
        val a = ActivityScheduleTest.activity(name.lowercase(), "2026-11-14T20:00:00", minutes, Repeat.NONE, 1, setOf(), null)
        val named = Activity(a.id, true, name, null, a.startsAt, minutes, Repeat.NONE, 1, setOf(), null, null, null)
        return Occurrence(named, start, start.plusSeconds(60L * minutes))
    }

    private fun tick(shown: Occurrence?, next: Occurrence?): Tick = Tick(listOf(), listOf(), shown, next)

    @Test
    fun whileOneRunsTheNextIsShownBesideIt() {
        val running = occurrence("&6Duel", NOW.minusSeconds(30 * 60), 60) // 30 min left
        val next = occurrence("&#ff8800Hunt", NOW.plusSeconds(2 * 3600 + 300), 60) // in 2h 5m
        val bar = BarContent.of(tick(running, next), NOW, "Next:")
        assertEquals(listOf(Entry("&6Duel", null), Entry("Next: &#ff8800Hunt&r | 2h 5m", null)), bar.entries)
        assertEquals(0.5f, bar.progress, 0.001f, "the bar drains with the running one")
    }

    @Test
    fun whileOneRunsAndNothingElseIsComingOnlyItIsShown() {
        val running = occurrence("Duel", NOW.minusSeconds(15 * 60), 60)
        val bar = BarContent.of(tick(running, null), NOW, "Next:")
        assertEquals(listOf(Entry("Duel", null)), bar.entries)
        assertEquals(0.75f, bar.progress, 0.001f)
    }

    @Test
    fun withNothingRunningOnlyTheNextIsShown() {
        val next = occurrence("Hunt", NOW.plusSeconds(90), 60)
        val bar = BarContent.of(tick(null, next), NOW, "Next:")
        assertEquals(listOf(Entry("Next: Hunt&r | 01:30", null)), bar.entries)
        assertEquals(1f, bar.progress)
    }

    @Test
    fun withNothingAtAllTheBarIsEmpty() {
        val bar = BarContent.of(tick(null, null), NOW, "Next:")
        assertTrue(bar.entries.isEmpty())
    }

    @Test
    fun anActivityWithoutANameShowsItsId() {
        val running = occurrence("", NOW.minusSeconds(60), 60)
        assertEquals("", running.activity.name)
        assertEquals(running.activity.id, BarContent.of(tick(running, null), NOW, "Next:").entries[0].label)
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-11-14T19:30:00Z")
    }
}
