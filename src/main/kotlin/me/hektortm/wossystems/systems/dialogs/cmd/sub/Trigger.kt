package me.hektortm.wossystems.systems.dialogs.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

class Trigger(private val hub: DAOHub) : SubCommand() {
    override val name: String get() = "trigger"
    override val permission: Permissions get() = Permissions.DIALOG_TRIGGER

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("dialogs"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size != 2) {
            Utils.info(sender, "dialogs", "info.usage.trigger")
            return
        }
        val playerName = args[0]
        val dialogId = args[1].lowercase()

        val targetPlayer = Bukkit.getPlayer(playerName)
        if (targetPlayer == null) {
            sender.sendMessage("Player not found: $playerName")
            return
        }

        if (!WoSSystems.getInstance().dialogueApi.isInDialogue(targetPlayer)) {
            hub.dialogDAO.showDialog(dialogId, sender, targetPlayer)
        } else if (sender is Player) {
            Utils.info(sender, "dialogs", "info.isindialog")
        }
    }
}
