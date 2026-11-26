package me.hektortm.wossystems.systems.commands

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.systems.commands.model.BasicCommand
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.util.logging.Level

/**
 * Bukkit [CommandExecutor] for dynamically-registered [BasicCommand] entries.
 *
 * Each instance is bound to a single [BasicCommand] record loaded from
 * the API. When the command is executed by an online player, it delegates
 * directly to `InteractionManager.triggerInteraction` using the interaction ID configured in
 * that record.
 *
 * Console senders and other non-player callers receive an error message and
 * the command is silently ignored.
 *
 * @param basicCommand the command definition to execute
 */
class BasicCommandExecutor(private val basicCommand: BasicCommand) : CommandExecutor {
    private val plugin: WoSSystems = WoSSystems.getInstance()

    /**
     * Validates that the sender is an online player, then triggers the
     * interaction linked to this command.
     *
     * @return always `true`
     */
    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (sender !is Player) {
            sender.sendMessage("§cThis command can only be used by players.")
            return true
        }
        plugin.writeLog("[CommandExecutor]", Level.INFO, "Trying to find interaction: " + basicCommand.interaction)
        if (basicCommand.command == null) {
            plugin.writeLog("[CommandExecutor]", Level.INFO, "Command not found.")
            return true
        }
        plugin.interactionManager.triggerInteraction(basicCommand.interaction, sender, null)
        return true
    }
}
