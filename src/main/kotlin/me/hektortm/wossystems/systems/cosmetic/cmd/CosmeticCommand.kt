package me.hektortm.wossystems.systems.cosmetic.cmd

import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.cosmetic.CosmeticManager
import me.hektortm.wossystems.systems.cosmetic.cmd.sub.GrantCosmetic
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player
import java.util.Locale

/**
 * `/cosmetic`: a player with no (allowed) sub-command gets the menu; staff give, take
 * and set cosmetics.
 */
class CosmeticCommand(private val manager: CosmeticManager, hub: DAOHub) : CommandExecutor, TabCompleter {
    private val subCommands: MutableMap<String, SubCommand> = LinkedHashMap()

    init {
        for (op in GrantCosmetic.Op.entries) subCommands[op.word] = GrantCosmetic(hub, op)
        subCommands["help"] = HelpSubCommand(subCommands.values, "cosmetics")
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

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
