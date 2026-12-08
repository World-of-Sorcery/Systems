package me.hektortm.wossystems.systems.guis.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.guis.GUIManager
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.plugin.java.JavaPlugin

/** `/gui open <player> <id>[:page]`. */
class Open(private val hub: DAOHub) : SubCommand() {
    private val plugin: WoSSystems = JavaPlugin.getPlugin(WoSSystems::class.java)
    private val manager: GUIManager = plugin.guiManager

    override val name: String
        get() = "open"

    override val permission: Permissions
        get() = Permissions.GUI_OPEN

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("guis"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 2) {
            Utils.info(sender, "guis", "error.usage.open")
            return
        }

        val p = Bukkit.getPlayer(args[0])
        if (p == null) {
            Utils.error(sender, "general", "error.online")
            return
        }
        val t = args[1].split(":").dropLastWhile { it.isEmpty() }
        val id = t[0]
        var page = 0
        if (t.size > 1) {
            try {
                page = t[1].toInt()
            } catch (e: NumberFormatException) {
                Utils.info(sender, "guis", "error.usage.open")
                return
            }
        }

        if (hub.guiDAO.getGUIbyId(id) != null) {
            manager.openGUI(p, id, page)
            sender.sendMessage("Opening GUI '" + id + "' for " + p.name)
        } else {
            sender.sendMessage("GUI does not exist.")
        }
    }
}
