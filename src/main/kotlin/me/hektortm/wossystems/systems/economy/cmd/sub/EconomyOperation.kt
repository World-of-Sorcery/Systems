package me.hektortm.wossystems.systems.economy.cmd.sub

import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.Utils.error
import me.hektortm.wosCore.logging.LogManager
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.economy.Amounts
import me.hektortm.wossystems.systems.economy.EcoManager
import me.hektortm.wossystems.systems.economy.cmd.Eco
import me.hektortm.wossystems.util.Operations
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

/**
 * `/economy give|take|set <player> <currency> <amount>` and `/economy reset <player> <currency>`:
 * one class for the four, driven by [Operations]. Each keeps its own checks and texts:
 * give is cut to the currency's maximum (and says so when nothing fit), take refuses more than
 * the balance ("all" takes everything), set keeps the balance within the limits, reset sets 0.
 * Staff changing their own balance is logged.
 */
class EconomyOperation(
    private val ecoManager: EcoManager,
    private val lang: LangManager,
    private val log: LogManager,
    private val op: Operations,
) : SubCommand() {

    override val name: String
        get() = WORDS.getValue(op)

    override val permission: Permissions
        get() = when (op) {
            Operations.GIVE -> Permissions.ECONOMY_GIVE
            Operations.TAKE -> Permissions.ECONOMY_TAKE
            Operations.SET -> Permissions.ECONOMY_SET
            Operations.RESET -> Permissions.ECONOMY_RESET
        }

    override fun arguments(): List<TabArg> =
        if (op == Operations.RESET) {
            listOf(TabArg.PLAYER, TabArg.content("currencies"))
        } else {
            listOf(TabArg.PLAYER, TabArg.content("currencies"), TabArg.NONE)
        }

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < (if (op == Operations.RESET) 2 else 3)) {
            error(sender, "economy", "error.$name-usage")
            return
        }
        val currency = Eco.currency(ecoManager, sender, args[1]) ?: return
        val id = currency.id!!

        when (op) {
            Operations.GIVE -> {
                val typed = Eco.positiveAmount(sender, args[2], -1)
                if (typed.isEmpty) return
                val amount = typed.asLong
                val target = Eco.online(sender, args[0]) ?: return
                logSelf(sender, target, "Gave $amount $id")

                // What was really given: less than asked when the currency's maximum is reached.
                val given = ecoManager.modifyCurrency(target.uniqueId, id, amount, Operations.GIVE, "command", sender.name)
                if (given <= 0) {
                    error(sender, "economy", "error.limit")
                    return
                }
                WoSSystems.ecoMsg3Values(
                    sender, "economy", "currency.given",
                    "%amount%", Amounts.format(given), "%currency%", Eco.label(currency), "%player%", target.name,
                )
                Eco.actionBar(target, lang, "actionbar.given", currency, given)
            }
            Operations.TAKE -> {
                val target = Eco.online(sender, args[0]) ?: return
                val balance = ecoManager.getCurrencyBalance(target.uniqueId, id)
                val typed = Eco.positiveAmount(sender, args[2], balance) // "all" takes everything
                if (typed.isEmpty) return
                val amount = typed.asLong
                if (amount > balance) {
                    error(sender, "economy", "error.funds")
                    return
                }
                logSelf(sender, target, "Took " + amount + " " + currency.name)

                ecoManager.modifyCurrency(target.uniqueId, id, amount, Operations.TAKE, "command", sender.name)
                WoSSystems.ecoMsg3Values(
                    sender, "economy", "currency.taken",
                    "%amount%", Amounts.format(amount), "%currency%", Eco.label(currency), "%player%", target.name,
                )
                Eco.actionBar(target, lang, "actionbar.taken", currency, amount)
            }
            Operations.SET -> {
                val typed = Eco.amount(sender, args[2], -1)
                if (typed.isEmpty) return
                val amount = typed.asLong
                if (amount < 0) { // a balance can be 0, never below
                    error(sender, "economy", "error.invalid-amount-positive")
                    return
                }
                val target = Eco.online(sender, args[0]) ?: return
                logSelf(sender, target, "Set " + currency.name + " to " + amount)

                ecoManager.modifyCurrency(target.uniqueId, id, amount, Operations.SET, "command", sender.name)
                WoSSystems.ecoMsg3Values(
                    sender, "economy", "currency.set",
                    "%amount%", Amounts.format(currency.clamp(amount)), "%currency%", Eco.label(currency), "%player%", target.name,
                )
            }
            Operations.RESET -> {
                val target = Eco.online(sender, args[0]) ?: return
                logSelf(sender, target, "Reset " + currency.name)

                ecoManager.modifyCurrency(target.uniqueId, id, 0, Operations.RESET, "command", sender.name)
                WoSSystems.ecoMsg2Values(sender, "economy", "currency.reset", "%currency%", Eco.label(currency), "%player%", target.name)
            }
        }
    }

    /** Staff changing their own balance: a warning to the team and a log line. */
    private fun logSelf(sender: CommandSender, target: Player, what: String) {
        if (sender is Player && target.uniqueId == sender.uniqueId) {
            log.sendWarning(sender.name + "-> " + target.name + ": " + what)
            log.writeLog(sender, "-> " + target.name + ": " + what)
        }
    }

    private companion object {
        val WORDS = mapOf(Operations.GIVE to "give", Operations.TAKE to "take", Operations.SET to "set", Operations.RESET to "reset")
    }
}
