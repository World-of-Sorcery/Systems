package me.hektortm.wossystems.systems.debug

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/wosdebug`: switches debug mode on or off for the staff member running it. */
class DebugCommand(private val debug: DebugMode) : CommandExecutor {

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (!PermissionUtil.isPlayer(sender)) return true
        if (!PermissionUtil.hasPermission(sender, Permissions.DEBUG_USE)) return true
        Utils.info(sender, "debug", if (debug.toggle(sender as Player)) "enabled" else "disabled")
        return true
    }
}
