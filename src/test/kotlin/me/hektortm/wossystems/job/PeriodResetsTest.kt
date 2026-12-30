package me.hektortm.wossystems.job

import com.google.gson.JsonParser
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.database.AsyncWriteQueue
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.FrozenPlayers
import me.hektortm.wossystems.util.IdRules.Period
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.ZonedDateTime
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.logging.Logger

class PeriodResetsTest {
    private val log = Logger.getLogger("PeriodResetsTest")
    private val events = CopyOnWriteArrayList<String>()
    private var now = ZonedDateTime.parse("2026-12-31T23:59:58+01:00[Europe/Berlin]") // a Thursday
    private var answer = """{"reset":[]}"""
    private val writer = ApiWriter({ _, _, _, _ -> events.add("post"); JsonParser.parseString(answer) }, log, FrozenPlayers(log))

    private fun resets(runs: Boolean, send: () -> Unit = { events.add("start") }) =
        PeriodResets(runs, writer, { send(); null }, { events.add("clear " + it.sorted()) }, Executor { it.run() }, { now }, log)

    private fun tick(r: PeriodResets) {
        r.tick()
        AsyncWriteQueue.barrier().get(5, TimeUnit.SECONDS)
    }

    @Test
    fun periodsStartAtMidnightServerTime() {
        val starts = PeriodResets.message(PeriodRules.starts(ZonedDateTime.parse("2026-07-15T13:00:00+02:00[Europe/Berlin]")))
        assertThat(starts).containsEntry("daily", "2026-07-15T00:00+02:00").containsEntry("weekly", "2026-07-13T00:00+02:00")
            .containsEntry("monthly", "2026-07-01T00:00+02:00").containsEntry("yearly", "2026-01-01T00:00+01:00")
    }

    @Test
    fun aNewPeriodClearsTheMemoryFirstThenTheApi() {
        val r = resets(true)
        r.catchUp()
        tick(r)
        assertThat(events).containsExactly("start")

        now = now.plusSeconds(2) // 1 January, a Friday: no new week
        answer = """{"reset":["daily","monthly","yearly"]}"""
        tick(r)
        tick(r)
        assertThat(events).containsExactly("start", "clear [DAILY, MONTHLY, YEARLY]", "post")
    }

    @Test
    fun aServerThatDoesNotRunItOnlyClearsItsMemory() {
        val r = resets(false)
        r.catchUp()
        now = now.plusSeconds(2)
        tick(r)
        assertThat(events).containsExactly("clear [DAILY, MONTHLY, YEARLY]")
    }

    @Test
    fun aFailedStartIsMadeUpFor() {
        val r = resets(true) { throw ApiException(0, "unavailable", "down") }
        r.catchUp()
        answer = """{"reset":["daily"]}""" // missed while the server was down
        tick(r)
        tick(r)
        assertThat(events).containsExactly("post", "clear [DAILY]")
    }
}
