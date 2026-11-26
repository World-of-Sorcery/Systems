package me.hektortm.wossystems.command

import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/**
 * One argument of a command, as far as tab completion is concerned: what can be suggested
 * for it. A sub-command lists its arguments in order ([SubCommand.arguments]).
 */
fun interface TabArg {

    /** Everything that can be typed here; [TabCompletion] keeps what fits the typed text. */
    fun options(sender: CommandSender): Collection<String>

    companion object {
        /** Free text (an amount, a nickname): nothing is suggested. */
        @JvmField
        val NONE: TabArg = TabArg { listOf() }

        /** An online player the sender can see. */
        @JvmField
        val PLAYER: TabArg = TabArg { sender ->
            val names = ArrayList<String>()
            for (online in Bukkit.getOnlinePlayers()) {
                if (sender !is Player || sender.canSee(online)) {
                    names.add(online.name)
                }
            }
            names
        }

        /** One of a fixed set of words. */
        @JvmStatic
        fun of(vararg words: String): TabArg {
            val options = listOf(*words)
            return TabArg { options }
        }

        /**
         * The id of a piece of content, by the content type's key ("citems", "guis",
         * "interactions", …): whatever is loaded at that moment.
         */
        @JvmStatic
        fun content(type: String): TabArg = TabArg { TabCompletion.contentIds(type) }
    }
}
