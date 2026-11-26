package me.hektortm.wossystems.systems.leaderboards

import me.hektortm.wossystems.systems.leaderboards.model.Leaderboard
import java.util.UUID
import java.util.function.BiFunction
import java.util.function.Function

/**
 * The text of `{leaderboard.<key>:<id>[:<rank>]}`, from the cached board only:
 * - `name|uuid|value:<id>:<rank>`: who holds the rank and their value; empty when nobody does
 * - `lines:<id>`: the board's lines; `locked:<id>`: true / false;
 *   `rank:<id>`: the viewing player's own rank (also below the shown ranks), empty without points
 *
 * Null (left as written) for an unknown leaderboard or key.
 */
object LeaderboardPlaceholders {

    /**
     * @param rankOf a player's own rank on a board (board id, player), also below the
     *               shown ranks; null when they have none (no points yet, or not read yet)
     */
    @JvmStatic
    fun value(
        key: String,
        id: String,
        defs: Function<String, Leaderboard?>,
        boards: Function<String, Board>,
        rankOf: BiFunction<String, UUID, Int?>,
        viewer: UUID?,
    ): String? {
        val colon = id.indexOf(':')
        val boardId = if (colon < 0) id else id.substring(0, colon)
        val def = defs.apply(boardId) ?: return null
        val board = boards.apply(boardId)
        return when (key) {
            "name", "uuid", "value" -> {
                val e = (if (colon < 0) null else board.entry(rank(id.substring(colon + 1)))) ?: return ""
                when (key) {
                    "name" -> e.name
                    "uuid" -> e.uuid.toString()
                    else -> LeaderboardLines.value(def, e.value)
                }
            }
            "lines" -> LeaderboardLines.lines(def, board)
            "locked" -> board.locked.toString()
            "rank" -> {
                if (viewer == null) return ""
                val own = rankOf.apply(boardId, viewer)
                if (own != null && own > 0) return own.toString()
                board.entries.firstOrNull { it.uuid == viewer }?.rank?.toString() ?: ""
            }
            else -> null
        }
    }

    /** The rank written in a token; 0 (no rank) when it isn't a number. */
    private fun rank(text: String): Int =
        try {
            Integer.parseInt(text)
        } catch (e: NumberFormatException) {
            0
        }
}
