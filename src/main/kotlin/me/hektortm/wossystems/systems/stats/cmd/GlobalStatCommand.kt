package me.hektortm.wossystems.systems.stats.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.stats.StatsManager
import me.hektortm.wossystems.systems.stats.cmd.sub.GlobalViewCommand
import me.hektortm.wossystems.systems.stats.cmd.sub.StatOperation
import me.hektortm.wossystems.util.Operations
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

/** `/globalstats`: staff change and view the realm's global stats. */
class GlobalStatCommand(manager: StatsManager) : CommandExecutor, TabCompleter {

    private val subCommands: MutableMap<String, SubCommand> = LinkedHashMap()

    init {
        for (op in listOf(Operations.GIVE, Operations.TAKE, Operations.SET, Operations.RESET)) {
            val sub = StatOperation(manager, op, global = true)
            subCommands[sub.name] = sub
        }
        subCommands["view"] = GlobalViewCommand(manager)
        subCommands["help"] = HelpSubCommand(subCommands.values, "global_stats")
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (args.isEmpty()) {
            Utils.info(sender, "global_stats", "error.usage.general")
            return true
        }

        val subCommand = subCommands[args[0].lowercase(Locale.ROOT)]
        if (subCommand != null) {
            if (!PermissionUtil.hasPermission(sender, subCommand.permission)) return true
            subCommand.execute(sender, args.copyOfRange(1, args.size))
        } else {
            Utils.info(sender, "global_stats", "error.usage.general")
        }
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
