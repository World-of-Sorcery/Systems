package me.hektortm.wossystems.systems.dialogs.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.dialogs.cmd.sub.Close
import me.hektortm.wossystems.systems.dialogs.cmd.sub.Trigger
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter

class DialogCommand(hub: DAOHub) : CommandExecutor, TabCompleter {

    private val subCommands = HashMap<String, SubCommand>()

    init {
        subCommands["trigger"] = Trigger(hub)
        subCommands["close"] = Close()
        subCommands["help"] = HelpSubCommand(subCommands.values, "dialogs")
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (args.isEmpty()) {
            Utils.info(sender, "dialogs", "info.usage.dialogs")
            return true
        }

        val subCommand = subCommands[args[0].lowercase()]
        if (subCommand != null) {
            if (!PermissionUtil.hasPermission(sender, subCommand.permission)) return true
            subCommand.execute(sender, args.copyOfRange(1, args.size))
        } else {
            Utils.info(sender, "dialogs", "info.usage.dialogs")
        }
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
