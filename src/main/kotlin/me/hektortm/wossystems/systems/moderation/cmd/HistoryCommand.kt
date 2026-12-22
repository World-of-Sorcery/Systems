package me.hektortm.wossystems.systems.moderation.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.moderation.ModerationEntry
import me.hektortm.wossystems.systems.moderation.ModerationTexts
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.command.TabExecutor
import java.time.Instant

/** `/history <player> [page]`: the player's entries, newest first, with their strikes. */
class HistoryCommand(private val calls: ModerationCalls, private val texts: ModerationTexts, private val players: TabArg) : TabExecutor {

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (!calls.mayUse(sender, Permissions.MODERATION_HISTORY)) return true
        val number = if (args.size == 2) args[1].toIntOrNull() else 1
        if (args.isEmpty() || args.size > 2 || number == null) {
            Utils.info(sender, ModerationCalls.LANG, "usage.history")
            return true
        }
        calls.withPlayer(sender, args[0], "error.unread", calls.client::history) { history ->
            if (history.entries.isEmpty()) {
                Utils.success(sender, ModerationCalls.LANG, "history.empty", "%player%", args[0])
                return@withPlayer
            }
            val page = HistoryPages.page(history.entries, number)
            Utils.success(
                sender, ModerationCalls.LANG, "history.header", "%player%", history.entries[0].playerName,
                "%strikes%", history.strikes.toString(), "%page%", page.number.toString(), "%pages%", page.pages.toString(),
            )
            val now = Instant.now()
            for (e in page.entries) sender.sendMessage(texts.historyLine(e, now))
        }
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(listOf(players), sender, args)
}

object HistoryPages {
    private const val PER_PAGE = 8

    data class Page(val entries: List<ModerationEntry>, val number: Int, val pages: Int)

    /** Page `number` (from 1); one past the end is the last. */
    fun page(entries: List<ModerationEntry>, number: Int): Page {
        val pages = ((entries.size + PER_PAGE - 1) / PER_PAGE).coerceAtLeast(1)
        val n = number.coerceIn(1, pages)
        return Page(entries.drop((n - 1) * PER_PAGE).take(PER_PAGE), n, pages)
    }
}
