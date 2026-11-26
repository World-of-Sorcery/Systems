package me.hektortm.wossystems.systems.stats.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.stats.StatsManager
import org.bukkit.command.CommandSender

/** `/globalstats view <id>`: the realm's value of one global stat. */
class GlobalViewCommand(private val manager: StatsManager) : SubCommand() {

    override val name: String
        get() = "view"

    /** The node of `/stats view`, as before (not `STATS_GLOBAL_VIEW`). */
    override val permission: Permissions
        get() = Permissions.STATS_VIEW

    override fun arguments(): List<TabArg> = listOf(TabArg.content("globalstats"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.isEmpty() || args.size > 2) {
            Utils.info(sender, "global_stats", "error.usage.view")
            return
        }

        val id = args[0]
        if (!manager.getGlobalStats().containsKey(id)) {
            Utils.error(sender, "global_stats", "error.not-found")
            return
        }
        val value = manager.getGlobalStatValue(id)
        Utils.success(sender, "global_stats", "view", "%value%", value.toString(), "%id%", id)
    }
}
