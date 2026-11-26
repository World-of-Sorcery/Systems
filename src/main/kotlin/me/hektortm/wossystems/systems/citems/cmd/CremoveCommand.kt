package me.hektortm.wossystems.systems.citems.cmd

import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.citems.cmd.sub.Remove
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter

/** `/cremove <player> <id> [amount]`: the same as `/citem remove`, with its own usage text. */
class CremoveCommand(hub: DAOHub) : CommandExecutor, TabCompleter {

    private val remove = Remove(hub, "cremove")

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (PermissionUtil.hasPermission(sender, remove.permission)) remove.execute(sender, args)
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(remove.arguments(), sender, args)
}
