package me.hektortm.wossystems.systems.magic.cmd

import me.hektortm.wosCore.Utils
import me.hektortm.wossystems.command.HelpSubCommand
import me.hektortm.wossystems.command.SubCommand
import me.hektortm.wossystems.command.TabArg
import me.hektortm.wossystems.command.TabCompletion
import me.hektortm.wossystems.permission.PermissionUtil
import me.hektortm.wossystems.permission.Permissions
import me.hektortm.wossystems.systems.magic.MagicSystem
import me.hektortm.wossystems.systems.magic.MagicText
import org.bukkit.Bukkit
import org.bukkit.command.Command
import org.bukkit.command.CommandExecutor
import org.bukkit.command.CommandSender
import org.bukkit.command.TabCompleter
import org.bukkit.entity.Player
import java.util.Locale

/**
 * A magic command with sub-commands (`/spell`, `/mana`, `/wand`): the usual dispatch,
 * permission check, help and tab completion. A command may have a bare form (no words)
 * for players.
 */
internal class MagicCommand(private val usageKey: String) : CommandExecutor, TabCompleter {

    /** One sub-command given as a lambda. */
    private class Sub(
        override val name: String,
        override val permission: Permissions?,
        private val args: List<TabArg>,
        private val run: (CommandSender, Array<String>) -> Unit,
    ) : SubCommand() {
        override fun arguments(): List<TabArg> = args

        override fun execute(sender: CommandSender, args: Array<String>) = run(sender, args)
    }

    private val subCommands = LinkedHashMap<String, SubCommand>()
    private var bare: ((Player) -> Unit)? = null

    fun sub(name: String, permission: Permissions?, args: List<TabArg>, run: (CommandSender, Array<String>) -> Unit): MagicCommand {
        subCommands[name] = Sub(name, permission, args, run)
        return this
    }

    /** What a player gets with no words (`/wand`). */
    fun bare(run: (Player) -> Unit): MagicCommand {
        bare = run
        return this
    }

    /** The help sub-command; its lines are in [helpFile] (one file per command: /mana give and /wand give share a name). */
    fun withHelp(helpFile: String): MagicCommand {
        subCommands["help"] = HelpSubCommand(subCommands.values, helpFile)
        return this
    }

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<String>): Boolean {
        val bare = bare
        if (args.isEmpty() && bare != null && sender is Player) {
            bare(sender)
            return true
        }
        val sub = args.firstOrNull()?.let { subCommands[it.lowercase(Locale.ROOT)] }
        if (sub == null) {
            Utils.info(sender, MagicText.FILE, usageKey)
            return true
        }
        if (!PermissionUtil.hasPermission(sender, sub.permission)) return true
        sub.execute(sender, args.copyOfRange(1, args.size))
        return true
    }

    override fun onTabComplete(sender: CommandSender, command: Command, alias: String, args: Array<String>): List<String> =
        TabCompletion.complete(subCommands, sender, args)

    companion object {
        /** The online player named, or null after telling the sender. */
        fun online(sender: CommandSender, name: String): Player? {
            val p = Bukkit.getPlayer(name)
            if (p == null) Utils.error(sender, MagicText.FILE, "error.offline", "%player%", name)
            return p
        }

        /** Whether a content command should answer: a player typed it (content runs as the console). */
        fun answer(sender: CommandSender): Boolean = sender is Player

        /** A spell's name for answers; its id when it is not published. */
        fun spellName(magic: MagicSystem, id: String): String = magic.stores.spell(id)?.name() ?: id
    }
}
