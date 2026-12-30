package me.hektortm.wossystems.job

import com.google.gson.JsonElement
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.util.IdRules.Period
import java.time.ZonedDateTime
import java.util.concurrent.Executor
import java.util.logging.Logger

/**
 * Clears the stats, unlockables and cooldowns of a period (ids with `daily_`, `weekly_`,
 * `monthly_`, `yearly_`) when the next one starts.
 *
 * Every server clears what it holds in memory by its own clock; one server per realm
 * ([JobRules.runsScheduled]) tells the API, which remembers the last period it cleared: a reset
 * missed while the server was down is made up for at the next start ([catchUp]), and telling it
 * twice changes nothing. End interactions of cleared cooldowns don't run.
 *
 * @param clear drops the periods' values from this server's memory (called on the main thread)
 */
class PeriodResets(
    private val runs: Boolean,
    private val writer: ApiWriter,
    private val send: (Any) -> JsonElement?,
    private val clear: (Set<Period>) -> Unit,
    private val mainThread: Executor,
    private val clock: () -> ZonedDateTime,
    private val log: Logger,
) {
    private var starts = PeriodRules.starts(clock())

    /** The periods whose running one is already cleared from this server's memory. */
    private val cleared = HashSet<Period>()
    private var told = !runs
    private var nextTry = clock()

    /** At enable, before players can join: tells the API at once (blocking), so nobody loads old values. */
    fun catchUp() {
        if (!runs) return
        try {
            send(message(starts))
            told = true
        } catch (e: ApiException) {
            log.warning("[Resets] could not tell the API at start, trying again: " + e.message)
        }
    }

    /** Every second, on the main thread. */
    fun tick() {
        val now = clock()
        val current = PeriodRules.starts(now)
        val begun = current.filter { (period, start) -> starts[period] != start }.keys
        if (begun.isNotEmpty()) {
            starts = current
            // Before the API is told: what players gain from now on is written after the reset.
            clear(begun)
            cleared.addAll(begun)
            if (runs) {
                told = false
                nextTry = now
            }
        }
        if (told || now.isBefore(nextTry)) return
        nextTry = now.plusSeconds(RETRY_SECONDS)
        val sent = starts
        writer.post(PATH, message(sent)) { answer -> mainThread.execute { answered(sent, answer) } }
    }

    private fun answered(sent: Map<Period, ZonedDateTime>, answer: JsonElement?) {
        if (sent == starts) told = true
        // Made up for late: players who joined since still hold the old values.
        val names = if (answer != null && answer.isJsonObject) Json.strings(answer.asJsonObject, "reset") else emptyList()
        val late = Period.entries.filter { it.key in names && it !in cleared }.toSet()
        if (late.isEmpty()) return
        clear(late)
        cleared.addAll(late)
    }

    companion object {
        const val PATH = "/v1/server/period-resets"
        private const val RETRY_SECONDS = 60L

        fun message(starts: Map<Period, ZonedDateTime>): Map<String, String> =
            starts.entries.associate { (period, start) -> period.key to start.toOffsetDateTime().toString() }
    }
}
