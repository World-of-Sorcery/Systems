package me.hektortm.wossystems.systems.citems.cmd

import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.citems.CitemManager
import me.hektortm.wossystems.systems.citems.cmd.sub.Give
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter

/** `/cgive <player> <id> [amount]`: the same as `/citem give`, with its own usage text. */
class CgiveCommand(citemManager: CitemManager) : CommandExecutor, TabCompleter {

    private val give = Give(citemManager, "cgive")

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (PermissionUtil.hasPermission(sender, give.permission)) give.execute(sender, args)
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(give.arguments(), sender, args)
}
