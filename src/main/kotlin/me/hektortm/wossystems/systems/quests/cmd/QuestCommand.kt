package me.hektortm.wossystems.systems.quests.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.systems.quests.QuestEngine
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import java.util.Locale

/** `/quest start|cancel|abandon|status|reset|help`: quests and sequences in game. */
class QuestCommand(engine: QuestEngine) : CommandExecutor, TabCompleter {

    private val subCommands: MutableMap<String, SubCommand> = LinkedHashMap()

    init {
        subCommands["status"] = QuestSubs.Status(engine)
        subCommands["cancel"] = QuestSubs.Cancel(engine)
        subCommands["abandon"] = QuestSubs.Abandon(engine)
        subCommands["start"] = QuestSubs.Start(engine)
        subCommands["reset"] = QuestSubs.Reset(engine)
        subCommands["help"] = HelpSubCommand(subCommands.values, "quests")
    }

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        val sub = if (args.isEmpty()) null else subCommands[args[0].lowercase(Locale.ROOT)]
        if (sub == null) {
            Utils.info(sender, "quests", "error.usage.general")
            return true
        }
        if (!PermissionUtil.hasPermission(sender, sub.permission)) return true
        sub.execute(sender, args.copyOfRange(1, args.size))
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)
}
