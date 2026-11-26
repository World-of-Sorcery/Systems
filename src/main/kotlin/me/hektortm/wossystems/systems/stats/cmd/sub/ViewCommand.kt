package me.hektortm.wossystems.systems.stats.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.stats.StatsManager
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender

/** `/stats view <player> <id>`: a player's value of one stat. */
class ViewCommand(private val manager: StatsManager) : SubCommand() {

    override val name: String
        get() = "view"

    override val permission: Permissions
        get() = Permissions.STATS_VIEW

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("stats"))

    @Suppress("DEPRECATION") // getOfflinePlayer(name), as before
    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 2 || args.size > 3) {
            Utils.info(sender, "stats", "error.usage.view", "%type%", "stats")
            return
        }

        val p = Bukkit.getOfflinePlayer(args[0])
        val id = args[1]
        if (!manager.getStats().containsKey(id)) {
            Utils.error(sender, "stats", "error.not-found")
            return
        }
        val value = manager.getPlayerStat(p.uniqueId, id)
        Utils.success(sender, "stats", "view", "%player%", p.name, "%value%", value.toString(), "%id%", id)
    }
}
