package me.hektortm.wossystems.systems.citems.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.citems.cmd.sub.Give
import me.hektortm.wossystems.systems.citems.cmd.sub.Info
import me.hektortm.wossystems.systems.citems.cmd.sub.Remove
import me.hektortm.wossystems.systems.citems.cmd.sub.Value
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

class CitemCommand(hub: DAOHub) : CommandExecutor, TabCompleter {

    private val subCommands: MutableMap<String, SubCommand> = LinkedHashMap()

    init {
        subCommands["info"] = Info()
        subCommands["give"] = Give(WoSSystems.getInstance().citemManager, "give")
        subCommands["remove"] = Remove(hub, "remove")
        subCommands["value"] = Value(hub, WoSSystems.getInstance().citemManager)
        subCommands["help"] = HelpSubCommand(subCommands.values, "citems")
    }

    // /citem -> rename <-

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (args.isEmpty()) {
            Utils.info(sender, "citems", "info.usage.citem")
            return true
        }

        val subCommandName = args[0].lowercase(Locale.ROOT)
        val subCommand = subCommands[subCommandName]

        if (subCommand != null) {
            if (!PermissionUtil.hasPermission(sender, subCommand.permission)) return true
            subCommand.execute(sender, args.copyOfRange(1, args.size))
        } else {
            Utils.info(sender, "citems", "info.usage.citem")
        }

        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
