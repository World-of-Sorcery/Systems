package me.hektortm.wossystems.systems.help

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.help.HelpPages.Entry
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin

/**
 * `/woshelp [page]` / `/woshelp <word> [page]`: every command of the World of
 * Sorcery plugins that the sender may use, read from the plugins' `plugin.yml`, so a
 * new command shows up without a change here.
 */
class StaffHelpCommand : CommandExecutor {

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        if (!PermissionUtil.hasPermission(sender, Permissions.WOSHELP_USE)) return true

        var entries = HelpPages.sorted(commandsFor(sender))
        val word = if (args.isNotEmpty() && number(args[0]) == null) args[0] else null
        val number = if (args.isNotEmpty()) number(args[if (word == null) 0 else args.size - 1]) else null
        if (word != null) {
            entries = HelpPages.matching(entries, word)
        }
        if (entries.isEmpty()) {
            Utils.info(sender, "help", "empty", "%word%", word ?: "")
            return true
        }

        val page = HelpPages.page(entries, number ?: 1)
        Utils.info(sender, "help", "header", "%page%", page.number.toString(), "%pages%", page.pages.toString())
        var plugin: String? = null
        for (entry in page.entries) {
            if (entry.plugin != plugin) {
                plugin = entry.plugin
                Utils.noPrefix(sender, "help", "plugin", "%plugin%", plugin)
            }
            Utils.noPrefix(
                sender, "help", if (entry.description.isBlank()) "entry-plain" else "entry",
                "%usage%", entry.usage, "%description%", entry.description,
            )
        }
        Utils.noPrefix(sender, "help", "footer")
        return true
    }

    private companion object {
        /** The package all World of Sorcery plugins live in. */
        const val OWN_PLUGINS = "me.hektortm."

        fun number(text: String): Int? =
            try {
                Integer.parseInt(text)
            } catch (e: NumberFormatException) {
                null
            }

        /** The commands of our plugins that have an executor and whose permission the sender has. */
        fun commandsFor(sender: CommandSender): List<Entry> {
            val entries = ArrayList<Entry>()
            for (plugin in Bukkit.getPluginManager().plugins) {
                if (plugin !is JavaPlugin) continue
                if (!plugin.javaClass.name.startsWith(OWN_PLUGINS)) continue
                @Suppress("DEPRECATION") // getDescription: the commands as plugin.yml lists them
                val names = plugin.description.commands.keys
                for (name in names) {
                    val command = plugin.getCommand(name)
                    // Without an executor of its own a command falls back to its plugin and does nothing.
                    if (command == null || command.executor === plugin) continue
                    if (!command.testPermissionSilent(sender)) continue
                    if (sender is Player && !HelpPages.shownToPlayers(name)) continue
                    entries.add(Entry(plugin.name, name, HelpPages.usage(name, command.usage), command.description, command.aliases))
                }
            }
            return entries
        }
    }
}
