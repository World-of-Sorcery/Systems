package me.hektortm.wossystems.systems.citems.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.citems.CitemManager
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender

/**
 * `<player> <id> [amount]`: gives a custom item. `/citem give` and `/cgive` both run this,
 * each with its own usage text (`usage`: the key under `info.usage.`).
 */
class Give(private val citemManager: CitemManager, private val usage: String) : SubCommand() {

    override val name: String
        get() = "give"

    override val permission: Permissions
        get() = Permissions.CITEM_GIVE

    override fun arguments(): List<TabArg> = ARGUMENTS

    override fun execute(sender: CommandSender, args: Array<String>) {
        val amount = CitemArgs.amount(args)
        if (amount == null) {
            Utils.info(sender, "citems", "info.usage.$usage")
            return
        }
        citemManager.giveCitem(sender, Bukkit.getPlayer(args[0]), args[1], amount)
    }

    companion object {
        /** A player, a custom item and an amount. */
        @JvmField
        val ARGUMENTS: List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("citems"), TabArg.NONE)
    }
}
