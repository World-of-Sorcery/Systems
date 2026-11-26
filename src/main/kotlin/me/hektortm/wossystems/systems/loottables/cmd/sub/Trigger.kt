package me.hektortm.wossystems.systems.loottables.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.loottables.LoottableManager
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import java.util.Locale

/** `/loottable trigger <player> <id>`: rolls the table once for an online player. */
class Trigger(private val manager: LoottableManager) : SubCommand() {

    override val name: String
        get() = "trigger"

    override val permission: Permissions
        get() = Permissions.LOOTTABLE_GIVE

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("loottables"))

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 2) {
            Utils.info(sender, "loottables", "error.usage.trigger")
            return
        }

        val p = Bukkit.getPlayer(args[0])
        val id = args[1].lowercase(Locale.ROOT)
        if (p == null) {
            Utils.error(sender, "general", "error.online")
            return
        }
        if (manager.unknown(id)) {
            Utils.error(sender, "loottables", "error.not-found", "%id%", id)
            return
        }
        manager.triggerLoottable(p, sender, id)
        Utils.successMsg2Values(sender, "loottables", "triggered", "%player%", p.name, "%id%", id)
    }
}
