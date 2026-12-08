package me.hektortm.wossystems.systems.cscreens.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.cscreens.CscreenManager
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/cscreen close <player>`: closes whatever screen an online player has open. */
class Close(private val manager: CscreenManager) : SubCommand() {

    override val name: String
        get() = "close"

    override val permission: Permissions
        get() = Permissions.CSCREEN_CLOSE

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER)

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.isEmpty()) {
            Utils.info(sender, "cscreens", "error.usage.close")
            return
        }
        val target = Bukkit.getPlayer(args[0])
        if (target == null) {
            Utils.error(sender, "cscreens", "error.offline", "%player%", args[0])
            return
        }
        manager.close(target)
        if (sender is Player) Utils.info(sender, "cscreens", "closed", "%player%", target.name)
    }
}
