package me.hektortm.wossystems.systems.economy.cmd

import com.google.gson.JsonElement
import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.Utils.error
import me.hektortm.wosCore.api.ApiException
import me.hektortm.wosCore.api.WosApi
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.content.Json
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.player.ApiWriter
import me.hektortm.wossystems.systems.economy.Amounts
import me.hektortm.wossystems.systems.economy.EcoManager
import me.hektortm.wossystems.systems.economy.model.Currency
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.plugin.java.JavaPlugin

/**
 * /baltop [currency] [page]: the richest players of a currency, ten per page,
 * counting everyone (online or not). Without a currency it shows the first one.
 * The list comes from wos-api, off the main thread.
 */
class BaltopCommand(private val ecoManager: EcoManager, private val lang: LangManager, private val api: WosApi) : CommandExecutor, TabCompleter {

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (!PermissionUtil.hasPermission(sender, Permissions.ECONOMY_BALTOP)) return true
        if (ecoManager.getCurrencies().isEmpty()) {
            error(sender, "economy", "error.currencies")
            return true
        }

        // "/baltop 2" is page 2 of the first currency; "/baltop gold 2" names it.
        var page = 1
        var typedCurrency: String? = null
        for (arg in args) {
            val number = pageNumber(arg)
            if (number != null) page = number else typedCurrency = arg
        }
        val currency = (if (typedCurrency == null) ecoManager.getCurrencies().values.iterator().next() else Eco.currency(ecoManager, sender, typedCurrency))
            ?: return true

        val shownPage = page
        val plugin = JavaPlugin.getPlugin(WoSSystems::class.java)
        Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
            val lines = fetch(currency, shownPage)
            Bukkit.getScheduler().runTask(plugin, Runnable { send(sender, currency, shownPage, lines) })
        })
        return true
    }

    /** The page's lines; null when wos-api can't be reached. */
    private fun fetch(currency: Currency, page: Int): List<String>? =
        try {
            val rows: JsonElement = api.getJson(
                "/v1/economy/top?currency=" + ApiWriter.seg(currency.id) +
                    "&limit=" + PAGE_SIZE + "&offset=" + (page - 1) * PAGE_SIZE,
            )
            rows.asJsonArray.map { el ->
                val row = el.asJsonObject
                lang.getMessage("economy", "baltop.line")
                    .replace("%rank%", Json.integer(row, "rank", 0).toString())
                    .replace("%player%", Json.str(row, "username").toString())
                    .replace("%color%", currency.color)
                    .replace("%amount%", Amounts.format(Json.lng(row, "amount", 0)))
            }
        } catch (e: ApiException) {
            null
        } catch (e: IllegalStateException) {
            null
        }

    private fun send(sender: CommandSender, currency: Currency, page: Int, lines: List<String>?) {
        if (lines == null) {
            error(sender, "economy", "error.data")
            return
        }
        if (lines.isEmpty()) {
            error(sender, "economy", if (page == 1) "error.baltop-empty" else "error.baltop-page")
            return
        }
        WoSSystems.ecoMsg2Values(sender, "economy", "baltop.header", "%currency%", Eco.label(currency), "%page%", page.toString())
        for (line in lines) sender.sendMessage(Utils.parseColorCodes(line))
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(ARGUMENTS, sender, args)

    companion object {
        private val ARGUMENTS: List<TabArg> = listOf(TabArg.content("currencies"), TabArg.NONE)
        const val PAGE_SIZE = 10

        /** A page number (1 and up), or null when the argument isn't one. */
        @JvmStatic
        fun pageNumber(arg: String): Int? {
            val n = arg.toIntOrNull() ?: return null
            return if (n >= 1) n else null
        }
    }
}
