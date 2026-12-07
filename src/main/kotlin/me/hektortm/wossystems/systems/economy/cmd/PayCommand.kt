package me.hektortm.wossystems.systems.economy.cmd

import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.Utils.error
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.economy.Amounts
import me.hektortm.wossystems.systems.economy.EcoManager
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player

/**
 * /pay <player> <currency> <amount>: moves money from the sender to another
 * online player as one atomic transfer (never created or lost in between).
 */
class PayCommand(private val ecoManager: EcoManager, private val lang: LangManager) : CommandExecutor, TabCompleter {

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (sender !is Player) {
            Utils.error(sender, "general", "error.notplayer")
            return true
        }
        if (!PermissionUtil.hasPermission(sender, Permissions.ECONOMY_PAY)) return true

        if (args.size != 3) {
            error(sender, "economy", "error.pay-usage")
            return true
        }

        val currency = Eco.currency(ecoManager, sender, args[1]) ?: return true
        if (!currency.isPayable) {
            error(sender, "economy", "error.not-payable")
            return true
        }

        val balance = ecoManager.getCurrencyBalance(sender.uniqueId, currency.id!!)
        val typed = Eco.positiveAmount(sender, args[2], balance) // "all" pays everything
        if (typed.isEmpty) return true
        val amount = typed.asLong

        val target = Eco.online(sender, args[0]) ?: return true
        if (target.uniqueId == sender.uniqueId) {
            error(sender, "economy", "error.pay-self")
            return true
        }

        val source = sender.name + " -> " + target.name
        when (ecoManager.transfer(sender.uniqueId, target.uniqueId, currency.id!!, amount, "pay", source)) {
            EcoManager.Transfer.DONE -> {}
            EcoManager.Transfer.NO_FUNDS -> {
                error(sender, "economy", "error.funds")
                return true
            }
            EcoManager.Transfer.RECEIVER_FULL -> {
                error(sender, "economy", "error.pay-limit")
                return true
            }
            else -> {
                error(sender, "economy", "error.data")
                return true
            }
        }

        val shown = currency.color + Amounts.format(amount)
        val what = (Eco.icon(currency) + " " + currency.name).trim { it <= ' ' }
        WoSSystems.ecoMsg3Values(target, "economy", "pay.target", "%amount%", shown, "%currency%", " $what", "%player%", sender.name)
        WoSSystems.ecoMsg3Values(sender, "economy", "pay.player", "%amount%", shown, "%currency%", " $what", "%target%", target.name)
        Eco.actionBar(target, lang, "actionbar.given", currency, amount)
        Eco.actionBar(sender, lang, "actionbar.taken", currency, amount)
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(ARGUMENTS, sender, args)

    private companion object {
        val ARGUMENTS: List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("currencies"), TabArg.NONE)
    }
}
