package me.hektortm.wossystems.systems.chat.cmd

import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.chat.cmd.sub.nick.Request
import me.hektortm.wossystems.systems.chat.cmd.sub.nick.Requests
import me.hektortm.wossystems.systems.chat.cmd.sub.nick.Reserve
import me.hektortm.wossystems.systems.chat.cmd.sub.nick.Unreserve
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

/** `/nick requests|request|reserve|unreserve|help`; without a sub-command it shows the help. */
class NicknameCommand : CommandExecutor, TabCompleter {
    private val subCommands: MutableMap<String, SubCommand> = LinkedHashMap()
    private val help: SubCommand

    init {
        subCommands["requests"] = Requests()
        subCommands["request"] = Request()
        subCommands["reserve"] = Reserve()
        subCommands["unreserve"] = Unreserve()
        // The reset line is a request of its own ("/nick request reset"), listed for who may ask it.
        help = HelpSubCommand(subCommands.values, "nicknames", mapOf(Permissions.NICK_RESET to "reset"))
        subCommands["help"] = help
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (args.isEmpty()) {
            help.execute(sender, args)
            return true
        }
        val subCommandName = args[0].lowercase(Locale.ROOT)
        val subCommand = subCommands[subCommandName]
        if (subCommand == null) {
            sender.sendMessage("Unknown subcommand: $subCommandName")
            return true
        }
        if (PermissionUtil.hasPermission(sender, subCommand.permission)) subCommand.execute(sender, args.copyOfRange(1, args.size))
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
