package me.hektortm.wossystems.systems.time

import me.hektortm.wossystems.systems.time.ActivitySchedule.Occurrence
import me.hektortm.wossystems.systems.time.model.Activity
import me.hektortm.wossystems.systems.time.model.Activity.Repeat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

class ActivityClockTest {

    /** A wall clock time in Berlin as an instant. */
    private fun at(local: String): Instant = LocalDateTime.parse(local).atZone(BERLIN).toInstant()

    private fun once(id: String, start: String, minutes: Int): Activity =
        ActivityScheduleTest.activity(id, start, minutes, Repeat.NONE, 1, setOf(), null)

    private fun ids(occurrences: List<Occurrence>): List<String?> = occurrences.map { it.activity.id }

    private fun id(o: Occurrence?): String? = o?.activity?.id

    @Test
    fun aRestartDuringAnActivityShowsItWithoutStartingItAgain() {
        val clock = ActivityClock()
        val t = clock.resync(listOf(once("a", "2026-11-14T20:00:00", 60)), BERLIN, at("2026-11-14T20:30:00"))
        assertEquals("a", id(t.shown))
        assertTrue(t.started.isEmpty())
        assertTrue(t.ended.isEmpty())
        // And no start on the ticks after it either.
        assertTrue(clock.tick(at("2026-11-14T20:30:01")).started.isEmpty())
    }

    @Test
    fun startAndEndAreEachReportedOnce() {
        val clock = ActivityClock()
        val a = once("a", "2026-11-14T20:00:00", 60)
        val b = once("b", "2026-11-15T10:00:00", 60)
        var t = clock.resync(listOf(a, b), BERLIN, at("2026-11-14T19:59:59"))
        assertNull(t.shown)
        assertEquals("a", id(t.next))

        t = clock.tick(at("2026-11-14T20:00:00"))
        assertEquals(listOf("a"), ids(t.started))
        assertEquals("a", id(t.shown))
        assertEquals("b", id(t.next))

        t = clock.tick(at("2026-11-14T20:00:01"))
        assertTrue(t.started.isEmpty())
        assertEquals("a", id(t.shown))

        t = clock.tick(at("2026-11-14T21:00:00"))
        assertEquals(listOf("a"), ids(t.ended))
        assertNull(t.shown)
        assertEquals("b", id(t.next))

        t = clock.tick(at("2026-11-14T21:00:01"))
        assertTrue(t.ended.isEmpty())
    }

    @Test
    fun ofOverlappingActivitiesTheLatestStartIsShown() {
        val clock = ActivityClock()
        val longOne = once("long", "2026-11-14T20:00:00", 120)
        val shortOne = once("short", "2026-11-14T20:30:00", 30)
        clock.resync(listOf(longOne, shortOne), BERLIN, at("2026-11-14T19:00:00"))

        assertEquals(listOf("long"), ids(clock.tick(at("2026-11-14T20:00:00")).started))
        var t = clock.tick(at("2026-11-14T20:30:00"))
        assertEquals(listOf("short"), ids(t.started))
        assertEquals("short", id(t.shown))

        t = clock.tick(at("2026-11-14T21:00:00"))
        assertEquals(listOf("short"), ids(t.ended))
        assertEquals("long", id(t.shown))
    }

    @Test
    fun activitiesStartingTogetherShowTheFirstById() {
        val clock = ActivityClock()
        clock.resync(listOf(once("b", "2026-11-14T20:00:00", 60), once("a", "2026-11-14T20:00:00", 60)), BERLIN, at("2026-11-14T19:00:00"))
        val t = clock.tick(at("2026-11-14T20:00:00"))
        assertEquals(listOf("a", "b"), ids(t.started))
        assertEquals("a", id(t.shown))
    }

    @Test
    fun aTickGapOverAWholeOccurrenceReportsItsStartAndItsEnd() {
        val clock = ActivityClock()
        clock.resync(listOf(once("e", "2026-11-14T20:00:00", 1)), BERLIN, at("2026-11-14T19:59:59"))
        var t = clock.tick(at("2026-11-14T20:03:00"))
        assertEquals(listOf("e"), ids(t.started))
        assertEquals(listOf("e"), ids(t.ended))
        assertNull(t.shown)
        // Once: nothing again afterwards.
        t = clock.tick(at("2026-11-14T20:03:01"))
        assertTrue(t.started.isEmpty())
        assertTrue(t.ended.isEmpty())
    }

    @Test
    fun anActivityRemovedWhileItRunsDisappearsWithoutAnEnd() {
        val clock = ActivityClock()
        clock.resync(listOf(once("a", "2026-11-14T20:00:00", 60)), BERLIN, at("2026-11-14T20:10:00"))
        var t = clock.resync(listOf(), BERLIN, at("2026-11-14T20:20:00"))
        assertNull(t.shown)
        assertTrue(t.ended.isEmpty())
        t = clock.tick(at("2026-11-14T21:00:00"))
        assertTrue(t.ended.isEmpty())
        assertTrue(t.started.isEmpty())
    }

