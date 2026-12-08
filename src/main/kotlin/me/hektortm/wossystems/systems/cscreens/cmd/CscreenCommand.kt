package me.hektortm.wossystems.systems.cscreens.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.cscreens.CscreenManager
import me.hektortm.wossystems.systems.cscreens.cmd.sub.Close
import me.hektortm.wossystems.systems.cscreens.cmd.sub.Open
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

/** `/cscreen open|close|help`: custom screens (built in the portal) for players. */
class CscreenCommand(manager: CscreenManager) : CommandExecutor, TabCompleter {
    private val subCommands: MutableMap<String, SubCommand> = LinkedHashMap()

    init {
        subCommands["open"] = Open(manager)
        subCommands["close"] = Close(manager)
        subCommands["help"] = HelpSubCommand(subCommands.values, "cscreens")
    }

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        val subCommand = if (args.isEmpty()) null else subCommands[args[0].lowercase(Locale.ROOT)]
        if (subCommand == null) {
            Utils.info(sender, "cscreens", "error.usage.general")
            return true
        }
        if (!PermissionUtil.hasPermission(sender, subCommand.permission)) return true
        subCommand.execute(sender, args.copyOfRange(1, args.size))
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
