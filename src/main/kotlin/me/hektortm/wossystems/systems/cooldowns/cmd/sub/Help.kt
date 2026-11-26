package me.hektortm.wossystems.systems.cooldowns.cmd.sub

import me.hektortm.wossystems.command.HelpUtil
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.cooldowns.cmd.CooldownCommand
import org.bukkit.command.CommandSender

class Help(private val cmd: CooldownCommand) : SubCommand() {

    override val name: String
        get() = "help"

    override val permission: Permissions?
        get() = null

    override fun execute(sender: CommandSender, args: Array<String>) {
        HelpUtil.sendHelp(cmd.permCmds, sender, "cooldowns")
    }
}
