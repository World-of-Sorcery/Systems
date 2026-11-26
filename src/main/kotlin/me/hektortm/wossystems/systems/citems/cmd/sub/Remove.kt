package me.hektortm.wossystems.systems.citems.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender

class Remove(private val hub: DAOHub) : SubCommand() {

    override val name: String
        get() = "remove"

    override val permission: Permissions
        get() = Permissions.CITEM_REMOVE

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("citems"), TabArg.NONE)

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 2 || args.size > 3) {
            Utils.info(sender, "citems", "info.usage.remove")
            return
        }

        val t = Bukkit.getPlayer(args[0])

        if (t == null) {
            Utils.error(sender, "general", "error.online")
            return
        }

        val id = args[1]
        var amount = 1

        if (args.size == 3) {
            try {
                amount = args[2].toInt()
            } catch (e: NumberFormatException) {
                Utils.info(sender, "citems", "info.usage.remove")
                return
            }
        }

        if (hub.citemDAO.getCitem(id) == null) {
            Utils.error(sender, "citems", "error.not-found")
            return
        }

        // By id, not by comparing stacks: an item on another lore page (or with its placeholders filled in) differs from the stored one.
        val removed = WoSSystems.getInstance().citemManager.removeCitem(t, id, amount)
        Utils.success(sender, "citems", "removed",
            "%amount%", removed.toString(),
            "%id%", id, "%player%", t.name)
    }
}
