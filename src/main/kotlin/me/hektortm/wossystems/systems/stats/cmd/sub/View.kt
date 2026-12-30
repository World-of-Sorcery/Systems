package me.hektortm.wossystems.systems.stats.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.PlayerAndId
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.stats.StatsManager
import org.bukkit.command.CommandSender

/** `/stats view <player> <id>`: a player's value of one stat, or the server's of a `global_` one (no player needed). */
class View(private val manager: StatsManager) : SubCommand() {

    override val name: String
        get() = "view"

    override val permission: Permissions
        get() = Permissions.STATS_VIEW

    override fun arguments(): List<TabArg> = listOf(PlayerAndId.first("stats"), TabArg.content("stats"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        val target = PlayerAndId.of(args, manager.getStats()::containsKey)
        if (target == null || target.rest.size > 1) {
            Utils.info(sender, "stats", "error.usage.view", "%type%", "stats")
            return
        }

        val id = target.id
        if (!manager.getStats().containsKey(id)) {
            Utils.error(sender, "stats", "error.not-found")
            return
        }
        val value = target.player?.let { manager.getPlayerStat(it.uniqueId, id) } ?: manager.getGlobalStatValue(id)
        Utils.success(sender, "stats", "view", "%player%", target.owner, "%value%", value.toString(), "%id%", id)
    }
}
