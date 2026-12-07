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
import java.util.concurrent.ThreadLocalRandom

/** /economy random <player> <currency> <min> <max>: gives a random amount in that range (both ends included). */
class RandomCommand(private val ecoManager: EcoManager, private val lang: LangManager, private val log: LogManager) : SubCommand() {

    override val name: String
        get() = "random"

    override val permission: Permissions
        get() = Permissions.ECONOMY_RANDOM

    override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("currencies"), TabArg.NONE, TabArg.NONE)

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (args.size < 4) {
            error(sender, "economy", "error.random-usage")
            return
        }
        val currency = Eco.currency(ecoManager, sender, args[1]) ?: return
        val min = Eco.amount(sender, args[2], -1)
        if (min.isEmpty) return
        val max = Eco.positiveAmount(sender, args[3], -1)
        if (max.isEmpty) return
        if (min.asLong < 0 || min.asLong > max.asLong) { // "from 0 up, min first"
            error(sender, "economy", "error.random-usage")
            return
        }
        val target = Eco.online(sender, args[0]) ?: return

        val amount = ThreadLocalRandom.current().nextLong(min.asLong, max.asLong + 1)
        if (sender is Player && target.uniqueId == sender.uniqueId) {
            log.sendWarning(sender.name + "-> " + target.name + ": Random give " + amount + " " + currency.name)
            log.writeLog(sender, "-> " + target.name + ": Random give " + amount + " " + currency.name)
        }
        if (amount == 0L) return // rolled nothing: nothing to give or announce

        val given = ecoManager.modifyCurrency(target.uniqueId, currency.id!!, amount, Operations.GIVE, "command", sender.name)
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
}
