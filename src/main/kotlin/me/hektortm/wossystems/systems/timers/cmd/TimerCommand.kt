package me.hektortm.wossystems.systems.timers.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.timers.TimerActions
import me.hektortm.wossystems.systems.timers.TimerDAO
import me.hektortm.wossystems.text.TimeFormat
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player
import java.util.Locale

/** `/timer start|stop|cancel|resetbest|view|help <player> <id>`: timers (built in the portal) for players. */
class TimerCommand(timers: TimerDAO) : CommandExecutor, TabCompleter {

    private val subCommands = LinkedHashMap<String, SubCommand>()

    init {
        subCommands["start"] = Run(timers, "start", Permissions.TIMERS_START)
        subCommands["stop"] = Run(timers, "stop", Permissions.TIMERS_STOP)
        subCommands["cancel"] = Run(timers, "cancel", Permissions.TIMERS_CANCEL)
        subCommands["resetbest"] = ResetBest(timers)
        subCommands["view"] = View(timers)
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

    /** start / stop / cancel for an online player, as the `timer` action does it. */
    private class Run(
        private val timers: TimerDAO,
        private val verb: String,
        override val permission: Permissions,
    ) : SubCommand() {
        override val name: String get() = verb
        override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("timers"))

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (args.size < 2) {
                Utils.info(sender, LANG, "error.usage.$verb")
                return
            }
            val target = Bukkit.getPlayer(args[0])
            if (target == null) {
                Utils.error(sender, LANG, "error.offline", "%player%", args[0])
                return
            }
            if (timers.getTimer(args[1]) == null) {
                Utils.error(sender, LANG, "error.unknown", "%id%", args[1])
                return
            }
            val result = TimerActions.run(timers, target, verb, args[1], null)
            // Content runs /timer as the console: no chat line for every start.
            if (sender !is Player) return
            if (verb == "stop" && result == null) {
                Utils.error(sender, LANG, "error.not-running", "%player%", target.name, "%id%", args[1])
            } else if (verb == "stop") {
                Utils.success(sender, LANG, "stopped", "%player%", target.name, "%id%", args[1], "%time%", TimeFormat.millis(result!!.millis))
            } else {
                Utils.success(sender, LANG, if (verb == "start") "started" else "cancelled", "%player%", target.name, "%id%", args[1])
            }
        }
    }

    private class ResetBest(private val timers: TimerDAO) : SubCommand() {
        override val name: String get() = "resetbest"
        override val permission: Permissions get() = Permissions.TIMERS_RESETBEST
        override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("timers"))

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (args.size < 2) {
                Utils.info(sender, LANG, "error.usage.resetbest")
                return
            }
            @Suppress("DEPRECATION") // by name, like the other staff commands
            val target = Bukkit.getOfflinePlayer(args[0])
            timers.resetBest(target, args[1])
            Utils.success(sender, LANG, "best-reset", "%player%", args[0], "%id%", args[1])
        }
    }

    private class View(private val timers: TimerDAO) : SubCommand() {
        override val name: String get() = "view"
        override val permission: Permissions get() = Permissions.TIMERS_VIEW
        override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("timers"))

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (args.size < 2) {
                Utils.info(sender, LANG, "error.usage.view")
                return
            }
            val target = Bukkit.getPlayer(args[0])
            if (target == null) {
                Utils.error(sender, LANG, "error.offline", "%player%", args[0])
                return
            }
            val running = timers.runningMillis(target, args[1])
            val best = timers.best(target, args[1])
            Utils.info(
                sender, LANG, "view", "%player%", target.name, "%id%", args[1],
                "%running%", if (running == null) "-" else TimeFormat.millis(running),
                "%best%", if (best == null) "-" else TimeFormat.millis(best),
            )
        }
    }

    private companion object {
        const val LANG = "timers"
    }
}
