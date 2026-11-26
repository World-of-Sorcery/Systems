package me.hektortm.wossystems.systems.stats.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.stats.StatsManager
import me.hektortm.wossystems.util.Operations
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.util.Locale

/**
 * `give|take|set|reset` of `/stats <player> <id> [amount]` and of `/globalstats <id> [amount]`:
 * one class for the eight, driven by [Operations] and `global`. The amount is a whole number,
 * 0 or more (reset has none); the stat id is matched in lower case. A player sender is told
 * the result.
 */
class StatOperation(private val manager: StatsManager, private val op: Operations, private val global: Boolean) : SubCommand() {

    private val lang = if (global) "global_stats" else "stats"
    private val word = WORDS.getValue(op)

    override val name: String
        get() = word

    override val permission: Permissions
        get() = when (op) {
            Operations.GIVE -> if (global) Permissions.STATS_GLOBAL_GIVE else Permissions.STATS_GIVE
            Operations.TAKE -> if (global) Permissions.STATS_GLOBAL_TAKE else Permissions.STATS_TAKE
            Operations.SET -> if (global) Permissions.STATS_GLOBAL_SET else Permissions.STATS_SET
            Operations.RESET -> if (global) Permissions.STATS_GLOBAL_RESET else Permissions.STATS_RESET
        }

    override fun arguments(): List<TabArg> {
        val args = ArrayList<TabArg>()
        if (!global) args.add(TabArg.PLAYER)
        args.add(TabArg.content(if (global) "globalstats" else "stats"))
        if (op != Operations.RESET) args.add(TabArg.NONE)
        return args
    }

    @Suppress("DEPRECATION") // getOfflinePlayer(name), as before
    override fun execute(sender: CommandSender, args: Array<String>) {
        if (!argumentCountFits(args.size)) {
            usage(sender)
            return
        }
        val first = if (global) 0 else 1 // where the stat id is
        val player = if (global) null else Bukkit.getOfflinePlayer(args[0])
        val id = args[first].lowercase(Locale.ROOT)

        val known = if (global) manager.getGlobalStats().containsKey(id) else manager.getStats().containsKey(id)
        if (!known) {
            Utils.error(sender, lang, "error.not-found")
            return
        }

        var amount = 0L
        if (op != Operations.RESET) {
            val typed = args[first + 1].toLongOrNull()
            if (typed == null || typed < 0) {
                Utils.error(sender, lang, "error.invalid-amount")
                return
            }
            amount = typed
        }

        if (player == null) manager.modifyGlobalStat(id, amount, op) else manager.modifyStat(player.uniqueId, id, amount, op)
        if (sender !is Player) return

        val values = ArrayList<String?>()
        if (player != null) values.addAll(listOf("%player%", player.name))
        values.addAll(listOf("%stat%", id))
        if (op != Operations.RESET) values.addAll(listOf("%amount%", amount.toString()))
        Utils.success(sender, lang, word, *values.toTypedArray())
    }

    /** Player stats: exactly player, id and amount (reset: no amount). Global: id and amount; reset takes 1 or 2. */
    private fun argumentCountFits(count: Int): Boolean =
        when {
            global && op == Operations.RESET -> count in 1..2
            global -> count == 2
            op == Operations.RESET -> count == 2
            else -> count == 3
        }

    private fun usage(sender: CommandSender) {
        if (global) Utils.info(sender, lang, "error.usage.$word") else Utils.info(sender, lang, "error.usage.$word", "%type%", "stats")
    }

    private companion object {
        val WORDS = mapOf(Operations.GIVE to "give", Operations.TAKE to "take", Operations.SET to "set", Operations.RESET to "reset")
    }
}
