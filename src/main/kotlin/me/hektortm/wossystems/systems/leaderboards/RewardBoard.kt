package me.hektortm.wossystems.systems.leaderboards

import com.google.gson.JsonElement
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.placeholder.Placeholders
import me.hektortm.wossystems.systems.leaderboards.model.Leaderboard
import me.hektortm.wossystems.systems.timers.TimerPlaceholders
import java.util.UUID

/**
 * A leaderboard as it ended, saved by wos-api on each of its reward mails. Ending a board mails
 * the rewards and resets it in one step, so by the time a reward item is built its place and
 * value can't be read live any more: they are read from here instead (and saved on the item,
 * see `CitemManager.giveValues`).
 *
 * @param sourceType `stat` or `timer`; `sourceId` the stat or timer the board ranks
 */
data class RewardBoard(val id: String, val sourceType: String, val sourceId: String, val board: Board) {

    /**
     * The ended board's value of `token` for the reward's recipient `owner`; null for a token it
     * doesn't answer (that one stays live).
     * - `{leaderboard.name|uuid|value:<this board>:<rank>}`, `{leaderboard.rank|lines:<this board>}`
     * - `{timers.best:<its timer>}`, `{stats.amount:<its stat>}`: the recipient's value on it
     * - `{player_name}`, `{player_uuid}`: the recipient, so the item keeps naming the winner
     *
     * @param def the board's settings (formats the values); null when it no longer exists
     */
    fun value(token: Placeholders.Token, owner: UUID, def: Leaderboard?): String? {
        val own = board.entries.firstOrNull { it.uuid == owner }
        if (token.isBare()) {
            return when (token.raw) {
                "player_name" -> own?.name
                "player_uuid" -> if (own == null) null else owner.toString()
                else -> null
            }
        }
        val key = token.key
        val tokenId = token.id ?: return null
        return when (token.namespace) {
            "leaderboard" ->
                if (key == "locked" || tokenId.substringBefore(':') != id) {
                    null
                } else if (key == "rank") {
                    own?.rank?.toString() ?: "" // needs no settings, so also when the board is gone
                } else {
                    LeaderboardPlaceholders.value(
                        key!!, tokenId, { if (it == id) def else null }, { board },
                        { _, u -> board.entries.firstOrNull { it.uuid == u }?.rank }, owner,
                    )
                }
            "timers" ->
                if (sourceType != "timer" || tokenId != sourceId || key != "best" || own == null) {
                    null
                } else {
                    TimerPlaceholders.value("best", null, own.value, null)
                }
            "stats" -> if (sourceType != "stat" || tokenId != sourceId || key != "amount" || own == null) null else own.value.toString()
            else -> null
        }
    }

    companion object {
        /** The API's `leaderboard` of a mail; null when there is none or it can't be read. */
        fun of(e: JsonElement?): RewardBoard? {
            if (e == null || !e.isJsonObject) return null
            val o = e.asJsonObject
            val id = Json.str(o, "id")
            if (id.isNullOrBlank()) return null
            return RewardBoard(id, Json.str(o, "source_type", ""), Json.str(o, "source_id", ""), Board.parse(o))
        }
    }
}
