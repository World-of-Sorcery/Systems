package me.hektortm.wossystems.systems.moderation.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.moderation.EntryKind
import me.hektortm.wossystems.systems.moderation.PunishTime
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.command.TabExecutor
import org.bukkit.entity.Player

/** `/note`, `/warn`, `/kick <player> <text>` and `/mute`, `/ban <player> <time|perm> <reason>`. */
class PunishCommand(private val kind: EntryKind, private val calls: ModerationCalls, private val players: TabArg) : TabExecutor {

    private val node = when (kind) {
        EntryKind.NOTE -> Permissions.MODERATION_NOTE
        EntryKind.WARNING -> Permissions.MODERATION_WARN
        EntryKind.KICK -> Permissions.MODERATION_KICK
        EntryKind.MUTE -> Permissions.MODERATION_MUTE
        EntryKind.BAN -> Permissions.MODERATION_BAN
    }

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (!calls.mayUse(sender, node)) return true
        when (val a = PunishArgs.parse(kind, args)) {
            PunishArgs.Usage -> Utils.info(sender, ModerationCalls.LANG, "usage.${kind.id}")
            is PunishArgs.BadTime -> Utils.error(sender, ModerationCalls.LANG, "error.time", "%given%", a.given)
            is PunishArgs.Ok -> {
                if (a.time == PunishTime.Permanent && !mayBePermanent(sender)) return true
                val mayRevoke = a.time != null && sender is Player && PermissionUtil.hasPermissionNoMsg(sender, Permissions.MODERATION_REVOKE)
                calls.write(sender, a.player, "done.${kind.id}") { player, actor -> calls.client.create(player, kind, a.reason, a.time, actor, mayRevoke) }
            }
        }
        return true
    }

    private fun mayBePermanent(sender: CommandSender): Boolean {
        if (sender !is Player || PermissionUtil.hasPermissionNoMsg(sender, Permissions.MODERATION_PERMANENT)) return true
        Utils.error(sender, ModerationCalls.LANG, "error.permanent")
        return false
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(if (kind == EntryKind.MUTE || kind == EntryKind.BAN) listOf(players, TIMES) else listOf(players), sender, args)

    private companion object {
        val TIMES = TabArg.of("30m", "1h", "12h", "1d", "7d", "30d", "perm")
    }
}
