package me.hektortm.wossystems.systems.citems.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter

class CremoveCommand(private val hub: DAOHub) : CommandExecutor, TabCompleter {

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (!PermissionUtil.hasPermission(sender, Permissions.CITEM_REMOVE)) return true

        if (args.size < 2 || args.size > 3) {
            Utils.info(sender, "citems", "info.usage.cremove")
            return true
        }

        val t = Bukkit.getPlayer(args[0])

        if (t == null) {
            Utils.error(sender, "general", "error.online")
            return true
        }

        val id = args[1]
        var amount = 1

        if (args.size == 3) {
            try {
                amount = args[2].toInt()
            } catch (e: NumberFormatException) {
                Utils.info(sender, "citems", "info.usage.cremove")
                return true
            }
        }

        if (hub.citemDAO.getCitem(id) == null) {
            Utils.error(sender, "citems", "error.not-found")
            return true
        }

        // By id, not by comparing stacks: an item on another lore page (or with its placeholders filled in) differs from the stored one.
        val removed = WoSSystems.getInstance().citemManager.removeCitem(t, id, amount)
        Utils.success(sender, "citems", "removed",
            "%amount%", removed.toString(),
            "%id%", id, "%player%", t.name)

        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(ARGUMENTS, sender, args)

    private companion object {
        val ARGUMENTS: List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("citems"), TabArg.NONE)
    }
}
