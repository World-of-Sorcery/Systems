package me.hektortm.wossystems.systems.chat.cmd.sub.nick

import me.hektortm.wossystems.command.HelpUtil
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.chat.cmd.NicknameCommand
import org.bukkit.command.CommandSender

class Help(private val cmd: NicknameCommand) : SubCommand() {
    override val name: String
        get() = "help"

    override val permission: Permissions?
        get() = null

    override fun execute(sender: CommandSender, args: Array<String>) {
        HelpUtil.sendHelp(cmd.permCmds, sender, "nicknames")
    }
}
