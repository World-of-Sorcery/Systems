package me.hektortm.wossystems.systems.dialogs.cmd.sub

import me.hektortm.wossystems.command.HelpUtil
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.dialogs.cmd.DialogCommand
import org.bukkit.command.CommandSender

class Help(private val cmd: DialogCommand) : SubCommand() {
    override val name: String get() = "help"
    override val permission: Permissions? get() = null

    override fun execute(sender: CommandSender, args: Array<String>) {
        @Suppress("UNCHECKED_CAST")
        HelpUtil.sendHelp(cmd.permCmds as Map<Permissions, String>, sender, "dialogs")
    }
}
