package me.hektortm.wossystems.systems.chat.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.chat.MsgService
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** /r <message> (also /reply): answers the last player you messaged or got a message from. */
class ReplyCommand(private val msg: MsgService) : CommandExecutor {

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (!PermissionUtil.isPlayer(sender) || !PermissionUtil.hasPermission(sender, Permissions.CHAT_MSG)) return true
        if (args.isEmpty()) {
            Utils.error(sender, "chat", "error.usage-reply")
            return true
        }
        msg.reply(sender as Player, args.joinToString(" "))
        return true
    }
}
