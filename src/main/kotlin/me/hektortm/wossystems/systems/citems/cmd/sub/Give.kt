package me.hektortm.wossystems.systems.citems.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.citems.CitemManager
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender

class Give : SubCommand() {

    private val plugin: WoSSystems = WoSSystems.getInstance()
    private val citemManager: CitemManager = plugin.citemManager

    override val name: String
        get() = "give"

    override val permission: Permissions
        get() = Permissions.CITEM_GIVE

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("citems"), TabArg.NONE)

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 2 || args.size > 3) {
            Utils.info(sender, "citems", "info.usage.give")
            return
        }

        val t = Bukkit.getPlayer(args[0])
        val id = args[1]
        var amount = 1

        if (args.size == 3) {
            try {
                amount = args[2].toInt()
            } catch (e: NumberFormatException) {
                Utils.info(sender, "citems", "info.usage.give")
                return
            }
        }

        citemManager.giveCitem(sender, t, id, amount)
    }
}
