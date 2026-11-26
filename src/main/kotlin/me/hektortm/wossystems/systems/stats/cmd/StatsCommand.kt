package me.hektortm.wossystems.systems.stats.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.stats.StatsManager
import me.hektortm.wossystems.systems.stats.cmd.sub.stats.GiveCommand
import me.hektortm.wossystems.systems.stats.cmd.sub.stats.HelpCommand
import me.hektortm.wossystems.systems.stats.cmd.sub.stats.ResetCommand
import me.hektortm.wossystems.systems.stats.cmd.sub.stats.SetCommand
import me.hektortm.wossystems.systems.stats.cmd.sub.stats.TakeCommand
import me.hektortm.wossystems.systems.stats.cmd.sub.stats.ViewCommand
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

class StatsCommand(manager: StatsManager) : CommandExecutor, TabCompleter {

    private val subCommands: MutableMap<String, SubCommand> = HashMap()

    init {
        subCommands["give"] = GiveCommand(manager)
        subCommands["take"] = TakeCommand(manager)
        subCommands["set"] = SetCommand(manager)
        subCommands["reset"] = ResetCommand(manager)
        subCommands["view"] = ViewCommand(manager)
        subCommands["help"] = HelpCommand(this)
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (args.isEmpty()) {
            Utils.info(sender, "stats", "error.usage.general", "%type%", "stats")
            return true
        }

        val subCommand = subCommands[args[0].lowercase(Locale.ROOT)]
        if (subCommand != null) {
            if (!PermissionUtil.hasPermission(sender, subCommand.permission)) return true
            subCommand.execute(sender, args.copyOfRange(1, args.size))
        } else {
            Utils.info(sender, "stats", "error.usage.general", "%type%", "stats")
        }
        return true
    }

    fun statsHelp(sender: CommandSender) {
        if (!PermissionUtil.hasAnyPermission(sender, Permissions.STATS_GIVE, Permissions.STATS_TAKE, Permissions.STATS_SET, Permissions.STATS_RESET, Permissions.STATS_VIEW)) {
            Utils.error(sender, "general", "error.perms")
            return
        }
        Utils.info(sender, "stats", "help.header", "%type%", "Stats")
        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.STATS_GIVE)) Utils.noPrefix(sender, "stats", "help.give", "%type%", "stats")
        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.STATS_TAKE)) Utils.noPrefix(sender, "stats", "help.take", "%type%", "stats")
        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.STATS_SET)) Utils.noPrefix(sender, "stats", "help.set", "%type%", "stats")
        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.STATS_RESET)) Utils.noPrefix(sender, "stats", "help.reset", "%type%", "stats")
        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.STATS_VIEW)) Utils.noPrefix(sender, "stats", "help.view", "%type%", "stats")
        Utils.noPrefix(sender, "stats", "help.help", "%type%", "stats")
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
