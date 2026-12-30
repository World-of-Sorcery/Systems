package me.hektortm.wossystems.action

import me.hektortm.wossystems.util.IdRules
import java.util.Locale
import java.util.function.Function
import java.util.regex.Pattern

/** Reading action lines, without a server: the keyword's argument and the structured actions. */
object ActionLines {

    /** A `leaderboard` action: lock, unlock, reset or end a board (the realm's, not the player's). */
    data class LeaderboardAction(val verb: String, val id: String)

    /** A `timer` action: start, stop or cancel the acting player's timer. */
    data class TimerAction(val verb: String, val id: String)

    /** A `cooldown` action: start (give) or remove the cooldown, everywhere or only at this binding (local). */
    data class CooldownAction(val give: Boolean, val id: String, val local: Boolean)

    /** A leaderboard token that names a player: `{leaderboard.name|uuid:<id>:<rank>}`. */
    private val LEADERBOARD_TARGET: Pattern = Pattern.compile("\\{leaderboard\\.(?:name|uuid):[A-Za-z0-9_.:/-]+}")
    private val WAIT_TIME: Pattern = Pattern.compile("(\\d+(?:\\.\\d+)?)(ms|s|t)?")
    private val WHITESPACE = Regex("\\s+")

    /** Java's `split("\\s+")`: trailing empty parts dropped (the action lines' length checks rely on it). */
    fun words(s: String): List<String> = s.split(WHITESPACE).dropLastWhile { it.isEmpty() }

    /** What follows the action's keyword (`"send_message &aHi"` → `"&aHi"`). */
    fun argument(cmd: String, keyword: String): String =
        if (cmd.length > keyword.length) cmd.substring(keyword.length).trimStart { Character.isWhitespace(it) } else ""

    /**
     * Whether `written` names a player through a leaderboard rank that
     * `resolve` fills in as empty (nobody holds it). Such an action is skipped.
     */
    fun hasEmptyLeaderboardTarget(written: String, resolve: Function<String, String?>): Boolean {
        if (!written.contains("{leaderboard.")) return false
        val m = LEADERBOARD_TARGET.matcher(written)
        while (m.find()) {
            val value = resolve.apply(m.group())
            if (value != null && value.isBlank()) return true
        }
        return false
    }

    /** `leaderboard lock|unlock|reset|end <id>` as an action, or null if it isn't one. */
    fun leaderboardAction(cmd: String): LeaderboardAction? {
        val parts = words(cmd.trim { it <= ' ' })
        if (parts.size < 3 || parts[0] != "leaderboard") return null
        val verb = parts[1].lowercase(Locale.ROOT)
        if (verb !in setOf("lock", "unlock", "reset", "end")) return null
        return LeaderboardAction(verb, parts[2])
    }

    /**
     * `timer start|stop|cancel @p <id>` as an action, or null if it isn't
     * one. The player word is ignored: it is always the acting player.
     */
    fun timerAction(cmd: String): TimerAction? {
        val parts = words(cmd.trim { it <= ' ' })
        if (parts.size < 4 || parts[0] != "timer") return null
        val verb = parts[1].lowercase(Locale.ROOT)
        if (verb != "start" && verb != "stop" && verb != "cancel") return null
        return TimerAction(verb, parts[3])
    }

    /**
     * `cooldown give|remove @p <id> [%local%]` as an action, or null if
     * it isn't one. The player word is ignored: it is always the acting player. A
     * `global_` cooldown is the server's, so it may be left out: `cooldown give global_boss`.
     */
    fun cooldownAction(cmd: String): CooldownAction? {
        val parts = words(cmd.trim { it <= ' ' })
        if (parts.size < 3 || parts[0] != "cooldown") return null
        val give = parts[1].equals("give", ignoreCase = true)
        if (!give && !parts[1].equals("remove", ignoreCase = true)) return null
        val alone = IdRules.of(parts[2]).global && (parts.size == 3 || isLocal(parts[3]))
        val id = parts.getOrNull(if (alone) 2 else 3) ?: return null
        return CooldownAction(give, id, parts.getOrNull(if (alone) 3 else 4)?.let(::isLocal) == true)
    }

    private fun isLocal(word: String): Boolean = word.equals("%local%", ignoreCase = true)

    /**
     * The loot table id of `loottable trigger @p <id>` for the acting player ([playerName] or `@p`),
     * lower case as `/loottable trigger` takes it; null for any other line (another player's roll
     * stays a console command).
     */
    fun loottableTrigger(cmd: String, playerName: String): String? {
        val parts = words(cmd.trim { it <= ' ' })
        if (parts.size < 4 || parts[0] != "loottable" || !parts[1].equals("trigger", ignoreCase = true)) return null
        if (parts[2] != "@p" && !parts[2].equals(playerName, ignoreCase = true)) return null
        return parts[3].lowercase(Locale.ROOT)
    }

    /**
     * How long a `wait` action waits, in ticks (20 a second): `wait
     * 500ms`, `wait 2s`, `wait 40t`; a bare number is milliseconds.
     * At least one tick. 0 if the time can't be read, -1 if the action isn't a wait.
     */
    fun waitTicks(cmd: String): Long {
        if (cmd != "wait" && !cmd.startsWith("wait ")) return -1
        val time = WAIT_TIME.matcher(argument(cmd, "wait").trim { it <= ' ' }.lowercase(Locale.ROOT))
        if (!time.matches()) return 0
        val amount = java.lang.Double.parseDouble(time.group(1))
        val ticks = when (time.group(2) ?: "ms") {
            "s" -> amount * 20
            "t" -> amount
            else -> amount / 50
        }
        return if (amount <= 0) 0 else maxOf(1L, Math.round(ticks))
    }
}
