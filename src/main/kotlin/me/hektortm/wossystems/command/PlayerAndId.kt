package me.hektortm.wossystems.command

import me.hektortm.wossystems.util.IdRules
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer

/**
 * The `<player> <id>` a stat, unlockable or cooldown command starts with. An id with the prefix
 * `global_` belongs to the server, so it may stand alone: `/cooldown give global_boss`.
 *
 * @param player null: the id stood alone
 * @param rest   the arguments after the id
 */
class PlayerAndId private constructor(val player: OfflinePlayer?, val id: String, val rest: List<String>) {

    /** Whose it is, for the answer to the sender. */
    val owner: String?
        get() = if (IdRules.of(id).global) "the server" else player?.name

    companion object {
        /**
         * Reads `args`, or null if something is missing.
         *
         * @param exists whether there is such an id: only then the first word is one, not a player
         */
        fun of(args: Array<String>, exists: (String) -> Boolean): PlayerAndId? =
            when {
                args.isNotEmpty() && IdRules.of(args[0]).global && exists(args[0]) -> PlayerAndId(null, args[0], args.drop(1))
                args.size < 2 -> null
                else -> PlayerAndId(offline(args[0]), args[1], args.drop(2))
            }

        @Suppress("DEPRECATION") // getOfflinePlayer(name): the command names the player
        private fun offline(name: String): OfflinePlayer = Bukkit.getOfflinePlayer(name)

        /** Completes the first word: a player, or a `global_` id of the content type. */
        fun first(type: String): TabArg = TabArg { sender ->
            TabArg.PLAYER.options(sender) + TabCompletion.contentIds(type).filter { IdRules.of(it).global }
        }
    }
}
