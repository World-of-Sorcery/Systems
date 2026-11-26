package me.hektortm.wossystems.systems.cosmetic.cmd.sub

import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.cosmetic.cmd.CosmeticCommand
import org.bukkit.command.CommandSender

class Help(private val cmd: CosmeticCommand) : SubCommand() {

    override val name: String
        get() = "help"

    override val permission: Permissions?
        get() = null

    override fun execute(sender: CommandSender, args: Array<String>) {
        cmd.cosmeticHelp(sender)
    }
}
