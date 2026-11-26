package me.hektortm.wossystems.systems.timers

import me.hektortm.wossystems.content.ApiSource
import me.hektortm.wossystems.content.ContentStore
import me.hektortm.wossystems.player.ApiServices
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.body
import me.hektortm.wossystems.player.ApiWriter.Companion.seg
import me.hektortm.wossystems.player.PlayerSession
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.timers.model.Timer
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import java.time.Instant
import java.util.UUID
import java.util.function.Consumer

/**
 * Timers: definitions from `/v1/content/timers`; each player's running
 * timers and best times live in their [PlayerSession] and are saved in the
 * API (spec 2026-11-17-timers-and-leaderboards). A running timer older than its
 * max duration counts as not running and is removed.
 */
class TimerDAO(s: ApiServices) {
    /** How one stop ended: the run's time, and whether it beat the player's best. */
    @JvmRecord
    data class StopResult(val millis: Long, val newBest: Boolean)

    private val sessions: PlayerSessions = s.sessions
    private val writer: ApiWriter = s.writer
    private val store: ContentStore<Timer> = s.content.register(
        ContentStore("timers", "Timer", ApiSource.flat(s.api, "/v1/content/timers", "id", { Timer.fromJson(it) }, s.log)),
    )

    @Volatile
    private var onNewBest: Consumer<String> = Consumer { }

    init {
        sessions.onLoad { dropExpired(it) }
    }

    fun getTimer(id: String): Timer? = store.get(id)

    fun getAll(): Map<String, Timer> = store.asMap()

    /** Called with the timer id after a new best time on this server (refreshes its leaderboards). */
    fun onNewBest(hook: Consumer<String>) {
        this.onNewBest = hook
    }

    /** Starts (or restarts) the timer now. */
    fun start(p: Player, id: String) {
        val now = Instant.now()
        val s = sessions.get(p.uniqueId)
        if (s != null) {
            s.timers[id] = now
            s.lastRuns.remove(id)
        }
        writer.put(path(p.uniqueId, id), body("started_at", now.toString()))
    }

    /**
     * Stops the timer: the run's time, saved as the best when it beats it. Null
     * when the timer was not running or is past its max duration (then it is just removed).
     */
    fun stop(p: Player, id: String): StopResult? {
        val s = sessions.get(p.uniqueId) ?: return null
        val start = s.timers.remove(id) ?: return null
        writer.delete(path(p.uniqueId, id))
        val now = Instant.now()
        if (TimerRules.expired(start, maxDuration(id), now)) return null
        val ms = maxOf(1L, TimerRules.elapsedMillis(start, now))
        s.lastRuns[id] = ms
        val newBest = TimerRules.isNewBest(s.timerBests[id], ms)
        if (newBest) {
            s.timerBests[id] = ms
            writer.put(path(p.uniqueId, id) + "/best", body("best_ms", ms))
            // Only once the best is saved, or the board would be read without it.
            writer.afterWrites { onNewBest.accept(id) }
        }
        return StopResult(ms, newBest)
    }

    /** Removes the running timer without saving anything; false when it was not running. */
    fun cancel(p: Player, id: String): Boolean {
        val s = sessions.get(p.uniqueId)
        if (s == null || s.timers.remove(id) == null) return false
        writer.delete(path(p.uniqueId, id))
        return true
    }

    /** Milliseconds the timer has run, or null when it is not running (or expired). */
    fun runningMillis(p: Player, id: String): Long? {
        val start = sessions.get(p.uniqueId)?.timers?.get(id)
        val now = Instant.now()
        if (start == null || TimerRules.expired(start, maxDuration(id), now)) return null
        return TimerRules.elapsedMillis(start, now)
    }

    fun best(p: Player, id: String): Long? = sessions.get(p.uniqueId)?.timerBests?.get(id)

    fun lastRun(p: Player, id: String): Long? = sessions.get(p.uniqueId)?.lastRuns?.get(id)

    /** Forgets the player's best time of this timer (staff). */
    fun resetBest(p: OfflinePlayer, id: String) {
        sessions.get(p.uniqueId)?.timerBests?.remove(id)
        writer.delete(path(p.uniqueId, id) + "/best")
    }

    /** Drops the expired running timers of the online players. Pure in-memory scan plus the deletes. */
    fun expireDue(online: Iterable<Player>) {
        for (p in online) {
            val s = sessions.get(p.uniqueId)
            if (s != null) dropExpired(s)
        }
    }

    /** Removes the best times of one timer from every loaded session (after a leaderboard reset). */
    fun clearBests(timerId: String) {
        for (uuid in sessions.onlineIds()) {
            sessions.get(uuid)?.timerBests?.remove(timerId)
        }
    }

    private fun dropExpired(s: PlayerSession) {
        val now = Instant.now()
        val it = s.timers.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (!TimerRules.expired(e.value, maxDuration(e.key), now)) continue
            it.remove()
            writer.delete(path(s.uuid(), e.key))
        }
    }

    /** A timer's max duration in seconds; an unknown timer (deleted) gets the default hour. */
    private fun maxDuration(id: String): Long = store.get(id)?.maxDuration ?: 3600

    private companion object {
        fun path(uuid: UUID, id: String): String = "/v1/players/" + uuid + "/timers/" + seg(id)
    }
}
