package me.hektortm.wossystems.systems.cscreens.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.cscreens.CscreenManager
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/cscreen open <player> <id>`: shows a custom screen to an online player. */
class Open(private val manager: CscreenManager) : SubCommand() {

    override val name: String
        get() = "open"

    override val permission: Permissions
        get() = Permissions.CSCREEN_OPEN

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("cscreens"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 2) {
            Utils.info(sender, "cscreens", "error.usage.open")
            return
        }
        val target = Bukkit.getPlayer(args[0])
        if (target == null) {
            Utils.error(sender, "cscreens", "error.offline", "%player%", args[0])
            return
        }
        if (!manager.open(target, args[1])) {
            Utils.error(sender, "cscreens", "error.unknown", "%id%", args[1])
            return
        }
        // A screen opened by content (a GUI, an interaction) runs as the console: no chat line for every open.
        if (sender is Player) Utils.info(sender, "cscreens", "opened", "%id%", args[1], "%player%", target.name)
    }
}
