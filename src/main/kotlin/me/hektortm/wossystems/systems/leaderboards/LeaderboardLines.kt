package me.hektortm.wossystems.systems.leaderboards

import me.hektortm.wossystems.systems.leaderboards.model.Leaderboard
import me.hektortm.wossystems.text.TimeFormat

/** The text of a leaderboard: its value format, and its lines for `{leaderboard.lines:<id>}`. */
object LeaderboardLines {

    /** A value as the board shows it: a time for a timer board, a number for a stat board. */
    @JvmStatic
    fun value(def: Leaderboard, value: Long): String = if (def.isTimer) TimeFormat.millis(value) else value.toString()

    /** `size` lines joined with new lines: an entry's from the line format, a free rank's from the empty line. */
    @JvmStatic
    fun lines(def: Leaderboard, board: Board): String {
        val out = ArrayList<String>(def.size)
        for (rank in 1..def.size) {
            val e = board.entry(rank)
            val rankText = rank.toString()
            out.add(
                if (e == null) {
                    def.emptyLine!!.replace("%rank%", rankText)
                } else {
                    def.lineFormat!!.replace("%rank%", rankText).replace("%name%", e.name!!).replace("%value%", value(def, e.value))
                },
            )
        }
        return out.joinToString("\n")
    }
}
