package me.hektortm.wossystems.systems.unlockables.cmd

import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.unlockables.cmd.sub.GiveCommand
import me.hektortm.wossystems.systems.unlockables.cmd.sub.HelpCommand
import me.hektortm.wossystems.systems.unlockables.cmd.sub.TakeCommand
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

class UnlockableCommand(hub: DAOHub) : CommandExecutor, TabCompleter {

    private val subCommands: MutableMap<String, SubCommand> = HashMap()

    init {
        register(GiveCommand(hub))
        register(TakeCommand(hub))
        register(HelpCommand())
    }

    private fun register(cmd: SubCommand) {
        subCommands[cmd.name] = cmd
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        val subCommandName = if (args.isEmpty()) "help" else args[0].lowercase(Locale.ROOT)
        val subCommand = subCommands[subCommandName] ?: subCommands.getValue("help")

        if (subCommand.requiresPermission() && !PermissionUtil.hasPermission(sender, subCommand.permission)) return true
        subCommand.execute(sender, if (args.isEmpty()) arrayOf() else args.copyOfRange(1, args.size))
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
