package me.hektortm.wossystems.systems.unlockables.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.command.CommandSender

class HelpCommand : SubCommand() {

    override val name: String
        get() = "help"

    override val permission: Permissions?
        get() = null

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (!PermissionUtil.hasAnyPermission(sender, Permissions.UNLOCKABLE_GIVE, Permissions.UNLOCKABLE_TAKE)) {
            Utils.error(sender, "general", "error.perms")
            return
        }

        Utils.info(sender, "unlockables", "help.header")

        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.UNLOCKABLE_GIVE)) {
            Utils.noPrefix(sender, "unlockables", "help.give")
        }

        if (PermissionUtil.hasPermissionNoMsg(sender, Permissions.UNLOCKABLE_TAKE)) {
            Utils.noPrefix(sender, "unlockables", "help.take")
        }

        Utils.noPrefix(sender, "unlockables", "help.help")
    }
}
