package me.hektortm.wossystems.systems.guis.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.guis.GUIManager
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin

/**
 * `/gui playerview <player> <id>[:page]`: opens a GUI for the sender as
 * another (online) player sees it. Nothing can be bought or run in it.
 */
class PlayerView(private val hub: DAOHub) : SubCommand() {
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val manager: GUIManager = plugin.guiManager

    override val name: String
        get() = "playerview"

    override val permission: Permissions
        get() = Permissions.GUI_PLAYERVIEW

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("guis"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (!PermissionUtil.isPlayer(sender)) return
        val viewer = sender as Player
        if (args.size < 2) {
            Utils.info(sender, "guis", "view.usage")
            return
        }

        val target = Bukkit.getPlayer(args[0])
        if (target == null) {
            Utils.error(sender, "guis", "view.offline", "%player%", args[0])
            return
        }
        val t = args[1].split(":", limit = 2)
        val id = t[0]
        if (hub.guiDAO.getGUIbyId(id) == null) {
            Utils.error(sender, "guis", "view.unknown", "%id%", id)
            return
        }

        // Your own view is the GUI itself.
        if (target == viewer) {
            manager.openGUI(viewer, id, page(t))
            return
        }
        manager.openView(viewer, target, id, page(t))
        Utils.info(sender, "guis", "view.opened", "%id%", id, "%player%", target.name)
    }

    private companion object {
        /** The page after the colon, or the first if there is none or it isn't a number. */
        fun page(target: List<String>): Int =
            try {
                if (target.size > 1) target[1].trim { it <= ' ' }.toInt() else 0
            } catch (e: NumberFormatException) {
                0
            }
    }
}
