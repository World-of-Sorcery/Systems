package me.hektortm.wossystems.systems.interactions.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.interactions.cmd.sub.Bind
import me.hektortm.wossystems.systems.interactions.cmd.sub.Info
import me.hektortm.wossystems.systems.interactions.cmd.sub.NPCBind
import me.hektortm.wossystems.systems.interactions.cmd.sub.NPCUnbind
import me.hektortm.wossystems.systems.interactions.cmd.sub.Trigger
import me.hektortm.wossystems.systems.interactions.cmd.sub.Unbind
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

/** `/interaction trigger|bind|unbind|npcbind|npcunbind|info|help`. */
class InteractionCommand(hub: DAOHub) : CommandExecutor, TabCompleter {

    private val subCommands: MutableMap<String, SubCommand> = LinkedHashMap()

    init {
        subCommands["trigger"] = Trigger(hub)
        subCommands["bind"] = Bind(hub)
        subCommands["unbind"] = Unbind(hub)
        subCommands["npcbind"] = NPCBind(hub)
        subCommands["npcunbind"] = NPCUnbind(hub)
        subCommands["info"] = Info(hub)
        subCommands["help"] = HelpSubCommand(subCommands.values, "interactions")
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (args.isEmpty()) {
            Utils.info(sender, "interactions", "info.usage.interaction")
            return true
        }

        val subCommand = subCommands[args[0].lowercase(Locale.ROOT)]

        if (subCommand != null) {
            if (PermissionUtil.hasPermission(sender, subCommand.permission)) {
                subCommand.execute(sender, args.copyOfRange(1, args.size))
            } else {
                return true
            }
        } else {
            Utils.info(sender, "interactions", "info.usage.interaction")
        }

        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
