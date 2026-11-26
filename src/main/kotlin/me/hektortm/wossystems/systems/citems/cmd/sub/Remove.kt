package me.hektortm.wossystems.systems.citems.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender

/**
 * `<player> <id> [amount]`: takes custom items from an online player. `/citem remove` and
 * `/cremove` both run this, each with its own usage text (`usage`: the key under `info.usage.`).
 */
class Remove(private val hub: DAOHub, private val usage: String) : SubCommand() {

    override val name: String
        get() = "remove"

    override val permission: Permissions
        get() = Permissions.CITEM_REMOVE

    override fun arguments(): List<TabArg> = Give.ARGUMENTS

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 2 || args.size > 3) {
            Utils.info(sender, "citems", "info.usage.$usage")
            return
        }

        val t = Bukkit.getPlayer(args[0])
        if (t == null) {
            Utils.error(sender, "general", "error.online")
            return
        }

        val id = args[1]
        val amount = CitemArgs.amount(args)
        if (amount == null) {
            Utils.info(sender, "citems", "info.usage.$usage")
            return
        }

        if (!hub.citemDAO.citemExists(id)) {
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
