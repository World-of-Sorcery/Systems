package me.hektortm.wossystems.systems.linking

import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.systems.linking.sub.Website
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter

class LinkCommand : CommandExecutor, TabCompleter {

    private val subcommands = HashMap<String, SubCommand>()

    init {
        subcommands["website"] = Website()
    }

    override fun onCommand(commandSender: CommandSender, command: Command, s: String, strings: Array<String>): Boolean {
        if (strings.isEmpty()) {
            commandSender.sendMessage("Usage: /link <subcommand>")
            return true
        }

        val subCommandName = strings[0].lowercase()
        val subCommand = subcommands[subCommandName]
        if (subCommand != null) {
            subCommand.execute(commandSender, strings.copyOfRange(1, strings.size))
        } else {
            commandSender.sendMessage("Unknown subcommand: $subCommandName")
            commandSender.sendMessage("Available subcommands: " + subcommands.keys.joinToString(", "))
        }
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subcommands, sender, args)
}
