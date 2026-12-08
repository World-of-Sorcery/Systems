package me.hektortm.wossystems.systems.citems.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.citems.CitemManager
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import java.util.logging.Level

/**
 * `/citem value <add|take|set|reset> <player> <id> <value> [amount]`: changes a value on every
 * copy of the custom item the player carries (see [CitemManager.changeValue]).
 */
class Value(private val hub: DAOHub, private val citems: CitemManager) : SubCommand() {

    override val name: String
        get() = "value"

    override val permission: Permissions
        get() = Permissions.CITEM_VALUE

    override fun arguments(): List<TabArg> = listOf(
        TabArg.of("add", "take", "set", "reset"), TabArg.PLAYER, TabArg.content("citems"),
        TabArg { hub.citemDAO.valueNames() }, TabArg.NONE,
    )

    override fun execute(sender: CommandSender, args: Array<String>) {
        val a = CitemArgs.value(args)
        if (a == null) {
            Utils.info(sender, "citems", "info.usage.value")
            return
        }
        val t = Bukkit.getPlayer(a.player)
        if (t == null) {
            Utils.error(sender, "general", "error.online")
            return
        }
        if (!hub.citemDAO.citemExists(a.citem)) {
            Utils.error(sender, "citems", "error.not-found")
            WoSSystems.getInstance().writeLog("Citems", Level.WARNING, "${sender.name}: /citem value on unknown custom item '${a.citem}'")
            return
        }
        if (a.name !in citems.valueDefs(a.citem)) {
            unknownValue(sender, a.citem, a.name)
            return
        }
        val changed = citems.changeValue(t, a.citem, a.name, a.op, a.amount)
        Utils.success(sender, "citems", "value-changed",
            "%value%", a.name, "%count%", changed.toString(), "%id%", a.citem, "%player%", t.name)
    }

    companion object {
        /** A value name the citem doesn't have: the sender is told and the log gets a line, so a typo is found. */
        fun unknownValue(sender: CommandSender, id: String, name: String) {
            Utils.error(sender, "citems", "error.unknown-value", "%id%", id, "%value%", name)
            WoSSystems.getInstance().writeLog("Citems", Level.WARNING, "${sender.name}: custom item '$id' has no value '$name'")
        }
    }
}
