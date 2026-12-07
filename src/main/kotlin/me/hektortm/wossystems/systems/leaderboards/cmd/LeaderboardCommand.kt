package me.hektortm.wossystems.systems.leaderboards.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.leaderboards.LeaderboardActions
import me.hektortm.wossystems.systems.leaderboards.LeaderboardDAO
import me.hektortm.wossystems.systems.leaderboards.LeaderboardLines
import me.hektortm.wossystems.text.ColorText
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player
import java.util.Locale

/** `/leaderboard lock|unlock|reset|end|show|help <id>`: the realm's leaderboards (built in the portal). */
class LeaderboardCommand(boards: LeaderboardDAO, actions: LeaderboardActions) : CommandExecutor, TabCompleter {

    private val subCommands = LinkedHashMap<String, SubCommand>()

    init {
        subCommands["lock"] = Change(actions, "lock", Permissions.LEADERBOARD_LOCK)
        subCommands["unlock"] = Change(actions, "unlock", Permissions.LEADERBOARD_UNLOCK)
        subCommands["reset"] = Change(actions, "reset", Permissions.LEADERBOARD_RESET)
        subCommands["end"] = Change(actions, "end", Permissions.LEADERBOARD_END)
        subCommands["show"] = Show(boards)
        subCommands["help"] = HelpSubCommand(subCommands.values, LANG)
    }

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        val subCommand = if (args.isEmpty()) null else subCommands[args[0].lowercase(Locale.ROOT)]
        if (subCommand == null) {
            Utils.info(sender, LANG, "error.usage.general")
            return true
        }
        if (!PermissionUtil.hasPermission(sender, subCommand.permission)) return true
        subCommand.execute(sender, args.copyOfRange(1, args.size))
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)

    private class Change(
        private val actions: LeaderboardActions,
        private val verb: String,
        override val permission: Permissions,
    ) : SubCommand() {
        override val name: String get() = verb
        override fun arguments(): List<TabArg> = listOf(TabArg.content("leaderboards"))

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (args.isEmpty()) {
                Utils.info(sender, LANG, "error.usage.$verb")
                return
            }
            if (!actions.run(verb, args[0])) {
                Utils.error(sender, LANG, "error.unknown", "%id%", args[0])
                return
            }
            // Content runs /leaderboard as the console: no chat line then.
            if (sender is Player) Utils.success(sender, LANG, "done.$verb", "%id%", args[0])
        }
    }

    private class Show(private val boards: LeaderboardDAO) : SubCommand() {
        override val name: String get() = "show"
        override val permission: Permissions get() = Permissions.LEADERBOARD_SHOW
        override fun arguments(): List<TabArg> = listOf(TabArg.content("leaderboards"))

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (args.isEmpty()) {
                Utils.info(sender, LANG, "error.usage.show")
                return
            }
            val def = boards.get(args[0])
            if (def == null) {
                Utils.error(sender, LANG, "error.unknown", "%id%", args[0])
                return
            }
            val locked = boards.board(def.id!!).locked
            Utils.info(sender, LANG, if (locked) "show.locked" else "show.live", "%id%", def.id)
            // Java's split: trailing empty lines are dropped
            for (line in LeaderboardLines.lines(def, boards.board(def.id!!)).split("\n").dropLastWhile { it.isEmpty() }) {
                sender.sendMessage(ColorText.component(line))
            }
        }
    }

    private companion object {
        const val LANG = "leaderboards"
    }
}
