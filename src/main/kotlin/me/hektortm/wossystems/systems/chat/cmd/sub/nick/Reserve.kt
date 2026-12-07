package me.hektortm.wossystems.systems.chat.cmd.sub.nick

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.chat.NicknameManager
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin

/** `/nick reserve [nickname]`: shows or sets the sender's one reserved nickname. */
class Reserve : SubCommand() {
    private val manager: NicknameManager = JavaPlugin.getPlugin(WoSSystems::class.java).nickManager

    override val name: String
        get() = "reserve"

    override val permission: Permissions
        get() = Permissions.NICK_RESERVE

    override fun execute(sender: CommandSender, args: Array<String>) {
        val p = sender as Player
        val uuid = p.uniqueId
        if (args.isEmpty()) {
            val reserved = manager.getPlayersReservedNick(uuid)
            if (reserved != null) Utils.successMsg1Value(p, "nicknames", "nick.reserved-currently", "%nick%", reserved)
            else Utils.error(p, "nicknames", "error.no-reserved")
        } else if (args.size == 1) {
            val nick = args[0]
            if (manager.getPlayersReservedNick(uuid) != null) {
                Utils.error(p, "nicknames", "error.reserved-limit")
                return
            }
            manager.reserveNickname(uuid, nick)
            Utils.successMsg1Value(p, "nicknames", "nick.reserved", "%nick%", nick)
        }
    }
}
