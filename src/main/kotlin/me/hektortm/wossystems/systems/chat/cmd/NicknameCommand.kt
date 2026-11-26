package me.hektortm.wossystems.systems.chat.cmd

import me.hektortm.wossystems.command.HelpUtil
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.chat.cmd.sub.nick.Help
import me.hektortm.wossystems.systems.chat.cmd.sub.nick.Request
import me.hektortm.wossystems.systems.chat.cmd.sub.nick.Requests
import me.hektortm.wossystems.systems.chat.cmd.sub.nick.Reserve
import me.hektortm.wossystems.systems.chat.cmd.sub.nick.Unreserve
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

/** `/nick requests|request|reserve|unreserve|help`. */
class NicknameCommand : CommandExecutor, TabCompleter {
    private val subCommands: MutableMap<String, SubCommand> = HashMap()

    @JvmField
    val permCmds: MutableMap<Permissions, String> = HashMap()

    init {
        subCommands["requests"] = Requests()
        subCommands["request"] = Request()
        subCommands["reserve"] = Reserve()
        subCommands["unreserve"] = Unreserve()
        for (subCommand in subCommands.values) permCmds[subCommand.permission!!] = subCommand.name
        permCmds[Permissions.NICK_RESET] = "reset"
        subCommands["help"] = Help(this)
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (args.isEmpty()) {
            HelpUtil.sendHelp(permCmds, sender, "nicknames")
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
