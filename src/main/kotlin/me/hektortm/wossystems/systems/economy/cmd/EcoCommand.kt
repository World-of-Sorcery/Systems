package me.hektortm.wossystems.systems.economy.cmd

import me.hektortm.wosCore.LangManager
import me.hektortm.wosCore.logging.LogManager
import me.hektortm.wossystems.command.HelpUtil
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.economy.EcoManager
import me.hektortm.wossystems.systems.economy.cmd.sub.CurrenciesCommand
import me.hektortm.wossystems.systems.economy.cmd.sub.GiveCommand
import me.hektortm.wossystems.systems.economy.cmd.sub.HelpCommand
import me.hektortm.wossystems.systems.economy.cmd.sub.RandomCommand
import me.hektortm.wossystems.systems.economy.cmd.sub.ResetCommand
import me.hektortm.wossystems.systems.economy.cmd.sub.SetCommand
import me.hektortm.wossystems.systems.economy.cmd.sub.TakeCommand
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

@Suppress("unused") // lang: part of the constructor WoSSystems calls
class EcoCommand(manager: EcoManager, private val lang: LangManager, log: LogManager) : CommandExecutor, TabCompleter {

    private val subCommands: MutableMap<String, SubCommand> = HashMap()

    @JvmField
    val permCmds: MutableMap<Permissions, String> = HashMap()

    init {
        subCommands["currencies"] = CurrenciesCommand(manager)
        subCommands["give"] = GiveCommand(manager, lang, log)
        subCommands["take"] = TakeCommand(manager, lang, log)
        subCommands["set"] = SetCommand(manager, log)
        subCommands["reset"] = ResetCommand(manager, log)
        subCommands["random"] = RandomCommand(manager, lang, log)

        for (subCommand in subCommands.values) {
            permCmds[subCommand.permission!!] = subCommand.name
        }
        permCmds[Permissions.BALANCE_SELF] = "balance"
        permCmds[Permissions.BALANCE_OTHERS] = "balance.others"
        permCmds[Permissions.ECONOMY_PAY] = "pay"
        permCmds[Permissions.ECONOMY_BALTOP] = "baltop"
        subCommands["help"] = HelpCommand(this)
    }

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (args.isEmpty()) {
            HelpUtil.sendHelp(permCmds, sender, "economy")
            return true
        }

        val subCommand = subCommands[args[0].lowercase(Locale.ROOT)]
        if (subCommand != null) {
            if (!PermissionUtil.hasPermission(sender, subCommand.permission)) return true
            subCommand.execute(sender, args.copyOfRange(1, args.size))
        } else {
            HelpUtil.sendHelp(permCmds, sender, "economy")
        }
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
