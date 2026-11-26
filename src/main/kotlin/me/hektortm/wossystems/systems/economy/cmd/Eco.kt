package me.hektortm.wossystems.systems.economy.cmd

import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.systems.economy.Amounts
import me.hektortm.wossystems.systems.economy.EcoManager
import me.hektortm.wossystems.systems.economy.model.Currency
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import java.util.OptionalLong

/**
 * What every economy command does the same way: find the currency and the
 * player that were typed, read the amount, and show the result. Each lookup
 * tells the sender what was wrong and returns null / empty, so a command reads
 * as "get the three things, then act".
 */
object Eco {

    /** The currency typed (id or name), or null after telling the sender it doesn't exist. */
    @JvmStatic
    fun currency(eco: EcoManager, sender: CommandSender, typed: String?): Currency? {
        val currency = eco.findCurrency(typed)
        if (currency == null) Utils.error(sender, "economy", "error.currency-exist")
        return currency
    }

    /**
     * The amount typed ("1,000", "10k", "all" …), or empty after telling the
     * sender it isn't one. `all`: what "all" stands for, negative if it
     * has no meaning here.
     */
    @JvmStatic
    fun amount(sender: CommandSender, typed: String?, all: Long): OptionalLong {
        val amount = Amounts.parse(typed, all)
        if (amount.isEmpty) Utils.error(sender, "economy", "error.invalid-amount")
        return amount
    }

    /** As [amount], and it must be above zero. */
    @JvmStatic
    fun positiveAmount(sender: CommandSender, typed: String?, all: Long): OptionalLong {
        val amount = amount(sender, typed, all)
        if (amount.isPresent && amount.asLong <= 0) {
            Utils.error(sender, "economy", "error.invalid-amount-positive")
            return OptionalLong.empty()
        }
        return amount
    }

    /** The online player typed, or null after telling the sender they aren't online. */
    @JvmStatic
    fun online(sender: CommandSender, name: String): Player? {
        val player = Bukkit.getPlayerExact(name)
        if (player == null) Utils.error(sender, "general", "error.online")
        return player
    }

    /** The currency's name in its colour. */
    @JvmStatic
    fun label(currency: Currency): String = currency.color + currency.name

    /** The currency's icon, "" when it has none. */
    @JvmStatic
    fun icon(currency: Currency): String {
        val icon = currency.icon
        return if (icon.isNullOrBlank()) "" else icon
    }

    /** "+ 1,000 Gold" over the hotbar: the message `key` with the currency's icon, colour and name. */
    @Suppress("DEPRECATION") // the lang files are legacy-formatted strings
    @JvmStatic
    fun actionBar(player: Player, lang: LangManager, key: String, currency: Currency, amount: Long) {
        val text = lang.getMessage("economy", key)
            .replace("%icon%", icon(currency))
            .replace("%amount%", Amounts.format(amount))
            .replace("%name%", currency.name.toString())
            .replace("%color%", currency.color)
        player.sendActionBar(Utils.replaceColorPlaceholders(text))
    }
}
