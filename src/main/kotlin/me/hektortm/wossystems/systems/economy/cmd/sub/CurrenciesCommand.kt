package me.hektortm.wossystems.systems.economy.cmd.sub

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.economy.EcoManager
import org.bukkit.command.CommandSender

/** `/economy currencies`: every currency with the id the commands take, in its colour. */
class CurrenciesCommand(private val ecoManager: EcoManager) : SubCommand() {

    override val name: String
        get() = "currencies"

    override val permission: Permissions
        get() = Permissions.ECONOMY_CURRENCIES

    override fun execute(sender: CommandSender, args: Array<String>) {
        if (ecoManager.getCurrencies().isEmpty()) {
            Utils.error(sender, "economy", "error.currencies")
            return
        }

        WoSSystems.ecoMsg(sender, "economy", "currency.list-header")
        for (currency in ecoManager.getCurrencies().values) {
            val display = StringBuilder(currency.color)
                .append(currency.name)
                .append(" (")
                .append(currency.id) // what the commands take
                .append(")")
            val icon = currency.icon
            if (!icon.isNullOrEmpty()) display.append(" ").append(icon)
            sender.sendMessage(Utils.parseColorCodes(display.toString())) // § codes and #RRGGBB
        }
    }
}
