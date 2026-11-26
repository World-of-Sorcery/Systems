package me.hektortm.wossystems.systems.cosmetic.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.cosmetic.CosmeticManager
import me.hektortm.wossystems.systems.cosmetic.cmd.sub.Give
import me.hektortm.wossystems.systems.cosmetic.cmd.sub.Help
import me.hektortm.wossystems.systems.cosmetic.cmd.sub.Set
import me.hektortm.wossystems.systems.cosmetic.cmd.sub.Take
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player
import java.util.Locale

class CosmeticCommand(private val manager: CosmeticManager, hub: DAOHub) : CommandExecutor, TabCompleter {
    private val subCommands: MutableMap<String, SubCommand> = HashMap()

    init {
        subCommands["give"] = Give(hub)
        subCommands["take"] = Take(hub)
        subCommands["help"] = Help(this)
        subCommands["set"] = Set(hub)
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (sender !is Player) {
            subCommands[args[0].lowercase(Locale.ROOT)]!!.execute(sender, args.copyOfRange(1, args.size))
            return true
        }

        if (args.isEmpty()) {
            manager.open(sender)
            return true
        }
        val subCommand = subCommands[args[0].lowercase(Locale.ROOT)]
        if (subCommand == null || subCommand.name != "help" && !PermissionUtil.hasPermissionNoMsg(sender, subCommand.permission)) {
            manager.open(sender)
            return true
        }
        subCommand.execute(sender, args.copyOfRange(1, args.size))
        return true
    }

    fun cosmeticHelp(s: CommandSender) {
        if (!PermissionUtil.hasAnyPermission(s, Permissions.COSMETIC_GIVE, Permissions.COSMETIC_TAKE, Permissions.COSMETIC_SET)) {
            Utils.error(s, "general", "error.perms")
            return
        }
        Utils.info(s, "cosmetics", "help.header")

        if (PermissionUtil.hasPermissionNoMsg(s, Permissions.COSMETIC_GIVE)) Utils.noPrefix(s, "cosmetics", "help.give")
        if (PermissionUtil.hasPermissionNoMsg(s, Permissions.COSMETIC_TAKE)) Utils.noPrefix(s, "cosmetics", "help.take")
        if (PermissionUtil.hasPermissionNoMsg(s, Permissions.COSMETIC_SET)) Utils.noPrefix(s, "cosmetics", "help.set")

        Utils.noPrefix(s, "cosmetics", "help.help")
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
