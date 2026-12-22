package me.hektortm.wossystems.systems.chat.cmd.sub.nick

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.chat.NicknameManager
import org.bukkit.OfflinePlayer
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin

/** `/nick request <nickname|reset>`: asks staff for a nickname (or to clear it). */
class Request : SubCommand() {
    private val plugin = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val manager: NicknameManager = plugin.nickManager

    override val name: String
        get() = "request"

    override val permission: Permissions
        get() = Permissions.NICK_REQUEST_SEND

    override fun execute(sender: CommandSender, args: Array<String>) {
        val muted = (sender as? Player)?.let { plugin.moderation?.mutedNotice(it) }
        if (muted != null) {
            sender.sendMessage(muted)
            return
        }
        val p = sender as OfflinePlayer
        val nick = args[0]
        if (sender is Player && plugin.chatFilter?.refuses(sender, nick) == true) {
            Utils.error(sender, "moderation", "error.nickname")
            return
        }
        manager.requestNicknameChange(p, nick)
        Utils.successMsg(sender, "nicknames", if (nick == "reset") "nick.request-reset-sent" else "nick.request-sent")
    }
}
