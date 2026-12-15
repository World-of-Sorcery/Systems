package me.hektortm.wossystems.systems.dialogs.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender

/** `/dialog close <player>`: ends the dialog the player is in (content runs it as the console). */
class Close : SubCommand() {
    override val name: String get() = "close"
    override val permission: Permissions get() = Permissions.DIALOG_CLOSE

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER)

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size != 1) {
            Utils.info(sender, "dialogs", "info.usage.close")
            return
        }
        val target = Bukkit.getPlayer(args[0])
        if (target == null) {
            sender.sendMessage("Player not found: ${args[0]}")
            return
        }
        val lux = WoSSystems.getInstance().dialogueApi
        if (lux.isInDialogue(target) != true) {
            Utils.info(sender, "dialogs", "info.notindialog", "%player%", target.name)
            return
        }
        lux.clearDialogue(target)
        Utils.success(sender, "dialogs", "info.closed", "%player%", target.name)
    }
}
