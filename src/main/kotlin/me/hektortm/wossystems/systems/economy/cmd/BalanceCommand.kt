package me.hektortm.wossystems.systems.economy.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wosCore.Utils.error
import me.hektortm.wosCore.WoSCore
import me.hektortm.wossystems.WoSSystems
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.economy.Amounts
import me.hektortm.wossystems.systems.economy.EcoManager
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player
import java.util.UUID
import org.bukkit.plugin.java.JavaPlugin

/**
 * /balance [player]: your balances, or (with permission) another player's —
 * online or not. An offline player is looked up through wos-api, off the main
 * thread.
 */
@Suppress("UNUSED_PARAMETER") // core: part of the constructor WoSSystems calls
class BalanceCommand(private val ecoManager: EcoManager, core: WoSCore) : CommandExecutor, TabCompleter {

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (!PermissionUtil.hasAnyPermission(sender, Permissions.BALANCE_SELF, Permissions.BALANCE_OTHERS)) return true

        if (args.isEmpty()) {
            if (!PermissionUtil.hasPermission(sender, Permissions.BALANCE_SELF)) return true
            if (sender is Player) send(sender, sender.name, lines(sender.uniqueId))
            return true
        }

        if (!PermissionUtil.hasPermission(sender, Permissions.BALANCE_OTHERS)) return true
        val name = args[0]
        val online = Bukkit.getPlayerExact(name)
        if (online != null) {
            send(sender, online.name, lines(online.uniqueId))
            return true
        }

        // Offline: the lookup and the balances both come from wos-api (blocking).
        val plugin = JavaPlugin.getPlugin(WoSSystems::class.java)
        Bukkit.getScheduler().runTaskAsynchronously(plugin, Runnable {
            val uuid = ecoManager.findPlayerUuid(name)
            val lines = if (uuid == null) null else lines(uuid)
            Bukkit.getScheduler().runTask(plugin, Runnable {
                if (lines == null) error(sender, "economy", "error.player-notfound") else send(sender, name, lines)
            })
        })
        return true
    }

    /** One line per currency ("Gold: 1,250"), without the ones hidden at zero. */
    private fun lines(uuid: UUID): List<String> {
        val lines = ArrayList<String>()
        for (currency in ecoManager.getCurrencies().values) {
            val balance = ecoManager.getCurrencyBalance(uuid, currency.id!!)
            if (currency.isHiddenIfZero && balance == 0L) continue
            val icon = Eco.icon(currency)
            lines.add(currency.color + (if (icon.isEmpty()) "" else "$icon ") + currency.name + ": §7" + Amounts.format(balance))
        }
        return lines
    }

    private fun send(sender: CommandSender, playerName: String, lines: List<String>) {
        if (ecoManager.getCurrencies().isEmpty()) {
            error(sender, "economy", "error.currencies")
            return
        }
        WoSSystems.ecoMsg1Value(sender, "economy", "balance", "%player%", playerName)
        for (line in lines) sender.sendMessage(Utils.parseColorCodes(line))
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(ARGUMENTS, sender, args)

    private companion object {
        val ARGUMENTS: List<TabArg> = listOf(TabArg.PLAYER)
    }
}
