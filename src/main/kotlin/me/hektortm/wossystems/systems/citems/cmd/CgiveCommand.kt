package me.hektortm.wossystems.systems.citems.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.citems.CitemManager
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter

class CgiveCommand(private val citemManager: CitemManager) : CommandExecutor, TabCompleter {

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (!PermissionUtil.hasPermission(sender, Permissions.CITEM_GIVE)) return true

        if (args.size < 2 || args.size > 3) {
            Utils.info(sender, "citems", "info.usage.cgive")
            return true
        }

        val t = Bukkit.getPlayer(args[0])
        val id = args[1]
        var amount = 1

        if (args.size == 3) {
            try {
                amount = args[2].toInt()
            } catch (e: NumberFormatException) {
                Utils.info(sender, "citems", "info.usage.cgive")
                return true
            }
        }

        citemManager.giveCitem(sender, t, id, amount)
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(ARGUMENTS, sender, args)

    private companion object {
        val ARGUMENTS: List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("citems"), TabArg.NONE)
    }
}
