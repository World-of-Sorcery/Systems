package me.hektortm.wossystems.systems.moderation.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.moderation.EntryKind
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.command.TabExecutor

/** `/unmute` and `/unban <player> <reason>`: ends the active mute or ban of `kind`; it stays in the history. */
class LiftCommand(private val kind: EntryKind, private val calls: ModerationCalls, private val players: TabArg) : TabExecutor {

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (!calls.mayUse(sender, Permissions.MODERATION_REVOKE)) return true
        if (args.size < 2) {
            Utils.info(sender, ModerationCalls.LANG, "usage.un${kind.id}")
            return true
        }
        val reason = args.drop(1).joinToString(" ")
        calls.write(sender, args[0], "done.un${kind.id}") { player, actor -> calls.client.revokeActive(player, kind, reason, actor) }
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(listOf(players), sender, args)
}
