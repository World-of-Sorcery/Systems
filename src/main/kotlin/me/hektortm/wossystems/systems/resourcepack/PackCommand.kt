package me.hektortm.wossystems.systems.resourcepack

import me.hektortm.wosCore.Utils
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/**
 * `/pack` (`/resourcepack`): any player gets the current resource pack sent again. The service is
 * looked up when the command runs (commands are registered before it exists).
 */
class PackCommand(private val service: () -> ResourcePackService?) : CommandExecutor {

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (sender !is Player) {
            Utils.error(sender, "resourcepack", "command-players-only")
            return true
        }
        if (service()?.resend(sender.uniqueId) == true) {
            Utils.success(sender, "resourcepack", "command-sent")
        } else {
            Utils.error(sender, "resourcepack", "command-unavailable")
        }
        return true
    }
}
