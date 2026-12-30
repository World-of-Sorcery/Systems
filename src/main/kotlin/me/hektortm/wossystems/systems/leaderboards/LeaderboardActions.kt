package me.hektortm.wossystems.systems.leaderboards

import me.hektortm.wosCore.net.NetworkBus
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.player.ApiWriter.Companion.seg
import me.hektortm.wossystems.player.PlayerSessions
import me.hektortm.wossystems.systems.stats.StatsDAO
import me.hektortm.wossystems.systems.timers.TimerDAO
import me.hektortm.wossystems.util.IdRules
import java.util.concurrent.Executor

/**
 * Lock, unlock, reset and end of a leaderboard (the `leaderboard` action
 * and `/leaderboard`). The API does the work in this server's realm; the
 * call goes out off the main thread and never holds up an action list. On the
 * answer this server shows the new board, a reset / end clears the source from
 * its sessions, and the other servers are told.
 */
class LeaderboardActions(
    private val boards: LeaderboardDAO,
    private val timers: TimerDAO,
    private val stats: StatsDAO,
    private val sessions: PlayerSessions,
    private val writer: ApiWriter,
    private val bus: NetworkBus,
    private val realm: String,
    private val mainThread: Executor,
) {

    /** `verb` is lock, unlock, reset or end; false for an unknown leaderboard (nothing is sent). */
    fun run(verb: String, id: String): Boolean {
        if (boards.get(id) == null) return false
        writer.post("/v1/server/leaderboards/" + seg(id) + "/" + verb, ApiWriter.body()) { answer ->
            mainThread.execute {
                boards.applyChange(id, Board.parse(answer))
                if (verb == "reset" || verb == "end") clearSource(id)
                NetworkLeaderboards.publish(bus, realm, id, verb)
            }
        }
        return true
    }

    /** Removes the board's source data (the stat, or the timer's best times) from this server's copies. */
    fun clearSource(id: String) {
        val def = boards.get(id) ?: return
        if (def.isTimer) {
            timers.clearBests(def.sourceId!!)
            return
        }
        val source = def.sourceId!!
        if (IdRules.of(source).global) {
            stats.forgetSharedStat(source)
            return
        }
        for (uuid in sessions.onlineIds()) {
            sessions.get(uuid)?.stats?.remove(source)
        }
    }
}
