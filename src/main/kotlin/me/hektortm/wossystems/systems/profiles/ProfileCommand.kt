package me.hektortm.wossystems.systems.profiles

import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player

/** `/profile [player]` — opens your own or an online player's profile dialog. */
class ProfileCommand(private val dialogs: ProfileDialogs) : CommandExecutor, TabCompleter {

    override fun onCommand(sender: CommandSender, command: Command, s: String, args: Array<String>): Boolean {
        if (sender !is Player) return true

        if (args.isEmpty()) {
            dialogs.open(sender, sender)
            return true
        }

        val target = Bukkit.getPlayerExact(args[0])
        if (target == null) {
            sender.sendMessage(Component.text(args[0] + " is not online.", NamedTextColor.GRAY))
            return true
        }
        dialogs.open(sender, target)
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(ARGUMENTS, sender, args)

    private companion object {
        val ARGUMENTS: List<TabArg> = listOf(TabArg.PLAYER)
    }
}
