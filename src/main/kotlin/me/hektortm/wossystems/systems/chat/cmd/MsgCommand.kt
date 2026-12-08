package me.hektortm.wossystems.systems.chat.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.chat.MsgService
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/**
 * /msg <player> <message> (also /tell, /w, /whisper): a private message to a player on any server.
 * The console, command blocks and content run as the console send it as "Server".
 */
class MsgCommand(private val msg: MsgService) : CommandExecutor {

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (!PermissionUtil.hasPermission(sender, Permissions.CHAT_MSG)) return true
        if (args.size < 2) {
            Utils.error(sender, "chat", "error.usage-msg")
            return true
        }
        val text = args.copyOfRange(1, args.size).joinToString(" ")
        if (sender is Player) msg.send(sender, args[0], text) else msg.sendFromServer(sender, args[0], text)
        return true
    }
}
