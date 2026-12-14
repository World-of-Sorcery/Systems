package me.hektortm.wossystems.systems.fishing.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.database.DAOHub
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.fishing.JournalMenu
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player
import java.util.Locale

/**
 * `/fishing journal|reset|help` (alias `/fishjournal` = `/fishing journal`): a player's fishing journal
 * as a chest, and staff clearing a player's journal (all of it, or one catch).
 */
class FishingCommand(hub: DAOHub, menu: JournalMenu) : CommandExecutor, TabCompleter {

    private val subCommands = LinkedHashMap<String, SubCommand>()

    init {
        subCommands["journal"] = Journal(menu)
        subCommands["reset"] = Reset(hub)
        subCommands["help"] = HelpSubCommand(subCommands.values, LANG)
    }

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        // /fishjournal opens the journal, whatever follows.
        val journalAlias = isJournalAlias(label)
        val subCommand = when {
            journalAlias -> subCommands["journal"]
            args.isEmpty() -> null
            else -> subCommands[args[0].lowercase(Locale.ROOT)]
        }
        if (subCommand == null) {
            Utils.info(sender, LANG, "error.usage.general")
            return true
        }
        if (!PermissionUtil.hasPermission(sender, subCommand.permission)) return true
        val rest = if (journalAlias) args else args.copyOfRange(1, args.size)
        subCommand.execute(sender, rest)
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        if (isJournalAlias(alias)) listOf() else TabCompletion.complete(subCommands, sender, args)

    /** `/fishjournal`, also typed with the plugin's prefix (`/wossystems:fishjournal`). */
    private fun isJournalAlias(label: String): Boolean =
        label.substringAfterLast(':').equals(JOURNAL_ALIAS, ignoreCase = true)

    private class Journal(private val menu: JournalMenu) : SubCommand() {
        override val name: String get() = "journal"
        override val permission: Permissions get() = Permissions.FISHING_JOURNAL

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (!PermissionUtil.isPlayer(sender)) return
            menu.open(sender as Player)
        }
    }

    private class Reset(private val hub: DAOHub) : SubCommand() {
        override val name: String get() = "reset"
        override val permission: Permissions get() = Permissions.FISHING_RESET
        override fun arguments(): List<TabArg> = listOf(TabArg.PLAYER, TabArg.content("fishing"))

        override fun execute(sender: CommandSender, args: Array<String>) {
            if (args.isEmpty() || args.size > 2) {
                Utils.info(sender, LANG, "error.usage.reset")
                return
            }
            val target = Bukkit.getPlayerExact(args[0])
            if (target == null) {
                Utils.error(sender, LANG, "error.offline", "%player%", args[0])
                return
            }
            if (args.size == 1) {
                hub.fishingJournal.reset(target.uniqueId, null)
                Utils.success(sender, LANG, "reset-all", "%player%", target.name)
                return
            }
            // The catch may be deleted since, with its journal row left: that row can still be cleared.
            val id = args[1]
            val known = hub.fishingDAO.get(id) != null || hub.fishingJournal.entries(target.uniqueId).containsKey(id)
            if (!known) {
                Utils.error(sender, LANG, "error.unknown", "%id%", id)
                return
            }
            hub.fishingJournal.reset(target.uniqueId, id)
            Utils.success(sender, LANG, "reset-one", "%player%", target.name, "%id%", id)
        }
    }

    private companion object {
        const val LANG = "fishing"
        const val JOURNAL_ALIAS = "fishjournal"
    }
}
