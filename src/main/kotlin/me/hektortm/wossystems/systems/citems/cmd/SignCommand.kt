package me.hektortm.wossystems.systems.citems.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.economy.EcoManager
import me.hektortm.wossystems.util.Operations
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

class SignCommand(private val manager: CitemManager, private val eco: EcoManager) : CommandExecutor {

    //TODO Currency instead of stat maybe

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        val target = sender as Player
        @Suppress("ASSIGNED_BUT_NEVER_ACCESSED_VARIABLE", "UNUSED_VALUE") // for the stamp (createStamp), as before
        var quote: String? = null
        if (args.isNotEmpty()) {
            val builder = StringBuilder()
            for (i in args.indices) {
                if (i == 0) {
                    builder.append(args[i])
                } else {
                    builder.append(" " + args[i])
                }
            }
            quote = builder.toString()
        }

        val item = target.inventory.itemInMainHand
        if (!item.hasItemMeta()) {
            Utils.error(target, "citems", "error.invalid-item")
            return true
        }

        if (eco.getCurrencyBalance(target.uniqueId, "signature_token") == 0L) {
            Utils.error(target, "economy", "error.funds")
            return true
        }
        //  manager.createStamp(target, item, quote);
        eco.modifyCurrency(target.uniqueId, "signature_token", 1L, Operations.TAKE, "sign", null)
        Utils.successMsg(target, "citems", "stamp")

        return true
    }
}