    @Test
    fun anActivityMovedWhileItRunsStartsAtItsNewTime() {
        val clock = ActivityClock()
        clock.resync(listOf(once("a", "2026-11-14T20:00:00", 60)), BERLIN, at("2026-11-14T20:10:00"))
        val t = clock.resync(listOf(once("a", "2026-11-14T21:10:00", 60)), BERLIN, at("2026-11-14T20:10:30"))
        assertNull(t.shown)
        assertTrue(t.started.isEmpty())
        assertEquals("a", id(t.next))
        assertEquals(listOf("a"), ids(clock.tick(at("2026-11-14T21:10:00")).started))
    }

    @Test
    fun aReloadDoesNotSwallowAStartOrAnEndInTheSameSecond() {
        val clock = ActivityClock()
        val ending = once("ending", "2026-11-14T19:00:00", 60)
        val starting = once("starting", "2026-11-14T20:00:00", 60)
        clock.resync(listOf(ending, starting), BERLIN, at("2026-11-14T19:59:59"))
        // Staff save something unrelated; the next look is a reload, just after 20:00.
        val t = clock.resync(listOf(ending, starting, once("other", "2026-12-01T10:00:00", 60)), BERLIN, at("2026-11-14T20:00:01"))
        assertEquals(listOf("starting"), ids(t.started))
        assertEquals(listOf("ending"), ids(t.ended))
        assertEquals("starting", id(t.shown))
        assertTrue(clock.tick(at("2026-11-14T20:00:02")).started.isEmpty())
    }

    @Test
    fun changesComeInTheOrderTheyHappenedWithEndsBeforeStartsAtTheSameMoment() {
        val clock = ActivityClock()
        // a ends at 21:00 exactly when b starts; c starts and ends inside the gap, before both.
        val a = once("a", "2026-11-14T20:00:00", 60)
        val b = once("b", "2026-11-14T21:00:00", 60)
        val c = once("c", "2026-11-14T20:30:00", 10)
        clock.resync(listOf(a, b, c), BERLIN, at("2026-11-14T20:10:00"))
        val seen = clock.tick(at("2026-11-14T21:00:00")).changes().map { (if (it.start) "start " else "end ") + it.occurrence.activity.id }
        assertEquals(listOf("start c", "end c", "end a", "start b"), seen)
    }

    @Test
    fun withNothingScheduledThereIsNothingToShow() {
        val clock = ActivityClock()
        var t = clock.resync(listOf(), BERLIN, at("2026-11-14T20:00:00"))
        assertNull(t.shown)
        assertNull(t.next)
        t = clock.tick(at("2026-11-14T20:00:01"))
        assertNull(t.shown)
        assertNull(t.next)

        // A weekly event whose last day lies before its first occurrence never happens.
        val never = ActivityScheduleTest.activity("never", "2026-11-09T18:00:00", 60, Repeat.WEEKLY, 1, setOf(DayOfWeek.SATURDAY), "2026-11-13")
        t = clock.resync(listOf(never), BERLIN, at("2026-11-01T00:00:00"))
        assertNull(t.shown)
        assertNull(t.next)
    }

    @Test
    fun aRepeatingActivityIsNextAgainAfterItEnds() {
        val clock = ActivityClock()
        val weekly = ActivityScheduleTest.activity("w", "2026-11-14T20:00:00", 60, Repeat.WEEKLY, 1, setOf(), null)
        clock.resync(listOf(weekly), BERLIN, at("2026-11-14T19:00:00"))
        var t = clock.tick(at("2026-11-14T20:00:00"))
        assertEquals("w", id(t.shown))
        assertNotNull(t.next)
        assertEquals(at("2026-11-21T20:00:00"), t.next!!.start)
        t = clock.tick(at("2026-11-14T21:00:00"))
        assertNull(t.shown)
        assertEquals(at("2026-11-21T20:00:00"), t.next!!.start)
    }

    @Test
    fun aClockThatJumpsBackChangesNothing() {
        val clock = ActivityClock()
        clock.resync(listOf(once("a", "2026-11-14T20:00:00", 60)), BERLIN, at("2026-11-14T20:10:00"))
        val t = clock.tick(at("2026-11-14T19:00:00"))
        assertEquals("a", id(t.shown))
        assertTrue(t.started.isEmpty())
        assertTrue(t.ended.isEmpty())
    }

    @Test
    fun tickingBeforeTheFirstResyncIsEmpty() {
        val t = ActivityClock().tick(Instant.parse("2026-11-14T20:00:00Z"))
        assertNull(t.shown)
        assertNull(t.next)
        assertTrue(t.started.isEmpty())
    }

    private companion object {
        val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")
    }
}
