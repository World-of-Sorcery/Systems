package me.hektortm.wossystems.systems.chat.cmd.sub.nick

import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.chat.NicknameManager
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/nick requests`: the menu of pending requests (staff). */
class Requests : SubCommand() {
    private val manager: NicknameManager = WoSSystems.getPlugin(WoSSystems::class.java).nickManager

    override val name: String
        get() = "requests"

    override val permission: Permissions
        get() = Permissions.NICK_REQUEST_VIEW

    override fun execute(sender: CommandSender, args: Array<String>) {
        manager.openRequestMenu(sender as Player)
    }
}
