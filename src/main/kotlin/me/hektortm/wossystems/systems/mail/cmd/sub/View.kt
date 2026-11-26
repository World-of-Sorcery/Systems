package me.hektortm.wossystems.systems.mail.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.mail.MailClient
import me.hektortm.wossystems.systems.mail.MailService
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/** `/mail view <player>`: someone's mailbox, read-only (nothing is marked read, claimed or deleted). */
class View(private val service: MailService, private val client: MailClient) : SubCommand() {

    override val name: String
        get() = "view"

    override val permission: Permissions
        get() = Permissions.MAIL_ADMIN_VIEW

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER)

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (sender !is Player || args.size != 1) {
            Utils.info(sender, "mail", "error.usage.view")
            return
        }
        val name = args[0]
        val online = Bukkit.getPlayerExact(name)
        if (online != null) {
            service.open(sender, online.uniqueId, online.name, true, 0)
            return
        }
        client.uuidOf(name).whenComplete { uuid, err ->
            Bukkit.getScheduler().runTask(WoSSystems.getInstance(), Runnable {
                if (err != null) Utils.error(sender, "mail", "error.unknown", "%player%", name) else service.open(sender, uuid, name, true, 0)
            })
        }
    }
}
