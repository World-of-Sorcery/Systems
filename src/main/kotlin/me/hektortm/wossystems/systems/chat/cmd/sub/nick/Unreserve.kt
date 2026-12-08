package me.hektortm.wossystems.systems.chat.cmd.sub.nick

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.chat.NicknameManager
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin

/** `/nick unreserve`: drops the sender's reserved nickname. */
class Unreserve : SubCommand() {
    private val manager: NicknameManager = JavaPlugin.getPlugin(WoSSystems::class.java).nickManager

    override val name: String
        get() = "unreserve"

    override val permission: Permissions
        get() = Permissions.NICK_UNRESERVE

    override fun execute(sender: CommandSender, args: Array<String>) {
        val p = sender as Player
        val nick = manager.getPlayersReservedNick(p.uniqueId)
        manager.unreserveNickname(p.uniqueId)
        p.sendMessage("Unreserved nickname: $nick")
    }
}
