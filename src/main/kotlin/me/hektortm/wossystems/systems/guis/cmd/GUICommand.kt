package me.hektortm.wossystems.systems.guis.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.guis.cmd.sub.Open
import me.hektortm.wossystems.systems.guis.cmd.sub.PlayerView
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

/** `/gui open|playerview|pv|help`. */
class GUICommand(hub: DAOHub) : CommandExecutor, TabCompleter {

    private val subCommands: MutableMap<String, SubCommand> = LinkedHashMap()

    init {
        subCommands["open"] = Open(hub)
        val playerView: SubCommand = PlayerView(hub)
        subCommands["playerview"] = playerView
        subCommands["pv"] = playerView
        subCommands["help"] = HelpSubCommand(subCommands.values, "guis")
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (args.isEmpty()) {
            Utils.info(sender, "guis", "error.usage.general")
            return true
        }

        val subCommand = subCommands[args[0].lowercase(Locale.ROOT)]

        if (subCommand != null) {
            if (!PermissionUtil.hasPermission(sender, subCommand.permission)) return true
            subCommand.execute(sender, args.copyOfRange(1, args.size))
        } else {
            Utils.info(sender, "guis", "error.usage.general")
        }

        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
