package me.hektortm.wossystems.systems.time

import com.google.gson.JsonParser
import me.hektortm.wossystems.systems.time.model.Activity
import me.hektortm.wossystems.systems.time.model.Activity.Repeat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Optional

/**
 * The repeat rule. The cases in time/schedule-cases.json are shared with the portal
 * (AdminPortal/src/modules/timeevents/schedule-cases.json, read by schedule.test.ts):
 * keep the two copies identical.
 */
class ActivityScheduleTest {

    @TestFactory
    fun sharedCases(): List<DynamicTest> {
        val cases = InputStreamReader(javaClass.getResourceAsStream("/time/schedule-cases.json")!!, StandardCharsets.UTF_8).use {
            JsonParser.parseReader(it).asJsonArray
        }
        val tests = ArrayList<DynamicTest>()
        for (e in cases) {
            val c = e.asJsonObject
            tests.add(
                DynamicTest.dynamicTest(c.get("name").asString) {
                    val a = TimeDAO.fromJson(c.getAsJsonObject("schedule"))
                    val want = c.getAsJsonArray("starts").map { LocalDateTime.parse(it.asString).toString() }
                    val got = ActivitySchedule.localStarts(
                        a,
                        LocalDateTime.parse(c.get("from").asString),
                        LocalDateTime.parse(c.get("to").asString),
                    ).map { it.toString() }
                    assertEquals(want, got)
                },
            )
        }
        assertTrue(tests.size >= 20, "the shared cases were not found")
        return tests
    }

    @Test
    fun anOldSeriesFarFromItsStartAnswersAtOnce() {
        val a = activity("daily", "2020-01-01T08:00:00", 60, Repeat.DAILY, 1, setOf(), null)
        val began = System.nanoTime()
        val got = ActivitySchedule.between(a, BERLIN, Instant.parse("2035-06-01T00:00:00Z"), Instant.parse("2035-06-08T00:00:00Z"))
        val millis = (System.nanoTime() - began) / 1_000_000
        assertEquals(7, got.size)
        assertTrue(millis < 50, "took $millis ms")
    }

    @Test
    fun aTimeInTheSpringGapMovesForward() {
        // 02:30 does not exist on 29 March 2026 in Berlin: the clocks jump from 02:00 to 03:00.
        val a = activity("gap", "2026-03-28T02:30:00", 30, Repeat.DAILY, 1, setOf(), null)
        val got = ActivitySchedule.between(a, BERLIN, Instant.parse("2026-03-29T00:00:00Z"), Instant.parse("2026-03-29T12:00:00Z"))
        assertEquals(listOf(Instant.parse("2026-03-29T01:30:00Z")), got.map { it.start })
        assertEquals(Instant.parse("2026-03-29T02:00:00Z"), got[0].end)
    }

    @Test
    fun aTimeThatHappensTwiceUsesTheFirst() {
        // 02:30 happens twice on 25 October 2026 in Berlin: first at 00:30Z (summer time).
        val a = activity("twice", "2026-10-24T02:30:00", 30, Repeat.DAILY, 1, setOf(), null)
        val got = ActivitySchedule.between(a, BERLIN, Instant.parse("2026-10-24T22:00:00Z"), Instant.parse("2026-10-25T12:00:00Z"))
        assertEquals(listOf(Instant.parse("2026-10-25T00:30:00Z")), got.map { it.start })
    }

    @Test
    fun aWeeklyEventStaysAtItsWallClockTimeAcrossSummerTime() {
        val a = activity("sat", "2026-03-21T20:00:00", 90, Repeat.WEEKLY, 1, setOf(), null)
        val got = ActivitySchedule.between(a, BERLIN, Instant.parse("2026-03-27T00:00:00Z"), Instant.parse("2026-04-05T00:00:00Z"))
        assertEquals(listOf(Instant.parse("2026-03-28T19:00:00Z"), Instant.parse("2026-04-04T18:00:00Z")), got.map { it.start })
    }

