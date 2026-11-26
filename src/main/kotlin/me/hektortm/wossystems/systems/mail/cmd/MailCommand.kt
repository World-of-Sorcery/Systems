package me.hektortm.wossystems.systems.mail.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.mail.MailClient
import me.hektortm.wossystems.systems.mail.MailService
import me.hektortm.wossystems.systems.mail.cmd.sub.Send
import me.hektortm.wossystems.systems.mail.cmd.sub.View
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player
import java.util.Locale

/**
 * `/mail` (alias `/mailbox`): the own mailbox; `/mail send <player>` a package;
 * `/mail send <player|@p|online|all> <preset>` a preset (staff, and content: it runs as the console);
 * `/mail view <player>` someone's mailbox, read-only; `/mail help`.
 */
class MailCommand(private val service: MailService, client: MailClient) : CommandExecutor, TabCompleter {

    /** `/mail send <player>`: a package from the sender. */
    @JvmRecord
    data class SendPlayer(val player: String)

    /** `/mail send <targets> <preset>`: a preset to a player, everyone online, or everyone. */
    @JvmRecord
    data class SendPreset(val targets: String, val preset: String) {
        companion object {
            /** "online" or "all" (any case): not a player's name. */
            @JvmStatic
            fun everyone(targets: String): Boolean = "online".equals(targets, ignoreCase = true) || "all".equals(targets, ignoreCase = true)
        }
    }

    private val subCommands: MutableMap<String, SubCommand> = LinkedHashMap()

    init {
        subCommands["send"] = Send(service, client)
        subCommands["view"] = View(service, client)
        subCommands["help"] = HelpSubCommand(subCommands.values, "mail")
    }

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (args.isEmpty()) {
            if (sender !is Player) {
                Utils.info(sender, "mail", "error.usage.general")
                return true
            }
            if (PermissionUtil.hasPermission(sender, Permissions.MAIL_USE)) service.open(sender, sender.uniqueId, sender.name, false, 0)
            return true
        }
        val sub = subCommands[args[0].lowercase(Locale.ROOT)]
        if (sub == null) {
            Utils.info(sender, "mail", "error.usage.general")
            return true
        }
        if (!PermissionUtil.hasPermission(sender, sub.permission)) return true
        sub.execute(sender, args.copyOfRange(1, args.size))
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)

    companion object {
        /** The words after "send": one = a package, two = a preset; anything else is wrong (null). */
        @JvmStatic
        fun parseSend(args: Array<String>): Any? =
            when (args.size) {
                1 -> SendPlayer(args[0])
                2 -> SendPreset(args[0], args[1])
                else -> null
            }
    }
}
