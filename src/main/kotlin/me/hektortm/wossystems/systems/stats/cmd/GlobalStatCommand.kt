package me.hektortm.wossystems.systems.stats.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.stats.StatsManager
import me.hektortm.wossystems.systems.stats.cmd.sub.globalstats.GlobalGiveCommand
import me.hektortm.wossystems.systems.stats.cmd.sub.globalstats.GlobalHelpCommand
import me.hektortm.wossystems.systems.stats.cmd.sub.globalstats.GlobalResetCommand
import me.hektortm.wossystems.systems.stats.cmd.sub.globalstats.GlobalSetCommand
import me.hektortm.wossystems.systems.stats.cmd.sub.globalstats.GlobalTakeCommand
import me.hektortm.wossystems.systems.stats.cmd.sub.globalstats.GlobalViewCommand
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

class GlobalStatCommand(manager: StatsManager) : CommandExecutor, TabCompleter {

    private val subCommands: MutableMap<String, SubCommand> = HashMap()

    @JvmField
    val permCmds: MutableMap<Permissions?, String> = HashMap()

    init {
        subCommands["give"] = GlobalGiveCommand(manager)
        subCommands["take"] = GlobalTakeCommand(manager)
        subCommands["set"] = GlobalSetCommand(manager)
        subCommands["reset"] = GlobalResetCommand(manager)
        subCommands["view"] = GlobalViewCommand(manager)
        subCommands["help"] = GlobalHelpCommand(this)

        for (subCommand in subCommands.values) {
            permCmds[subCommand.permission] = subCommand.name
        }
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

    fun globalStatsHelp(sender: CommandSender) {
        if (!PermissionUtil.hasAnyPermission(
                sender, Permissions.STATS_GLOBAL_GIVE, Permissions.STATS_GLOBAL_TAKE, Permissions.STATS_GLOBAL_SET,
                Permissions.STATS_GLOBAL_RESET, Permissions.STATS_GLOBAL_VIEW,
            )
        ) {
            Utils.error(sender, "general", "error.perms")
            return
        }
        Utils.info(sender, "global_stats", "help.header")
        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.STATS_GLOBAL_GIVE)) Utils.noPrefix(sender, "global_stats", "help.give")
        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.STATS_GLOBAL_TAKE)) Utils.noPrefix(sender, "global_stats", "help.take")
        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.STATS_GLOBAL_SET)) Utils.noPrefix(sender, "global_stats", "help.set")
        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.STATS_GLOBAL_RESET)) Utils.noPrefix(sender, "global_stats", "help.reset")
        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.STATS_GLOBAL_VIEW)) Utils.noPrefix(sender, "global_stats", "help.view")
        Utils.noPrefix(sender, "global_stats", "help.help")
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
