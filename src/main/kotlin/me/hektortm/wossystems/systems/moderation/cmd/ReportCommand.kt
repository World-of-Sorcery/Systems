package me.hektortm.wossystems.systems.moderation.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.moderation.filter.CaseKind
import me.hektortm.wossystems.systems.moderation.filter.ChatLines
import me.hektortm.wossystems.systems.moderation.filter.FilterAlerts
import me.hektortm.wossystems.systems.moderation.filter.Reporter
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.command.TabExecutor
import org.bukkit.entity.Player
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture

/** `/report <player> <reason>`: staff look at it with the chat around it; the API adds what the two wrote to each other. */
class ReportCommand(
    private val calls: ModerationCalls, private val lines: ChatLines, private val alerts: FilterAlerts, private val players: TabArg, private val now: () -> Instant,
) : TabExecutor {

    /** When each player last reported someone; main thread only. */
    private val last = HashMap<UUID, Instant>()

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (!PermissionUtil.isPlayer(sender) || !PermissionUtil.hasPermission(sender, Permissions.REPORT_USE)) return true
        sender as Player
        if (args.size < 2) {
            Utils.info(sender, ModerationCalls.LANG, "usage.report")
            return true
        }
        calls.withPlayer(sender, args[0], "error.failed", { CompletableFuture.completedFuture(it) }) { uuid ->
            report(sender, uuid, args[0], args.drop(1).joinToString(" "))
        }
        return true
    }

    private fun report(from: Player, about: UUID, name: String, reason: String) {
        last.values.removeIf { !now().isBefore(it.plus(WAIT)) }
        val refusal = if (about == from.uniqueId) "error.self_report" else if (from.uniqueId in last) "error.report_wait" else null
        if (refusal != null) {
            Utils.error(from, ModerationCalls.LANG, refusal)
            return
        }
        last[from.uniqueId] = now()
        lines.report(about, Reporter(from.uniqueId, from.name, reason))
        alerts.tell(CaseKind.REPORT, about, name, listOf(), from.name)
        Utils.success(from, ModerationCalls.LANG, "report.done")
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(listOf(players), sender, args)

    private companion object {
        val WAIT: Duration = Duration.ofMinutes(1)
    }
}