    @Test
    fun betweenKeepsAnOccurrenceThatIsStillRunning() {
        val a = activity("late", "2026-11-14T23:00:00", 120, Repeat.NONE, 1, setOf(), null)
        val during = Instant.parse("2026-11-14T23:30:00Z") // 00:30 in Berlin, an hour and a half in
        val got = ActivitySchedule.between(a, BERLIN, during, during.plusSeconds(1))
        assertEquals(1, got.size)
        assertEquals(Instant.parse("2026-11-14T22:00:00Z"), got[0].start)
        assertEquals(Instant.parse("2026-11-15T00:00:00Z"), got[0].end)
        // Over: it ended exactly at the range's start.
        assertTrue(ActivitySchedule.between(a, BERLIN, got[0].end, got[0].end.plusSeconds(60)).isEmpty())
    }

    @Test
    fun nextAfter() {
        val once = activity("once", "2026-11-14T20:00:00", 60, Repeat.NONE, 1, setOf(), null)
        val start = Instant.parse("2026-11-14T19:00:00Z")
        assertEquals(Optional.of(start), ActivitySchedule.nextAfter(once, BERLIN, start.minusSeconds(1)).map { it.start })
        // Strictly after: at the start itself, and later, a one-off event has no next.
        assertEquals(Optional.empty<ActivitySchedule.Occurrence>(), ActivitySchedule.nextAfter(once, BERLIN, start))
        assertEquals(Optional.empty<ActivitySchedule.Occurrence>(), ActivitySchedule.nextAfter(once, BERLIN, Instant.parse("2030-01-01T00:00:00Z")))

        val weekly = activity("weekly", "2026-11-14T20:00:00", 60, Repeat.WEEKLY, 1, setOf(), null)
        assertEquals(Optional.of(Instant.parse("2026-11-21T19:00:00Z")), ActivitySchedule.nextAfter(weekly, BERLIN, start).map { it.start })
        // Far ahead of a rare series: every four years on 29 February.
        val leap = activity("leap", "2024-02-29T09:00:00", 60, Repeat.YEARLY, 1, setOf(), null)
        assertEquals(
            Optional.of(Instant.parse("2028-02-29T08:00:00Z")),
            ActivitySchedule.nextAfter(leap, BERLIN, Instant.parse("2024-03-01T00:00:00Z")).map { it.start },
        )
        // A series that ended has no next.
        val ended = activity("ended", "2026-11-01T08:00:00", 30, Repeat.DAILY, 1, setOf(), "2026-11-03")
        assertEquals(Optional.empty<ActivitySchedule.Occurrence>(), ActivitySchedule.nextAfter(ended, BERLIN, Instant.parse("2026-11-04T00:00:00Z")))
    }

    @Test
    fun anActivityWithoutAUsableScheduleNeverHappens() {
        val noStart = Activity("x", true, "x", null, null, 60, Repeat.DAILY, 1, setOf(), null, null, null)
        val noInterval = activity("y", "2026-11-14T20:00:00", 60, Repeat.DAILY, 0, setOf(), null)
        val noLength = activity("z", "2026-11-14T20:00:00", 0, Repeat.NONE, 1, setOf(), null)
        val from = Instant.parse("2026-11-01T00:00:00Z")
        // An interval no portal can save: it must not walk off the end of the calendar and throw every second.
        val absurd = activity("big", "2026-10-01T20:00:00", 60, Repeat.YEARLY, 2_000_000_000, setOf(), null)
        for (a in listOf(noStart, noInterval, noLength, absurd)) {
            assertTrue(ActivitySchedule.between(a, BERLIN, from, from.plusSeconds(86_400L * 60)).isEmpty(), a.id)
            assertEquals(Optional.empty<ActivitySchedule.Occurrence>(), ActivitySchedule.nextAfter(a, BERLIN, from), a.id)
        }
    }

    companion object {
        private val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")

        @JvmStatic
        fun activity(id: String, startsAt: String, minutes: Int, repeat: Repeat, interval: Int, weekdays: Set<DayOfWeek>, until: String?): Activity =
            Activity(
                id, true, id, null, LocalDateTime.parse(startsAt), minutes, repeat, interval,
                weekdays, if (until == null) null else LocalDate.parse(until), null, null,
            )
    }
}
