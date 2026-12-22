package me.hektortm.wossystems.action

import java.util.Locale

/**
 * Which commands content may run: `sudo` (as the player) refuses rights, server, punishment and
 * game mode commands; the console refuses operator rights, the server itself and punishments; permission commands
 * are recognised so the console's use of them can be logged. [ActionHandler.mayRun] applies it.
 *
 * Only the command's name counts (without `/` or a `namespace:`), so `shop` or `gui open`
 * aren't caught by `op`; the command behind any `run` (an `execute … run`) is checked too.
 * The API's console has the same rule (api/internal/servers/blacklist.go): keep them in step.
 */
object CommandGuard {
    // Punishments are given by a person, who stands in the player's history as the one who did it.
    private val PUNISHMENTS = listOf("ban", "ban-ip", "pardon", "pardon-ip", "unban", "kick", "mute", "unmute", "warn", "note")

    // TODO: move to config.yml under 'blocked-commands' key for runtime configurability
    // Commands sudo never runs: a player with rights (an op, an admin) clicking the
    // item would otherwise hand them out without knowing.
    private val COMMAND_BLACKLIST = listOf(
        // operator and permissions (as PERMISSION_COMMANDS)
        "op", "deop", "lp", "luckperms", "lpb", "lpv", "perm", "perms", "permission", "permissions", "pex",
        // the server itself
        "stop", "restart", "reload", "rl", "whitelist", "save-off", "function",
        // game modes
        "gamemode", "defaultgamemode", "gmc", "gms", "gma", "gmsp",
        // a report is the player's own word (the console has no /report)
        "report",
    ) + PUNISHMENTS

    // Commands the console never runs for content: whoever may edit a GUI or an
    // interaction would otherwise hold the server. Content may still grant
    // permissions (PERMISSION_COMMANDS), which is logged. "wos" (wos sendall) is the
    // release run's: content must not empty a server. "save-off" / "save-on": an
    // unsaved live loses everything since at a crash, and a "save-on" on staging
    // during a release snapshot breaks the copy (the agent turns saving off for it).
    private val CONSOLE_BLACKLIST = listOf("op", "deop", "stop", "restart", "reload", "rl", "whitelist", "wos", "save-off", "save-on") + PUNISHMENTS
    private val PERMISSION_COMMANDS = listOf("lp", "luckperms", "lpb", "lpv", "perm", "perms", "permission", "permissions", "pex")

    /** Whether `sudo` refuses a command. */
    fun isBlockedCommand(command: String): Boolean = isOneOf(command, COMMAND_BLACKLIST)

    /** Whether a command run by the console is refused: operator rights, the server itself, punishments. */
    fun isBlockedConsoleCommand(command: String): Boolean = isOneOf(command, CONSOLE_BLACKLIST)

    /** Whether the command changes permissions (LuckPerms and the like). */
    fun isPermissionCommand(command: String): Boolean = isOneOf(command, PERMISSION_COMMANDS)

    /**
     * Whether the command word, or the word after any `run` anywhere in the line (quoted or
     * not, so an `execute … run` can't hide one behind a quoted `" run "`), is one of
     * names, each without a leading `/` or a `namespace:`. Words are split at control
     * characters and Unicode spaces. A rare harmless line (`say run op`) is caught too.
     */
    private fun isOneOf(command: String, names: List<String>): Boolean {
        val words = words(command)
        words.removeIf { it == "/" } // a bare "/" is no word: in "/ op x" the command word is "op"
        for (i in words.indices) {
            if (i > 0 && commandName(words[i - 1]) != "run") continue
            if (names.contains(commandName(words[i]))) return true
        }
        return false
    }

    /** A word as a command name: lower case, without one leading `/` or a `namespace:`. */
    private fun commandName(word: String): String {
        var name = word.lowercase(Locale.ROOT)
        if (name.startsWith("/")) name = name.substring(1)
        return name.substring(name.lastIndexOf(':') + 1)
    }

    /** The words of a line, split at control characters and every kind of Unicode space. */
    private fun words(line: String): MutableList<String> {
        val out = ArrayList<String>()
        val word = StringBuilder()
        line.codePoints().forEach { c ->
            if (Character.isISOControl(c) || Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                if (word.isNotEmpty()) {
                    out.add(word.toString())
                    word.setLength(0)
                }
            } else {
                word.appendCodePoint(c)
            }
        }
        if (word.isNotEmpty()) out.add(word.toString())
        return out
    }
}
