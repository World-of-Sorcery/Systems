package me.hektortm.wossystems.systems.cooldowns.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.cooldowns.cmd.sub.Give
import me.hektortm.wossystems.systems.cooldowns.cmd.sub.Help
import me.hektortm.wossystems.systems.cooldowns.cmd.sub.Remove
import me.hektortm.wossystems.systems.cooldowns.cmd.sub.View
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

class CooldownCommand(hub: DAOHub) : CommandExecutor, TabCompleter {

    private val subCommands: MutableMap<String, SubCommand> = HashMap()

    @JvmField
    val permCmds: MutableMap<Permissions, String> = HashMap()

    init {
        subCommands["give"] = Give(hub)
        subCommands["remove"] = Remove(hub)
        subCommands["view"] = View(hub)

        for (subCommand in subCommands.values) {
            permCmds[subCommand.permission!!] = subCommand.name
        }

        subCommands["help"] = Help(this)
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (args.isEmpty()) {
            Utils.info(sender, "cooldowns", "info.usage.general")
            return true
        }

        val subCommand = subCommands[args[0].lowercase(Locale.ROOT)]
        if (subCommand != null) {
            if (!PermissionUtil.hasPermission(sender, subCommand.permission)) return true
            subCommand.execute(sender, args.copyOfRange(1, args.size))
        } else {
            Utils.info(sender, "cooldowns", "info.usage.general")
        }
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
