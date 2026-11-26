package me.hektortm.wossystems.systems.economy.cmd

import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.logging.LogManager
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.economy.EcoManager
import me.hektortm.wossystems.systems.economy.cmd.sub.CurrenciesCommand
import me.hektortm.wossystems.systems.economy.cmd.sub.EconomyOperation
import me.hektortm.wossystems.systems.economy.cmd.sub.RandomCommand
import me.hektortm.wossystems.util.Operations
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

/** `/economy`: staff change balances; with no or an unknown sub-command it shows the help. */
class EcoCommand(manager: EcoManager, lang: LangManager, log: LogManager) : CommandExecutor, TabCompleter {

    private val subCommands: MutableMap<String, SubCommand> = LinkedHashMap()
    private val help: SubCommand

    init {
        subCommands["currencies"] = CurrenciesCommand(manager)
        for (op in listOf(Operations.GIVE, Operations.TAKE, Operations.SET, Operations.RESET)) {
            val sub = EconomyOperation(manager, lang, log, op)
            subCommands[sub.name] = sub
        }
        subCommands["random"] = RandomCommand(manager, lang, log)
        // The help also lists the economy's own commands.
        help = HelpSubCommand(
            subCommands.values, "economy",
            linkedMapOf(
                Permissions.BALANCE_SELF to "balance",
                Permissions.BALANCE_OTHERS to "balance.others",
                Permissions.ECONOMY_PAY to "pay",
                Permissions.ECONOMY_BALTOP to "baltop",
            ),
        )
        subCommands["help"] = help
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        val subCommand = if (args.isEmpty()) help else subCommands[args[0].lowercase(Locale.ROOT)] ?: help
        if (!PermissionUtil.hasPermission(sender, subCommand.permission)) return true
        subCommand.execute(sender, if (args.isEmpty()) arrayOf() else args.copyOfRange(1, args.size))
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
